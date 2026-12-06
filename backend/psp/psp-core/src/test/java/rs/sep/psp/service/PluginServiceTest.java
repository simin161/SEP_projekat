package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;
import rs.sep.psp.client.PluginCapabilities;
import rs.sep.psp.client.PluginCapabilitiesClient;
import rs.sep.psp.dto.request.RegisterPluginRequest;
import rs.sep.psp.dto.response.PluginResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.ValidationException;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.AuditResult;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.repository.PluginRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PluginServiceTest {

    private static final String IP = "10.0.0.1";
    private static final RegisterPluginRequest REQUEST = new RegisterPluginRequest("payoneer",
            "http://localhost:8099", "ab:".repeat(31) + "cd");

    private final PluginRepository pluginRepository = mock(PluginRepository.class);
    private final PaymentMethodRepository paymentMethodRepository = mock(PaymentMethodRepository.class);
    private final PluginCapabilitiesClient client = mock(PluginCapabilitiesClient.class);
    private final AuditService auditService = mock(AuditService.class);
    private final OutboxService outboxService = mock(OutboxService.class);
    private final TransactionTemplate transactionTemplate = mock(TransactionTemplate.class);
    private final PluginService service = new PluginService(pluginRepository, paymentMethodRepository, client,
            auditService, outboxService, transactionTemplate);
    private final CurrentUser admin = new CurrentUser(UUID.randomUUID(), Role.SUPER_ADMIN, null, SessionScope.FULL,
            "psp:session:x");

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        given(transactionTemplate.execute(any())).willAnswer(call ->
                ((TransactionCallback<Object>) call.getArgument(0)).doInTransaction(null));
        given(pluginRepository.saveAndFlush(any())).willAnswer(call -> withId(call.getArgument(0)));
        given(paymentMethodRepository.findByCode(anyString())).willReturn(Optional.empty());
    }

    @Test
    void registersThePluginAndItsMethodsInOneGo() {
        given(client.fetch("http://localhost:8099")).willReturn(
                new PluginCapabilities(List.of("PAYONEER"), List.of("EUR", "USD"), "1.0.0"));

        PluginResponse response = service.register(REQUEST, admin, IP);

        assertThat(response.code()).isEqualTo("payoneer");
        assertThat(response.status()).isEqualTo(PluginStatus.ACTIVE);
        assertThat(response.version()).isEqualTo("1.0.0");
        assertThat(response.certFingerprint()).isEqualTo("AB".repeat(31) + "CD");
        assertThat(response.methods()).containsExactly("PAYONEER");
        ArgumentCaptor<PaymentMethod> method = ArgumentCaptor.forClass(PaymentMethod.class);
        verify(paymentMethodRepository).save(method.capture());
        assertThat(method.getValue().getCode()).isEqualTo("PAYONEER");
        assertThat(method.getValue().getCurrencies()).containsExactly("EUR", "USD");
        assertThat(method.getValue().isActive()).isTrue();
        verify(auditService).log(eq(admin.userId()), any(), eq(AuditAction.PLUGIN_REGISTERED), eq("plugin"), any(),
                eq(AuditResult.SUCCESS), eq(IP), any());
        verify(outboxService).registryEvent(eq(OutboxService.PLUGIN_REGISTERED), any());
    }

    @Test
    void takenPluginCodeIsRejectedBeforeCallingThePlugin() {
        given(pluginRepository.existsByCode("payoneer")).willReturn(true);

        assertThatThrownBy(() -> service.register(REQUEST, admin, IP))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "plugin.codeTaken");
        verifyNoInteractions(client, transactionTemplate);
    }

    @Test
    void methodAlreadyServedByAnotherPluginIsRejectedAndAudited() {
        given(client.fetch(any())).willReturn(new PluginCapabilities(List.of("CARD"), List.of("RSD"), "1.0.0"));
        given(paymentMethodRepository.findByCode("CARD")).willReturn(Optional.of(new PaymentMethod()));

        assertThatThrownBy(() -> service.register(REQUEST, admin, IP))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "method.codeTaken");
        verifyNoInteractions(transactionTemplate);
        verify(auditService).log(any(), any(), eq(AuditAction.PLUGIN_REGISTRATION_FAILED), any(), any(),
                eq(AuditResult.FAILURE), eq(IP), any());
    }

    @Test
    void unreachablePluginSavesNothing() {
        given(client.fetch(any())).willThrow(new ValidationException("plugin.unreachable", "down"));

        assertThatThrownBy(() -> service.register(REQUEST, admin, IP))
                .hasFieldOrPropertyWithValue("code", "plugin.unreachable");
        verifyNoInteractions(transactionTemplate);
        verify(pluginRepository, never()).saveAndFlush(any());
        verifyNoInteractions(outboxService);
    }

    @Test
    void rejectsCapabilitiesThatBreakTheContract() {
        List<PluginCapabilities> broken = List.of(
                new PluginCapabilities(List.of(), List.of("EUR"), "1.0.0"),
                new PluginCapabilities(List.of("payoneer"), List.of("EUR"), "1.0.0"),
                new PluginCapabilities(List.of("PAYONEER", "PAYONEER"), List.of("EUR"), "1.0.0"),
                new PluginCapabilities(List.of("PAYONEER"), List.of("euro"), "1.0.0"),
                new PluginCapabilities(List.of("PAYONEER"), List.of("EUR"), " "));
        for (PluginCapabilities capabilities : broken) {
            given(client.fetch(any())).willReturn(capabilities);

            assertThatThrownBy(() -> service.register(REQUEST, admin, IP))
                    .as(capabilities.toString())
                    .hasFieldOrPropertyWithValue("code", "plugin.invalidContract");
        }
        verifyNoInteractions(transactionTemplate);
    }

    @Test
    void disablingIsAudited() {
        Plugin plugin = withId(Plugin.builder().code("payoneer").build());
        given(pluginRepository.findById(plugin.getId())).willReturn(Optional.of(plugin));
        given(paymentMethodRepository.findAllByPlugin_Id(plugin.getId()))
                .willReturn(List.of(PaymentMethod.builder().code("PAYONEER").build()));

        PluginResponse response = service.setStatus(plugin.getId(), PluginStatus.DISABLED, admin, IP);

        assertThat(response.status()).isEqualTo(PluginStatus.DISABLED);
        assertThat(response.methods()).containsExactly("PAYONEER");
        verify(auditService).log(eq(admin.userId()), any(), eq(AuditAction.PLUGIN_STATUS_CHANGED), eq("plugin"),
                eq(plugin.getId().toString()), any(), eq(IP), any());
        verify(outboxService).registryEvent(OutboxService.PLUGIN_DISABLED, plugin);
    }

    private static <T extends BaseEntity> T withId(T entity) {
        try {
            Field field = BaseEntity.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(entity, UUID.randomUUID());
            return entity;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}

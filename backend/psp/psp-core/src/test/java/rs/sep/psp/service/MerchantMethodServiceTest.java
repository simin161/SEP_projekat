package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import rs.sep.psp.dto.response.MerchantMethodResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.MerchantMethodRepository;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class MerchantMethodServiceTest {

    private static final String IP = "10.0.0.1";

    private final MerchantRepository merchantRepository = mock(MerchantRepository.class);
    private final PaymentMethodRepository paymentMethodRepository = mock(PaymentMethodRepository.class);
    private final MerchantMethodRepository merchantMethodRepository = mock(MerchantMethodRepository.class);
    private final AuditService auditService = mock(AuditService.class);
    private final MerchantMethodService service = new MerchantMethodService(merchantRepository,
            paymentMethodRepository, merchantMethodRepository, auditService);
    private final CurrentUser superAdmin = new CurrentUser(UUID.randomUUID(), Role.SUPER_ADMIN, null,
            SessionScope.FULL, "psp:session:x");

    private Merchant merchant;
    private PaymentMethod card;
    private PaymentMethod qr;
    private Plugin cardPlugin;

    @BeforeEach
    void setUp() {
        merchant = withId(Merchant.builder().merchantId("MER-X").build());
        cardPlugin = withId(Plugin.builder().code("card-qr").build());
        card = withId(PaymentMethod.builder().code("CARD").name("Card").currencies(List.of("RSD", "EUR"))
                .plugin(cardPlugin).build());
        qr = withId(PaymentMethod.builder().code("IPS_QR").name("IPS QR").currencies(List.of("RSD")).build());
        given(merchantRepository.findById(merchant.getId())).willReturn(Optional.of(merchant));
        given(merchantRepository.findByIdForUpdate(merchant.getId())).willReturn(Optional.of(merchant));
        given(paymentMethodRepository.findByCode("CARD")).willReturn(Optional.of(card));
    }

    @Test
    void firstProviderIdCreatesAnInactiveSubscription() {
        given(merchantMethodRepository.findById(any())).willReturn(Optional.empty());

        MerchantMethodResponse response = service.setProviderMerchantId(merchant.getId(), "card", " BANK-MER-1 ",
                superAdmin, IP);

        ArgumentCaptor<MerchantMethod> saved = ArgumentCaptor.forClass(MerchantMethod.class);
        verify(merchantMethodRepository).save(saved.capture());
        assertThat(saved.getValue().getId()).isEqualTo(new MerchantMethodId(merchant.getId(), card.getId()));
        assertThat(saved.getValue().isActive()).isFalse();
        assertThat(saved.getValue().getProviderMerchantId()).isEqualTo("BANK-MER-1");
        assertThat(response).isEqualTo(new MerchantMethodResponse("CARD", "Card", List.of("RSD", "EUR"), false,
                "BANK-MER-1"));
        verify(auditService).log(eq(superAdmin.userId()), any(), eq(AuditAction.MERCHANT_METHOD_PROVIDER_SET),
                eq("merchant_method"), eq(merchant.getId() + ":CARD"), any(), eq(IP), any());
    }

    @Test
    void changingTheProviderIdKeepsTheActiveFlag() {
        MerchantMethod existing = MerchantMethod.builder()
                .id(new MerchantMethodId(merchant.getId(), card.getId())).merchant(merchant).method(card)
                .active(true).providerMerchantId("OLD").build();
        given(merchantMethodRepository.findById(existing.getId())).willReturn(Optional.of(existing));

        MerchantMethodResponse response = service.setProviderMerchantId(merchant.getId(), "CARD", "NEW",
                superAdmin, IP);

        assertThat(response.active()).isTrue();
        assertThat(existing.getProviderMerchantId()).isEqualTo("NEW");
    }

    @Test
    void unknownMethodIs404() {
        given(paymentMethodRepository.findByCode("CASH")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.setProviderMerchantId(merchant.getId(), "cash", "X", superAdmin, IP))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "paymentMethod.notFound");
        verify(merchantMethodRepository, never()).save(any());
    }

    @Test
    void unknownMerchantIs404() {
        UUID unknown = UUID.randomUUID();
        given(merchantRepository.findById(unknown)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.setProviderMerchantId(unknown, "CARD", "X", superAdmin, IP))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "merchant.notFound");
    }

    @Test
    void listShowsEveryMethodWithTheMerchantsSettings() {
        MerchantMethod cardSettings = MerchantMethod.builder()
                .id(new MerchantMethodId(merchant.getId(), card.getId())).active(true).providerMerchantId("BANK-1")
                .build();
        given(paymentMethodRepository.findAllByOrderByCodeAsc()).willReturn(List.of(card, qr));
        given(merchantMethodRepository.findAllByMerchant(merchant.getId())).willReturn(List.of(cardSettings));

        assertThat(service.listForMerchant(merchant.getId())).containsExactly(
                new MerchantMethodResponse("CARD", "Card", List.of("RSD", "EUR"), true, "BANK-1"),
                new MerchantMethodResponse("IPS_QR", "IPS QR", List.of("RSD"), false, null));
    }

    @Test
    void configuredMethodCanBeActivated() {
        MerchantMethod settings = cardSettings(false, "PARKING-001");

        MerchantMethodResponse response = service.setActive(merchant.getId(), "CARD", true, merchantAdmin(), IP);

        assertThat(response.active()).isTrue();
        assertThat(settings.isActive()).isTrue();
        verify(merchantRepository).findByIdForUpdate(merchant.getId());
        verify(auditService).log(any(), any(), eq(AuditAction.MERCHANT_METHOD_ACTIVATED), any(), any(), any(),
                eq(IP), any());
    }

    @Test
    void methodWithoutABankMerchantIdCannotBeActivated() {
        given(merchantMethodRepository.findById(any())).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.setActive(merchant.getId(), "CARD", true, merchantAdmin(), IP))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "method.notConfigured");
    }

    @Test
    void methodWhosePluginIsDisabledCannotBeActivated() {
        cardSettings(false, "PARKING-001");
        cardPlugin.setStatus(PluginStatus.DISABLED);

        assertThatThrownBy(() -> service.setActive(merchant.getId(), "CARD", true, merchantAdmin(), IP))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "method.unavailable");
    }

    @Test
    void rejectsDeactivatingTheLastActiveMethod() {
        MerchantMethod settings = cardSettings(true, "PARKING-001");
        given(merchantMethodRepository.countActive(merchant.getId())).willReturn(1L);

        assertThatThrownBy(() -> service.setActive(merchant.getId(), "CARD", false, merchantAdmin(), IP))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "method.lastActive");
        assertThat(settings.isActive()).isTrue();
        verifyNoInteractions(auditService);
    }

    @Test
    void deactivatesWhenAnotherMethodStaysActive() {
        MerchantMethod settings = cardSettings(true, "PARKING-001");
        given(merchantMethodRepository.countActive(merchant.getId())).willReturn(2L);

        service.setActive(merchant.getId(), "CARD", false, merchantAdmin(), IP);

        assertThat(settings.isActive()).isFalse();
        verify(auditService).log(any(), any(), eq(AuditAction.MERCHANT_METHOD_DEACTIVATED), any(), any(), any(),
                eq(IP), any());
    }

    @Test
    void settingTheSameStateChangesNothing() {
        cardSettings(true, "PARKING-001");

        assertThat(service.setActive(merchant.getId(), "CARD", true, merchantAdmin(), IP).active()).isTrue();
        verify(merchantMethodRepository, never()).countActive(any());
        verifyNoInteractions(auditService);
    }

    @Test
    void suspendedMerchantCannotChangeMethods() {
        merchant.setStatus(MerchantStatus.SUSPENDED);

        assertThatThrownBy(() -> service.setActive(merchant.getId(), "CARD", true, merchantAdmin(), IP))
                .isInstanceOf(ForbiddenException.class)
                .hasFieldOrPropertyWithValue("code", "merchant.suspended");
        assertThatThrownBy(() -> service.listOwn(merchant.getId()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    void checkoutGetsOnlyUsableMethods() {
        MerchantMethod settings = MerchantMethod.builder().method(card).active(true).providerMerchantId("PARKING-001")
                .build();
        given(merchantMethodRepository.findUsable(merchant.getId(), PluginStatus.ACTIVE)).willReturn(List.of(settings));

        assertThat(service.getActiveMethods(merchant.getId())).containsExactly(
                new MerchantMethodResponse("CARD", "Card", List.of("RSD", "EUR"), true, "PARKING-001"));
    }

    private MerchantMethod cardSettings(boolean active, String providerMerchantId) {
        MerchantMethod settings = MerchantMethod.builder()
                .id(new MerchantMethodId(merchant.getId(), card.getId())).merchant(merchant).method(card)
                .active(active).providerMerchantId(providerMerchantId).build();
        given(merchantMethodRepository.findById(settings.getId())).willReturn(Optional.of(settings));
        return settings;
    }

    private CurrentUser merchantAdmin() {
        return new CurrentUser(UUID.randomUUID(), Role.MERCHANT_ADMIN, merchant.getId(), SessionScope.FULL,
                "psp:session:m");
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

package rs.sep.psp.service;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.Acknowledgment;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.Plugin;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.repository.PaymentMethodRepository;
import rs.sep.psp.repository.PluginRepository;

import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class PluginRegistryTest {

    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final PluginRepository pluginRepository = mock(PluginRepository.class);
    private final PaymentMethodRepository paymentMethodRepository = mock(PaymentMethodRepository.class);
    private final PluginRegistry registry = new PluginRegistry(pluginRepository, paymentMethodRepository,
            Clock.fixed(NOW, ZoneOffset.UTC), "core1");

    @Test
    void routesEachMethodToItsActivePlugin() {
        Plugin cardQr = plugin("card-qr", PluginStatus.ACTIVE);
        Plugin payoneer = plugin("payoneer", PluginStatus.DISABLED);
        given(pluginRepository.findAllByOrderByCodeAsc()).willReturn(List.of(cardQr, payoneer));
        given(paymentMethodRepository.findAllByOrderByCodeAsc()).willReturn(List.of(
                method("CARD", cardQr), method("IPS_QR", cardQr), method("PAYONEER", payoneer)));

        registry.reload();

        assertThat(registry.forMethod("CARD")).hasValueSatisfying(p -> assertThat(p.baseUrl()).isEqualTo("http://card-qr"));
        assertThat(registry.forMethod("IPS_QR")).hasValueSatisfying(p -> assertThat(p.code()).isEqualTo("card-qr"));
        assertThat(registry.forMethod("PAYONEER")).isEmpty();
        assertThat(registry.forMethod("CASH")).isEmpty();
        assertThat(registry.view().instanceId()).isEqualTo("core1");
        assertThat(registry.view().loadedAt()).isEqualTo(NOW);
        assertThat(registry.view().plugins()).extracting(PluginRegistry.RegisteredPlugin::code)
                .containsExactly("card-qr", "payoneer");
    }

    @Test
    void everyRegistryEventReloadsFromTheDatabase() {
        given(pluginRepository.findAllByOrderByCodeAsc()).willReturn(List.of());
        given(paymentMethodRepository.findAllByOrderByCodeAsc()).willReturn(List.of());
        Acknowledgment acknowledgment = mock(Acknowledgment.class);
        RegistryEventsListener listener = new RegistryEventsListener(registry);

        listener.onRegistryEvent("{\"type\":\"PluginRegistered\"}", acknowledgment);
        listener.onRegistryEvent("{\"type\":\"PluginDisabled\"}", acknowledgment);

        verify(pluginRepository, times(2)).findAllByOrderByCodeAsc();
        verify(acknowledgment, times(2)).acknowledge();
    }

    private static Plugin plugin(String code, PluginStatus status) {
        return withId(Plugin.builder().code(code).baseUrl("http://" + code).status(status).build());
    }

    private static PaymentMethod method(String code, Plugin plugin) {
        return withId(PaymentMethod.builder().code(code).name(code).plugin(plugin).currencies(List.of("RSD")).build());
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

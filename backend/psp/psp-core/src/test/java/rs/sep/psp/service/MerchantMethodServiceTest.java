package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import rs.sep.psp.dto.response.MerchantMethodResponse;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.MerchantMethod;
import rs.sep.psp.model.MerchantMethodId;
import rs.sep.psp.model.PaymentMethod;
import rs.sep.psp.model.enums.AuditAction;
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

    @BeforeEach
    void setUp() {
        merchant = withId(Merchant.builder().merchantId("MER-X").build());
        card = withId(PaymentMethod.builder().code("CARD").name("Card").currencies(List.of("RSD", "EUR")).build());
        qr = withId(PaymentMethod.builder().code("IPS_QR").name("IPS QR").currencies(List.of("RSD")).build());
        given(merchantRepository.findById(merchant.getId())).willReturn(Optional.of(merchant));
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

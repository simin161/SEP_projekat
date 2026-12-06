package rs.sep.psp.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.password.PasswordEncoder;
import rs.sep.psp.dto.request.CreateMerchantRequest;
import rs.sep.psp.dto.request.MerchantSettingsRequest;
import rs.sep.psp.dto.response.ApiKeyResponse;
import rs.sep.psp.dto.response.CreateMerchantResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.exception.ForbiddenException;
import rs.sep.psp.exception.NotFoundException;
import rs.sep.psp.model.BaseEntity;
import rs.sep.psp.model.Merchant;
import rs.sep.psp.model.PspUser;
import rs.sep.psp.model.enums.AuditAction;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.repository.MerchantRepository;
import rs.sep.psp.repository.PspUserRepository;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.util.EncryptionService;
import rs.sep.psp.util.TokenGenerator;

import java.lang.reflect.Field;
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

class MerchantServiceTest {

    private static final String IP = "10.0.0.1";

    private final MerchantRepository merchantRepository = mock(MerchantRepository.class);
    private final PspUserRepository userRepository = mock(PspUserRepository.class);
    private final TokenGenerator tokenGenerator = mock(TokenGenerator.class);
    private final EncryptionService encryptionService = mock(EncryptionService.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AuditService auditService = mock(AuditService.class);
    private final MerchantService service = new MerchantService(merchantRepository, userRepository, tokenGenerator,
            encryptionService, passwordEncoder, auditService);
    private final CurrentUser superAdmin = new CurrentUser(UUID.randomUUID(), Role.SUPER_ADMIN, null,
            SessionScope.FULL, "psp:session:x");

    @BeforeEach
    void setUp() {
        given(tokenGenerator.apiSecret()).willReturn("plain-secret");
        given(tokenGenerator.merchantId()).willReturn("MER-ABCDEFGH2345");
        given(tokenGenerator.temporaryPassword()).willReturn("TempPass2345abcd");
        given(encryptionService.encrypt("plain-secret")).willReturn(new byte[]{7, 7});
        given(passwordEncoder.encode("TempPass2345abcd")).willReturn("bcrypt-hash");
        given(merchantRepository.saveAndFlush(any())).willAnswer(call -> withId(call.getArgument(0)));
        given(userRepository.save(any())).willAnswer(call -> withId(call.getArgument(0)));
    }

    @Test
    void createReturnsTheSecretAndTemporaryPasswordButStoresNeitherInPlainText() {
        CreateMerchantResponse response = service.create(request(" Shop@Example.com "), superAdmin, IP);

        assertThat(response.apiSecret()).isEqualTo("plain-secret");
        assertThat(response.temporaryPassword()).isEqualTo("TempPass2345abcd");
        assertThat(response.adminEmail()).isEqualTo("shop@example.com");
        assertThat(response.merchant().merchantId()).isEqualTo("MER-ABCDEFGH2345");
        assertThat(response.merchant().status()).isEqualTo(MerchantStatus.ACTIVE);

        ArgumentCaptor<Merchant> merchant = ArgumentCaptor.forClass(Merchant.class);
        verify(merchantRepository).saveAndFlush(merchant.capture());
        assertThat(merchant.getValue().getApiSecretEnc()).containsExactly(7, 7);
    }

    @Test
    void createMakesAMerchantAdminWhoMustChangeThePassword() {
        service.create(request("shop@example.com"), superAdmin, IP);

        ArgumentCaptor<PspUser> user = ArgumentCaptor.forClass(PspUser.class);
        verify(userRepository).save(user.capture());
        assertThat(user.getValue().getRole()).isEqualTo(Role.MERCHANT_ADMIN);
        assertThat(user.getValue().getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(user.getValue().isMustChangePassword()).isTrue();
        assertThat(user.getValue().getMerchant()).isNotNull();
        verify(auditService).log(eq(superAdmin.userId()), any(), eq(AuditAction.MERCHANT_CREATED), eq("merchant"),
                any(), any(), eq(IP), any());
    }

    @Test
    void createRejectsAnEmailThatIsAlreadyTaken() {
        given(userRepository.findByEmail("shop@example.com")).willReturn(Optional.of(new PspUser()));

        assertThatThrownBy(() -> service.create(request("shop@example.com"), superAdmin, IP))
                .isInstanceOf(ConflictException.class)
                .hasFieldOrPropertyWithValue("code", "user.emailTaken");
        verify(merchantRepository, never()).saveAndFlush(any());
    }

    @Test
    void suspendingAMerchantIsAudited() {
        Merchant merchant = withId(Merchant.builder().merchantId("MER-X").build());
        given(merchantRepository.findById(merchant.getId())).willReturn(Optional.of(merchant));

        assertThat(service.setStatus(merchant.getId(), MerchantStatus.SUSPENDED, superAdmin, IP).status())
                .isEqualTo(MerchantStatus.SUSPENDED);
        verify(auditService).log(eq(superAdmin.userId()), any(), eq(AuditAction.MERCHANT_STATUS_CHANGED),
                eq("merchant"), eq(merchant.getId().toString()), any(), eq(IP), any());
    }

    @Test
    void settingTheSameStatusChangesNothing() {
        Merchant merchant = withId(Merchant.builder().merchantId("MER-X").build());
        given(merchantRepository.findById(merchant.getId())).willReturn(Optional.of(merchant));

        service.setStatus(merchant.getId(), MerchantStatus.ACTIVE, superAdmin, IP);

        verifyNoInteractions(auditService);
    }

    @Test
    void unknownMerchantIs404() {
        UUID id = UUID.randomUUID();
        given(merchantRepository.findById(id)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(id))
                .isInstanceOf(NotFoundException.class)
                .hasFieldOrPropertyWithValue("code", "merchant.notFound");
    }

    @Test
    void rotatingTheApiKeyReturnsANewSecretOnceAndStoresItEncrypted() {
        Merchant merchant = withId(Merchant.builder().merchantId("MER-X").apiSecretEnc(new byte[]{1}).build());
        given(merchantRepository.findByIdForUpdate(merchant.getId())).willReturn(Optional.of(merchant));
        given(tokenGenerator.apiSecret()).willReturn("new-secret");
        given(encryptionService.encrypt("new-secret")).willReturn(new byte[]{9, 9});

        ApiKeyResponse response = service.rotateApiKey(merchant.getId(), superAdmin, IP);

        assertThat(response).isEqualTo(new ApiKeyResponse("MER-X", "new-secret"));
        assertThat(merchant.getApiSecretEnc()).containsExactly(9, 9);
        verify(auditService).log(any(), any(), eq(AuditAction.API_KEY_ROTATED), eq("merchant"),
                eq(merchant.getId().toString()), any(), eq(IP), any());
    }

    @Test
    void merchantUpdatesItsOwnUrls() {
        Merchant merchant = withId(Merchant.builder().merchantId("MER-X").webhookUrl("http://old").build());
        given(merchantRepository.findById(merchant.getId())).willReturn(Optional.of(merchant));

        service.updateSettings(merchant.getId(), new MerchantSettingsRequest("http://new/webhook", "http://new/s",
                "http://new/f", "http://new/e"), superAdmin, IP);

        assertThat(merchant.getWebhookUrl()).isEqualTo("http://new/webhook");
        assertThat(merchant.getErrorUrl()).isEqualTo("http://new/e");
        verify(auditService).log(any(), any(), eq(AuditAction.MERCHANT_SETTINGS_UPDATED), any(), any(), any(),
                eq(IP), any());
    }

    @Test
    void suspendedMerchantCannotUseThePortal() {
        Merchant merchant = withId(Merchant.builder().merchantId("MER-X").status(MerchantStatus.SUSPENDED).build());
        given(merchantRepository.findById(merchant.getId())).willReturn(Optional.of(merchant));
        given(merchantRepository.findByIdForUpdate(merchant.getId())).willReturn(Optional.of(merchant));

        assertThatThrownBy(() -> service.profile(merchant.getId()))
                .isInstanceOf(ForbiddenException.class)
                .hasFieldOrPropertyWithValue("code", "merchant.suspended");
        assertThatThrownBy(() -> service.rotateApiKey(merchant.getId(), superAdmin, IP))
                .isInstanceOf(ForbiddenException.class);
    }

    private static CreateMerchantRequest request(String adminEmail) {
        return new CreateMerchantRequest("Parking", adminEmail, "http://localhost:8081/webhooks/psp",
                "http://localhost:5173/success", "http://localhost:5173/failed", "http://localhost:5173/error");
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

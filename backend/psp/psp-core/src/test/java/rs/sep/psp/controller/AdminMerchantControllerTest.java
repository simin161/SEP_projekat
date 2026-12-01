package rs.sep.psp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.response.CreateMerchantResponse;
import rs.sep.psp.dto.response.MerchantResponse;
import rs.sep.psp.model.enums.MerchantStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.MerchantMethodService;
import rs.sep.psp.service.MerchantService;
import rs.sep.psp.util.ClientIpResolver;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminMerchantController.class)
@Import({SecurityConfig.class, ClientIpResolver.class})
class AdminMerchantControllerTest {

    private static final String VALID_BODY = """
            {"name":"Parking","adminEmail":"shop@example.com",
             "webhookUrl":"http://localhost:8081/webhooks/psp","successUrl":"http://localhost:5173/success",
             "failedUrl":"http://localhost:5173/failed","errorUrl":"http://localhost:5173/error"}""";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    MerchantService merchantService;

    @MockitoBean
    MerchantMethodService merchantMethodService;

    @MockitoBean
    SessionService sessionService;

    @Test
    void superAdminCreatesAMerchantAndSeesTheSecretOnce() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);
        given(merchantService.create(any(), any(), any())).willReturn(
                new CreateMerchantResponse(merchant(), "plain-secret", "shop@example.com", "TempPass2345abcd"));

        mvc.perform(post("/api/admin/merchants").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.apiSecret").value("plain-secret"))
                .andExpect(jsonPath("$.temporaryPassword").value("TempPass2345abcd"))
                .andExpect(jsonPath("$.merchant.merchantId").value("MER-ABCDEFGH2345"));
    }

    @Test
    void listNeverContainsTheSecret() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);
        given(merchantService.list()).willReturn(List.of(merchant()));

        mvc.perform(get("/api/admin/merchants").header("Authorization", "Bearer admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].merchantId").value("MER-ABCDEFGH2345"))
                .andExpect(jsonPath("$[0].apiSecret").doesNotExist())
                .andExpect(jsonPath("$[0].apiSecretEnc").doesNotExist());
    }

    @Test
    void merchantAdminCannotCreateMerchants() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);

        mvc.perform(post("/api/admin/merchants").header("Authorization", "Bearer merchant")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(merchantService);
    }

    @Test
    void superAdminWithoutMfaCannotCreateMerchants() throws Exception {
        givenSession("half", Role.SUPER_ADMIN, SessionScope.MFA_PENDING);

        mvc.perform(post("/api/admin/merchants").header("Authorization", "Bearer half")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidUrlsAndEmailAreA400() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);

        mvc.perform(post("/api/admin/merchants").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Parking","adminEmail":"nope","webhookUrl":"javascript:alert(1)",
                                 "successUrl":"http://a","failedUrl":"http://a","errorUrl":"ftp://a"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void unknownStatusValueIsA400() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);

        mvc.perform(patch("/api/admin/merchants/" + UUID.randomUUID() + "/status")
                        .header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"status":"DELETED"}"""))
                .andExpect(status().isBadRequest());
    }

    @Test
    void blankProviderMerchantIdIsA400() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);

        mvc.perform(put("/api/admin/merchants/" + UUID.randomUUID() + "/methods/CARD/provider")
                        .header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"providerMerchantId":"  "}"""))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(merchantMethodService);
    }

    @Test
    void merchantAdminCannotSetProviderIds() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);

        mvc.perform(put("/api/admin/merchants/" + UUID.randomUUID() + "/methods/CARD/provider")
                        .header("Authorization", "Bearer merchant")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"providerMerchantId":"BANK-MER-1"}"""))
                .andExpect(status().isForbidden());
        verifyNoInteractions(merchantMethodService);
    }

    private static MerchantResponse merchant() {
        return new MerchantResponse(UUID.randomUUID(), "MER-ABCDEFGH2345", "Parking", MerchantStatus.ACTIVE,
                "http://localhost:8081/webhooks/psp", "http://localhost:5173/success", "http://localhost:5173/failed",
                "http://localhost:5173/error", 600, Instant.parse("2026-12-01T10:00:00Z"));
    }

    private void givenSession(String token, Role role, SessionScope scope) {
        UUID merchantId = role == Role.MERCHANT_ADMIN ? UUID.randomUUID() : null;
        given(sessionService.find(token)).willReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), role, merchantId, scope, "psp:session:" + token)));
    }
}

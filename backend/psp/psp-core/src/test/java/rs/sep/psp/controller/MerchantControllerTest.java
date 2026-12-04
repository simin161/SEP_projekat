package rs.sep.psp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.response.ApiKeyResponse;
import rs.sep.psp.exception.ConflictException;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.MerchantMethodService;
import rs.sep.psp.service.MerchantService;
import rs.sep.psp.util.ClientIpResolver;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MerchantController.class)
@Import({SecurityConfig.class, ClientIpResolver.class})
class MerchantControllerTest {

    private static final UUID OWN_MERCHANT = UUID.randomUUID();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    MerchantService merchantService;

    @MockitoBean
    MerchantMethodService merchantMethodService;

    @MockitoBean
    SessionService sessionService;

    @Test
    void merchantIdAlwaysComesFromTheSession() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);

        mvc.perform(put("/api/merchant/methods/CARD").header("Authorization", "Bearer merchant")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"active":true,"merchantId":"%s"}""".formatted(UUID.randomUUID())))
                .andExpect(status().isOk());
        verify(merchantMethodService).setActive(eq(OWN_MERCHANT), eq("CARD"), eq(true), any(), any());
    }

    @Test
    void lastActiveMethodConflictIsA409() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);
        given(merchantMethodService.setActive(any(), any(), eq(false), any(), any()))
                .willThrow(new ConflictException("method.lastActive", "At least one payment method must stay active"));

        mvc.perform(put("/api/merchant/methods/CARD").header("Authorization", "Bearer merchant")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"active":false}"""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("method.lastActive"));
    }

    @Test
    void missingActiveFlagIsA400() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);

        mvc.perform(put("/api/merchant/methods/CARD").header("Authorization", "Bearer merchant")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(merchantMethodService);
    }

    @Test
    void rotationReturnsTheNewSecret() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);
        given(merchantService.rotateApiKey(eq(OWN_MERCHANT), any(), any()))
                .willReturn(new ApiKeyResponse("MER-X", "new-secret"));

        mvc.perform(post("/api/merchant/api-key/rotate").header("Authorization", "Bearer merchant"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.apiSecret").value("new-secret"));
    }

    @Test
    void superAdminCannotUseTheMerchantPortal() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);

        mvc.perform(get("/api/merchant/profile").header("Authorization", "Bearer admin"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(merchantService);
    }

    @Test
    void merchantAdminWithoutMfaCannotUseThePortal() throws Exception {
        givenSession("half", Role.MERCHANT_ADMIN, SessionScope.MFA_PENDING);

        mvc.perform(get("/api/merchant/methods").header("Authorization", "Bearer half"))
                .andExpect(status().isForbidden());
    }

    private void givenSession(String token, Role role, SessionScope scope) {
        UUID merchantId = role == Role.MERCHANT_ADMIN ? OWN_MERCHANT : null;
        given(sessionService.find(token)).willReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), role, merchantId, scope, "psp:session:" + token)));
    }
}

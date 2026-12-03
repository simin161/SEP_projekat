package rs.sep.psp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.response.LoginResponse;
import rs.sep.psp.exception.InvalidCredentialsException;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.AuthService;
import rs.sep.psp.util.ClientIpResolver;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, ClientIpResolver.class})
class AuthControllerSecurityTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AuthService authService;

    @MockitoBean
    SessionService sessionService;

    @Test
    void loginIsOpenAndReturnsTheToken() throws Exception {
        given(authService.login(any(), any())).willReturn(new LoginResponse("t", SessionScope.PASSWORD_CHANGE));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin@psp.local","password":"ChangeMe12345"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("t"))
                .andExpect(jsonPath("$.next").value("PASSWORD_CHANGE"));
    }

    @Test
    void wrongCredentialsGiveAGeneric401() throws Exception {
        given(authService.login(any(), any())).willThrow(new InvalidCredentialsException());

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"admin@psp.local","password":"wrong"}"""))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.invalidCredentials"));
    }

    @Test
    void malformedLoginIsA400WithFieldErrors() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":""}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("request.invalid"))
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    @Test
    void meWithoutATokenIs401() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("auth.unauthenticated"));
    }

    @Test
    void mfaLoginNeedsTheTokenFromThePasswordStep() throws Exception {
        mvc.perform(post("/api/auth/login/mfa").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"code":"123456"}"""))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownTokenIs401() throws Exception {
        given(sessionService.find("expired")).willReturn(Optional.empty());

        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer expired"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void restrictedSessionCannotReachTheAdminApi() throws Exception {
        givenSession("restricted", Role.SUPER_ADMIN, SessionScope.PASSWORD_CHANGE);

        mvc.perform(get("/api/admin/merchants").header("Authorization", "Bearer restricted"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("auth.forbidden"));
    }

    @Test
    void superAdminCannotReachTheMerchantApi() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);

        mvc.perform(get("/api/merchant/methods").header("Authorization", "Bearer admin"))
                .andExpect(status().isForbidden());
    }

    @Test
    void merchantAdminCannotReachTheAdminApi() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN, SessionScope.FULL);

        mvc.perform(get("/api/admin/merchants").header("Authorization", "Bearer merchant"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unlistedPathsAreDeniedEvenWithAFullSession() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN, SessionScope.FULL);

        mvc.perform(get("/internal/anything").header("Authorization", "Bearer admin"))
                .andExpect(status().isForbidden());
    }

    private void givenSession(String token, Role role, SessionScope scope) {
        UUID merchantId = role == Role.MERCHANT_ADMIN ? UUID.randomUUID() : null;
        given(sessionService.find(token)).willReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), role, merchantId, scope, "psp:session:" + token)));
    }
}

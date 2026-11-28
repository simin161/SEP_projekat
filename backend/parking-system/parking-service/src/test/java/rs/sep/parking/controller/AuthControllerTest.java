package rs.sep.parking.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import rs.sep.parking.exceptions.DuplicateFoundException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.TestPropertySource;
import rs.sep.parking.config.ClockConfig;
import rs.sep.parking.config.JwtConfig;
import rs.sep.parking.config.JwtProperties;
import rs.sep.parking.config.SecurityConfig;
import rs.sep.parking.dto.auth.LoginRequest;
import rs.sep.parking.dto.auth.RegisterRequest;
import rs.sep.parking.dto.auth.TokenResponse;
import rs.sep.parking.dto.auth.UserResponse;
import rs.sep.parking.model.AppUser;
import rs.sep.parking.model.enums.UserRole;
import rs.sep.parking.service.AuthService;
import rs.sep.parking.service.TokenService;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static rs.sep.parking.common.constants.ErrorMessages.EMAIL_TAKEN;
import static rs.sep.parking.common.constants.ErrorMessages.INVALID_CREDENTIALS;

@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, JwtConfig.class, ClockConfig.class, TokenService.class})
@TestPropertySource(properties = {
        "sep.jwt.secret=test-only-jwt-secret-0123456789abcdef",
        "sep.jwt.ttl=PT30M"
})
class AuthControllerTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    TokenService tokenService;

    @Autowired
    JwtEncoder jwtEncoder;

    @Autowired
    JwtProperties jwtProperties;

    @MockitoBean
    AuthService registrationService;

    @Test
    void registersDriverWithNormalizedEmail() throws Exception {
        given(registrationService.register(any()))
                .willReturn(new UserResponse(UUID.randomUUID(), "ana@example.com", "Ana A"));

        post("/api/auth/register", """
                {"email":" Ana@Example.com ","fullName":"Ana A","password":"lozinka12345"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("ana@example.com"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        ArgumentCaptor<RegisterRequest> captor = ArgumentCaptor.forClass(RegisterRequest.class);
        verify(registrationService).register(captor.capture());
        assertThat(captor.getValue().email()).isEqualTo("ana@example.com");
    }

    @Test
    void duplicateEmailIsConflict() throws Exception {
        given(registrationService.register(any()))
                .willThrow(new DuplicateFoundException(EMAIL_TAKEN));

        post("/api/auth/register", """
                {"email":"ANA@example.com","fullName":"Ana A","password":"lozinka12345"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(EMAIL_TAKEN));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "kratka1",                  // too short
            "samoslovaaaaaa",           // no digit
            "123456789012",             // no letter
            "abcdefghij1234567890abcdefghij1234567890abcdefghij1234567890abcdefghij123" // 73 chars
    })
    void weakPasswordIsBadRequest(String password) throws Exception {
        post("/api/auth/register", """
                {"email":"ana@example.com","fullName":"Ana A","password":"%s"}""".formatted(password))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[*].field").value(hasItem("password")))
                .andExpect(jsonPath("$.errors[*].rejectedValue").isEmpty());

        verify(registrationService, never()).register(any());
    }

    @Test
    void passwordOverBcryptByteLimitIsBadRequest() throws Exception {
        String password = "š".repeat(40) + "a1"; // 42 characters, 82 UTF-8 bytes

        post("/api/auth/register", """
                {"email":"ana@example.com","fullName":"Ana A","password":"%s"}""".formatted(password))
                .andExpect(status().isBadRequest());

        verify(registrationService, never()).register(any());
    }

    @Test
    void invalidEmailIsBadRequest() throws Exception {
        post("/api/auth/register", """
                {"email":"not-an-email","fullName":"Ana A","password":"lozinka12345"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("email"));
    }

    @Test
    void loginReturnsBearerToken() throws Exception {
        given(registrationService.login(any())).willReturn(new TokenResponse("jwt", "Bearer", 1800));

        post("/api/auth/login", """
                {"email":" ANA@example.com ","password":"lozinka12345"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(1800));

        ArgumentCaptor<LoginRequest> captor = ArgumentCaptor.forClass(LoginRequest.class);
        verify(registrationService).login(captor.capture());
        assertThat(captor.getValue().email()).isEqualTo("ana@example.com");
    }

    @Test
    void badCredentialsAreUnauthorized() throws Exception {
        given(registrationService.login(any())).willThrow(new BadCredentialsException(INVALID_CREDENTIALS));

        post("/api/auth/login", """
                {"email":"ana@example.com","password":"pogresna12345"}""")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(INVALID_CREDENTIALS));
    }

    @Test
    void blankLoginIsBadRequest() throws Exception {
        post("/api/auth/login", """
                {"email":"","password":""}""")
                .andExpect(status().isBadRequest());

        verify(registrationService, never()).login(any());
    }

    @Test
    void protectedEndpointNeedsToken() throws Exception {
        mvc.perform(get("/api/vehicles")).andExpect(status().isUnauthorized());
    }

    @Test
    void validTokenPassesSecurity() throws Exception {
        String token = tokenService.issue(driver()).accessToken();

        // No controller is mapped yet, so getting past security means 404 instead of 401.
        mvc.perform(get("/api/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        Clock thirtyOneMinutesAgo = Clock.fixed(Instant.now().minus(Duration.ofMinutes(31)), ZoneOffset.UTC);
        String token = new TokenService(jwtEncoder, jwtProperties, thirtyOneMinutesAgo).issue(driver()).accessToken();

        mvc.perform(get("/api/vehicles").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedTokenIsRejected() throws Exception {
        String token = tokenService.issue(driver()).accessToken();
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("AA") ? "BB" : "AA");

        mvc.perform(get("/api/vehicles").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    private static AppUser driver() {
        AppUser user = mock(AppUser.class);
        given(user.getId()).willReturn(UUID.randomUUID());
        given(user.getEmail()).willReturn("ana@example.com");
        given(user.getRole()).willReturn(UserRole.DRIVER);
        return user;
    }

    private ResultActions post(String path, String json) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }
}

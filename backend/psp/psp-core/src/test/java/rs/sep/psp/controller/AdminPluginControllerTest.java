package rs.sep.psp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.response.PluginResponse;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.PluginRegistry;
import rs.sep.psp.service.PluginService;
import rs.sep.psp.util.ClientIpResolver;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminPluginController.class)
@Import({SecurityConfig.class, ClientIpResolver.class})
class AdminPluginControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PluginService pluginService;

    @MockitoBean
    PluginRegistry pluginRegistry;

    @MockitoBean
    SessionService sessionService;

    @Test
    void superAdminRegistersAPlugin() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN);
        given(pluginService.register(any(), any(), any())).willReturn(new PluginResponse(UUID.randomUUID(),
                "payoneer", "http://localhost:8099", null, "1.0.0", PluginStatus.ACTIVE, Instant.now(),
                List.of("PAYONEER")));

        mvc.perform(post("/api/admin/plugins").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"code":"payoneer","baseUrl":"http://localhost:8099"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.methods[0]").value("PAYONEER"));
    }

    @Test
    void invalidCodeUrlAndFingerprintAreA400() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN);

        mvc.perform(post("/api/admin/plugins").header("Authorization", "Bearer admin")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"code":"Payoneer!","baseUrl":"file:///etc/passwd","certFingerprint":"xyz"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3));
        verifyNoInteractions(pluginService);
    }

    @Test
    void merchantAdminCannotRegisterPlugins() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN);

        mvc.perform(post("/api/admin/plugins").header("Authorization", "Bearer merchant")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"code":"payoneer","baseUrl":"http://localhost:8099"}"""))
                .andExpect(status().isForbidden());
        verifyNoInteractions(pluginService);
    }

    private void givenSession(String token, Role role) {
        UUID merchantId = role == Role.MERCHANT_ADMIN ? UUID.randomUUID() : null;
        given(sessionService.find(token)).willReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), role, merchantId, SessionScope.FULL, "psp:session:" + token)));
    }
}

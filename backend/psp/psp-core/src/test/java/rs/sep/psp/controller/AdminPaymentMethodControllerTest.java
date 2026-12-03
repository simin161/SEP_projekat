package rs.sep.psp.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import rs.sep.psp.config.SecurityConfig;
import rs.sep.psp.dto.response.PaymentMethodResponse;
import rs.sep.psp.model.enums.PluginStatus;
import rs.sep.psp.model.enums.Role;
import rs.sep.psp.security.CurrentUser;
import rs.sep.psp.security.SessionScope;
import rs.sep.psp.security.SessionService;
import rs.sep.psp.service.PaymentMethodService;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminPaymentMethodController.class)
@Import(SecurityConfig.class)
class AdminPaymentMethodControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    PaymentMethodService paymentMethodService;

    @MockitoBean
    SessionService sessionService;

    @Test
    void superAdminSeesThePaymentMethods() throws Exception {
        givenSession("admin", Role.SUPER_ADMIN);
        given(paymentMethodService.listAll()).willReturn(List.of(new PaymentMethodResponse(UUID.randomUUID(),
                "CARD", "Card", List.of("RSD", "EUR", "USD"), true, "card-qr", PluginStatus.ACTIVE)));

        mvc.perform(get("/api/admin/payment-methods").header("Authorization", "Bearer admin"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("CARD"))
                .andExpect(jsonPath("$[0].pluginCode").value("card-qr"))
                .andExpect(jsonPath("$[0].currencies.length()").value(3));
    }

    @Test
    void merchantAdminCannotListAllMethods() throws Exception {
        givenSession("merchant", Role.MERCHANT_ADMIN);

        mvc.perform(get("/api/admin/payment-methods").header("Authorization", "Bearer merchant"))
                .andExpect(status().isForbidden());
    }

    private void givenSession(String token, Role role) {
        UUID merchantId = role == Role.MERCHANT_ADMIN ? UUID.randomUUID() : null;
        given(sessionService.find(token)).willReturn(Optional.of(
                new CurrentUser(UUID.randomUUID(), role, merchantId, SessionScope.FULL, "psp:session:" + token)));
    }
}

package rs.sep.plugin.card.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Pravi SecurityConfig: /capabilities je javan, sve ostalo sto nije navedeno je zabranjeno. */
@WebMvcTest(CapabilitiesController.class)
@Import(CapabilitiesControllerTest.TestBeans.class)
class CapabilitiesControllerTest {

    @TestConfiguration
    @ComponentScan(basePackages = "rs.sep.plugin.card.config", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.SecurityConfig"))
    static class TestBeans {
    }

    @Autowired
    MockMvc mvc;

    @Test
    void answersInTheShapeThePspRegistryExpects() throws Exception {
        mvc.perform(get("/capabilities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.methods[0]").value("CARD"))
                .andExpect(jsonPath("$.methods[1]").value("IPS_QR"))
                .andExpect(jsonPath("$.methods.length()").value(2))
                .andExpect(jsonPath("$.currencies[0]").value("RSD"))
                .andExpect(jsonPath("$.currencies.length()").value(3))
                .andExpect(jsonPath("$.version").value("0.1.0"));
    }

    @Test
    void onlyGetIsOpen() throws Exception {
        mvc.perform(post("/capabilities")).andExpect(status().isForbidden());
    }
}

package rs.sep.plugin.crypto.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CapabilitiesController.class)
@Import(CapabilitiesControllerTest.RealSecurity.class)
class CapabilitiesControllerTest {

    @TestConfiguration
    @ComponentScan(basePackages = "rs.sep.plugin.crypto.config", useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(type = FilterType.REGEX, pattern = ".*\\.SecurityConfig"))
    static class RealSecurity {
    }

    @Autowired
    MockMvc mvc;

    @Test
    void describesThePluginWithoutSignature() throws Exception {
        mvc.perform(get("/capabilities"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"methods":["CRYPTO"],"currencies":["RSD","EUR","USD"],"version":"0.1.0"}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void onlyGetIsOpen() throws Exception {
        mvc.perform(post("/capabilities")).andExpect(status().isForbidden());
    }
}

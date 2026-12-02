package dev.guidedmapping.app.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class HostHeaderFilterTest {

    @Autowired
    MockMvc mvc;

    @Test
    void loopbackWithPortIsAllowed() throws Exception {
        mvc.perform(get("/api/config").header("Host", "127.0.0.1:8090")).andExpect(status().isOk());
    }

    @Test
    void otherHostIsRejected() throws Exception {
        mvc.perform(get("/api/config").header("Host", "evil.example"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("HOST_NOT_ALLOWED"));
    }

    @Test
    void hostIsCaseInsensitive() throws Exception {
        mvc.perform(get("/api/config").header("Host", "LocalHost:8090")).andExpect(status().isOk());
    }

    @Test
    void hostNameParsing() {
        assertThat(HostHeaderFilter.hostName("[::1]:8090")).isEqualTo("::1");
        assertThat(HostHeaderFilter.hostName("localhost")).isEqualTo("localhost");
        assertThat(HostHeaderFilter.hostName("")).isNull();
    }
}

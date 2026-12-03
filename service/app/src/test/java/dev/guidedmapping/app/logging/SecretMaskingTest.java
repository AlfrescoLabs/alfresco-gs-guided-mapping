package dev.guidedmapping.app.logging;

import static dev.guidedmapping.app.ApiTestSupport.connectionJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import dev.guidedmapping.app.ApiTestSupport;
import dev.guidedmapping.app.FakeConnectorConfig;
import dev.guidedmapping.core.testing.FakeConnector;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(FakeConnectorConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class SecretMaskingTest {

    @Autowired
    MockMvc mvc;

    @Test
    void logsOfAddTestAndFailedSignInHoldNoPassword(CapturedOutput output) throws Exception {
        ApiTestSupport.Client client = ApiTestSupport.start(mvc);
        for (String password : new String[] {FakeConnector.PASSWORD, "wrong-password-123"}) {
            mvc.perform(post("/api/connections")
                    .header("Host", "localhost")
                    .session(client.session())
                    .cookie(client.csrfCookie())
                    .header("X-XSRF-TOKEN", client.csrfCookie().getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(connectionJson("https://alfresco.acme.com", password, false)));
        }
        String basic = Base64.getEncoder().encodeToString(("admin:" + FakeConnector.PASSWORD).getBytes());
        assertThat(output.getAll())
                .contains("SIGN_IN_FAILED")
                .doesNotContain(FakeConnector.PASSWORD)
                .doesNotContain("wrong-password-123")
                .doesNotContain(basic);
    }

    @Test
    void stackTracesHoldNoPassword(CapturedOutput output) {
        IllegalStateException error = new IllegalStateException(
                "request failed",
                new IllegalArgumentException("{\"password\":\"trace-s3cret\"} Authorization: Basic YWRtaW46dHJhY2U="));
        LoggerFactory.getLogger(SecretMaskingTest.class).error("call failed", error);
        assertThat(output.getAll())
                .contains("IllegalArgumentException")
                .doesNotContain("trace-s3cret")
                .doesNotContain("YWRtaW46dHJhY2U=");
    }

    @Test
    void maskHidesPasswordsAndAuthorization() {
        assertThat(SecretMaskingConverter.mask("{\"user\":\"a\",\"password\":\"s3cret\"}"))
                .isEqualTo("{\"user\":\"a\",\"password\":\"***\"}");
        assertThat(SecretMaskingConverter.mask("Settings[password=s3cret, x=1]"))
                .isEqualTo("Settings[password=***, x=1]");
        assertThat(SecretMaskingConverter.mask("Authorization: Basic YWRtaW46c2VjcmV0"))
                .doesNotContain("YWRtaW46c2VjcmV0");
        assertThat(SecretMaskingConverter.mask("header Basic YWRtaW46c2VjcmV0")).doesNotContain("YWRtaW46c2VjcmV0");
        assertThat(SecretMaskingConverter.mask(null)).isNull();
    }
}

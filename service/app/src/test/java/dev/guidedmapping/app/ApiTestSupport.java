package dev.guidedmapping.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/** Helpers for MockMvc tests: a session plus the CSRF cookie from GET /api/config. */
public final class ApiTestSupport {

    private ApiTestSupport() {}

    public record Client(MockHttpSession session, Cookie csrfCookie) {}

    public static Client start(MockMvc mvc) throws Exception {
        MvcResult result =
                mvc.perform(get("/api/config").header("Host", "localhost")).andReturn();
        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        return new Client(session, cookie);
    }

    public static String connectionJson(String baseUrl, String password, boolean allowInsecure) {
        return "{\"name\":\"Acme Alfresco\",\"connector\":\"fake\",\"baseUrl\":\"" + baseUrl
                + "\",\"username\":\"admin\"," + "\"password\":\"" + password + "\",\"allowInsecureHttp\":"
                + allowInsecure + "}";
    }
}

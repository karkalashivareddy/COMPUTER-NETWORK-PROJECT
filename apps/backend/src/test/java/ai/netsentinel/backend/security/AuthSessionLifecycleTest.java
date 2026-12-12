package ai.netsentinel.backend.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.mock.web.MockHttpSession;

import com.jayway.jsonpath.JsonPath;

import ai.netsentinel.backend.auth.AuthController;
import ai.netsentinel.backend.config.AppProperties;
import ai.netsentinel.backend.security.SecurityConfig;

@WebMvcTest(controllers = AuthController.class)
@Import({ SecurityConfig.class, AuthSessionLifecycleTest.TestBeans.class })
class AuthSessionLifecycleTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private InMemoryUserDetailsManager users;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void resetAdminFixture() {
        users.updateUser(User.withUsername("admin@example.test")
                .password(passwordEncoder.encode("correct-horse-battery"))
                .roles("ADMIN")
                .build());
    }

    @Test
    void loginRotatesExistingSessionAndLogoutRevokesItAndExpiresConfiguredCookies() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String preLoginSessionId = session.getId();
        Csrf csrf = csrf();
        mvc.perform(post("/api/v1/auth/login")
                .session(session)
                .cookie(csrf.cookie())
                .header("X-XSRF-TOKEN", csrf.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@example.test\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isOk());

        assertThat(session.getId()).isNotEqualTo(preLoginSessionId);
        mvc.perform(get("/api/v1/auth/session").session(session))
                .andExpect(status().isOk())
                .andExpect(result -> {
                    Boolean authenticated = JsonPath.read(result.getResponse().getContentAsString(), "$.authenticated");
                    assertThat(authenticated).isTrue();
                });

        MvcResult logout = mvc.perform(post("/api/v1/auth/logout")
                .session(session)
                .cookie(csrf.cookie())
                .header("X-XSRF-TOKEN", csrf.token()))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(session.isInvalid()).isTrue();
        assertThat(logout.getResponse().getHeaders("Set-Cookie"))
                .anySatisfy(header -> assertThat(header).contains("NS_SESSION=").contains("Max-Age=0"))
                .anySatisfy(header -> assertThat(header).contains("XSRF-TOKEN=").contains("Max-Age=0"));
    }

    @Test
    void loginAndLogoutRejectRequestsWithoutCsrfToken() throws Exception {
        mvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@example.test\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isForbidden());
    }

    @Test
    void disabledAccountGetsTheSameGenericUnauthorizedMessageAsBadCredentials() throws Exception {
        Csrf csrf = csrf();
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                .cookie(csrf.cookie())
                .header("X-XSRF-TOKEN", csrf.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"disabled@example.test\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("Invalid email or password.")
                .doesNotContain("disabled@example.test");
    }

    @Test
    void roleRevocationIsAppliedToAnExistingSessionOnItsNextRequest() throws Exception {
        MockHttpSession session = loggedInAdminSession();
        UserDetails admin = users.loadUserByUsername("admin@example.test");
        users.updateUser(User.withUserDetails(admin).roles("ANALYST").build());

        mvc.perform(get("/api/v1/admin/audit").session(session))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("ANALYST"));
    }

    @Test
    void accountDisablementInvalidatesAnExistingSession() throws Exception {
        MockHttpSession session = loggedInAdminSession();
        UserDetails admin = users.loadUserByUsername("admin@example.test");
        users.updateUser(User.withUserDetails(admin).disabled(true).build());

        MvcResult result = mvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(session.isInvalid()).isTrue();
        assertThat(result.getResponse().getContentAsString()).contains("Authentication is required.")
                .doesNotContain("admin@example.test");
    }

    private MockHttpSession loggedInAdminSession() throws Exception {
        MockHttpSession session = new MockHttpSession();
        Csrf csrf = csrf();
        mvc.perform(post("/api/v1/auth/login")
                .session(session)
                .cookie(csrf.cookie())
                .header("X-XSRF-TOKEN", csrf.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"admin@example.test\",\"password\":\"correct-horse-battery\"}"))
                .andExpect(status().isOk());
        return session;
    }

    private Csrf csrf() throws Exception {
        MvcResult result = mvc.perform(get("/api/v1/auth/csrf")).andExpect(status().isOk()).andReturn();
        String token = JsonPath.read(result.getResponse().getContentAsString(), "$.token");
        return new Csrf(result.getResponse().getCookie("XSRF-TOKEN"), token);
    }

    private record Csrf(jakarta.servlet.http.Cookie cookie, String token) {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestBeans {
        @Bean
        AppProperties appProperties() {
            return new AppProperties("jdbc:clickhouse://localhost:8123/netsentinel", "netsentinel", "test-secret",
                    "http://localhost:18000", false, "", "http://localhost:15180", false,
                    Duration.ofHours(8), 500, 1000, 90);
        }

        @Bean
        LoginRateLimiter loginRateLimiter() {
            return new LoginRateLimiter();
        }

        @Bean
        InMemoryUserDetailsManager userDetailsService(PasswordEncoder encoder) {
            return new InMemoryUserDetailsManager(User.withUsername("admin@example.test")
                    .password(encoder.encode("correct-horse-battery"))
                    .roles("ADMIN")
                    .build(), User.withUsername("disabled@example.test")
                            .password(encoder.encode("correct-horse-battery"))
                            .roles("ADMIN")
                            .disabled(true)
                            .build());
        }
    }
}

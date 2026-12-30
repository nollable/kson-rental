package com.kson.rental.controllers;

import com.kson.rental.dao.BookingRepo;
import com.kson.rental.dao.UserRepo;
import com.kson.rental.entities.User;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Hela inloggningsflödet med riktig session och riktig CSRF-token, så som frontenden gör det
 * (utan testhjälparna user() och csrf()).
 *
 * Körs i en ny Spring-kontext: csrf() i de andra testklasserna byter permanent ut CSRF-lagringen
 * i den delade kontexten, och då skickas ingen XSRF-TOKEN-cookie.
 */
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_CLASS)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class SessionLoginTest {

    private static final String PASSWORD = "secret123";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepo userRepo;

    @Autowired
    private BookingRepo bookingRepo;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private User admin;

    @BeforeEach
    void setUp() {
        bookingRepo.deleteAll();
        userRepo.deleteAll();
        admin = userRepo.save(new User("Förnamn", "Efternamn", "admin", "070",
                "admin@example.com", passwordEncoder.encode(PASSWORD), 0, "ROLE_ADMIN"));
    }

    private Cookie fetchCsrfCookie() throws Exception {
        return mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false))
                .andExpect(cookie().secure("XSRF-TOKEN", true))
                .andReturn().getResponse().getCookie("XSRF-TOKEN");
    }

    private MockHttpSession logIn() throws Exception {
        Cookie csrf = fetchCsrfCookie();
        return (MockHttpSession) mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"admin\", \"password\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
    }

    @Test
    void loginCreatesSessionThatWorksForLaterCalls() throws Exception {
        MockHttpSession session = logIn();

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(admin.getId()))
                .andExpect(jsonPath("$.isAdmin").value(true));
        mockMvc.perform(get("/api/v1/users").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void loginReplacesSessionIdAndCsrfToken() throws Exception {
        Cookie csrf = fetchCsrfCookie();
        MockHttpSession before = new MockHttpSession();
        String oldId = before.getId();

        // Svaret tar först bort den gamla cookien och sätter sedan en ny; den sista gäller i webbläsaren
        Cookie[] cookies = mockMvc.perform(post("/api/v1/auth/login")
                        .session(before)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\": \"admin\", \"password\": \"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookies();
        String newToken = Arrays.stream(cookies)
                .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                .reduce((first, last) -> last).orElseThrow().getValue();

        assertThat(before.getId()).isNotEqualTo(oldId);
        assertThat(newToken).isNotBlank().isNotEqualTo(csrf.getValue());
    }

    @Test
    void meWithoutLoginGives401AndNoSession() throws Exception {
        var request = mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andReturn().getRequest();
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void writeWithoutCsrfTokenGives403() throws Exception {
        MockHttpSession session = logIn();
        mockMvc.perform(post("/api/v1/auth/logout").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void logoutEndsSession() throws Exception {
        MockHttpSession session = logIn();
        Cookie csrf = fetchCsrfCookie();

        mockMvc.perform(post("/api/v1/auth/logout").session(session)
                        .cookie(csrf)
                        .header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isNoContent());

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void basicAuthNoLongerWorks() throws Exception {
        mockMvc.perform(get("/api/v1/users").with(httpBasic("admin", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void demotedAdminLosesAccessImmediately() throws Exception {
        MockHttpSession session = logIn();
        admin.setRole("ROLE_USER");
        userRepo.save(admin);

        mockMvc.perform(get("/api/v1/users").session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void deletedUserIsLoggedOut() throws Exception {
        MockHttpSession session = logIn();
        userRepo.deleteAll();

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void changedPasswordEndsSession() throws Exception {
        MockHttpSession session = logIn();
        admin.setPassword(passwordEncoder.encode("nyttlosen123"));
        userRepo.save(admin);

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized());
    }
}

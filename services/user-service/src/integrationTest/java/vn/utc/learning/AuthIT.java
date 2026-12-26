package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {"JWT_KEY_FILE=build/test-keys/jwt.json", "ADMIN_EMAIL=admin@example.com", "ADMIN_PASSWORD=mat-khau-admin"})
class AuthIT extends IntegrationTest {
    private static final String PASSWORD = "mat-khau-cu";

    private String register() throws Exception {
        String email = UUID.randomUUID() + "@example.com";
        send(post("/api/v1/auth/register"), null, null, Map.of("email", email, "password", PASSWORD, "fullName", "Học viên", "role", "ADMIN"))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.role").value("STUDENT")).andExpect(jsonPath("$.passwordHash").doesNotExist());
        return email;
    }

    private tools.jackson.databind.JsonNode login(String email, String password, int expected) throws Exception {
        return body(send(post("/api/v1/auth/login"), null, null, Map.of("email", email, "password", password)).andExpect(status().is(expected)));
    }

    private int refresh(String token) throws Exception {
        return send(post("/api/v1/auth/refresh"), null, null, Map.of("refreshToken", token)).andReturn().getResponse().getStatus();
    }

    @Test void registersOnceAndLogsIn() throws Exception {
        String email = register();
        send(post("/api/v1/auth/register"), null, null, Map.of("email", email.toUpperCase(), "password", PASSWORD, "fullName", "Trùng"))
            .andExpect(status().isConflict());
        login(email, "sai-mat-khau", 401);
        login("khong-co@example.com", PASSWORD, 401);
        var pair = login(email, PASSWORD, 200);
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + pair.get("accessToken").asString()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
        mvc.perform(get("/.well-known/jwks.json")).andExpect(status().isOk()).andExpect(jsonPath("$.keys[0].d").doesNotExist());
    }

    @Test void refreshTokenWorksOnceEvenWhenUsedInParallel() throws Exception {
        String token = login(register(), PASSWORD, 200).get("refreshToken").asString();
        var results = concurrently(6, () -> refresh(token));
        assertEquals(1, results.stream().filter(s -> s == 200).count());
        assertEquals(5, results.stream().filter(s -> s == 401).count());
        assertEquals(0, count("refresh_tokens WHERE token_hash=?", token), "only the hash is stored");
    }

    @Test void lockingAndPasswordChangeEndSessions() throws Exception {
        String email = register();
        var pair = login(email, PASSWORD, 200);
        UUID id = UUID.fromString(pair.at("/user/id").asString());
        send(put("/api/v1/users/me/password"), "STUDENT", id, Map.of("oldPassword", "sai", "newPassword", "mat-khau-moi"))
            .andExpect(status().isBadRequest());
        send(put("/api/v1/users/me/password"), "STUDENT", id, Map.of("oldPassword", PASSWORD, "newPassword", "mat-khau-moi"))
            .andExpect(status().isNoContent());
        assertEquals(401, refresh(pair.get("refreshToken").asString()));
        String second = login(email, "mat-khau-moi", 200).get("refreshToken").asString();
        UUID admin = db.queryForObject("SELECT id FROM users WHERE email='admin@example.com'", UUID.class);
        send(patch("/api/v1/users/" + id + "/status"), "ADMIN", admin, Map.of("enabled", false)).andExpect(status().isOk());
        assertEquals(401, refresh(second));
        login(email, "mat-khau-moi", 401);
        send(patch("/api/v1/users/" + admin + "/role"), "ADMIN", admin, Map.of("role", "STUDENT")).andExpect(status().isConflict());
    }
}

package vn.utc.learning;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.Assertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {"app.security.jwks-url=http://127.0.0.1:1/jwks.json", "app.security.issuer=test", "app.security.public-paths=/open"})
@AutoConfigureMockMvc
class SecurityConfigTest {
    @SpringBootApplication static class App {
        @RestController static class Sample {
            @GetMapping("/open") String open() { return "ok"; }
            @GetMapping("/me") String me() { return CurrentUser.get().id().toString(); }
            @GetMapping("/admin") @PreAuthorize(Roles.IS_ADMIN) String admin() { return "ok"; }
        }
    }

    // Well-formed RS256 token whose key cannot be fetched.
    private static final String TOKEN = "eyJhbGciOiJSUzI1NiIsImtpZCI6ImEifQ.eyJzdWIiOiJhIn0.c2ln";
    @Autowired MockMvc mvc;

    @Test void closesEverythingThatIsNotListed() throws Exception {
        mvc.perform(get("/open")).andExpect(status().isOk());
        mvc.perform(get("/me")).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.correlationId").exists());
        mvc.perform(get("/khong-co")).andExpect(status().isUnauthorized());
        mvc.perform(get("/me").header("Authorization", "Bearer rac")).andExpect(status().isUnauthorized());
    }

    @Test void readsTheCallerAndRoleFromTheToken() throws Exception {
        String id = UUID.randomUUID().toString();
        mvc.perform(get("/me").with(jwt().jwt(j -> j.subject(id)))).andExpect(status().isOk());
        mvc.perform(get("/admin").with(jwt().jwt(j -> j.subject(id)))).andExpect(status().isForbidden());
        mvc.perform(get("/admin").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))).andExpect(status().isOk());
    }

    @Test void reportsUnavailableKeysAs503() throws Exception {
        mvc.perform(get("/me").header("Authorization", "Bearer " + TOKEN)).andExpect(status().isServiceUnavailable());
    }

    @Test void ownershipNeedsBothRoleAndId() {
        UUID id = UUID.randomUUID();
        denied(() -> new CurrentUser(id, Roles.STUDENT, "").requireOwner(id));
        denied(() -> new CurrentUser(id, Roles.INSTRUCTOR, "").requireOwner(UUID.randomUUID()));
        denied(() -> new CurrentUser(id, Roles.ADMIN, "").requireOwner(id));
        new CurrentUser(id, Roles.INSTRUCTOR, "").requireOwner(id);
        new CurrentUser(id, Roles.ADMIN, "").requireOwnerOrAdmin(UUID.randomUUID());
    }

    private static void denied(Executable action) { Assertions.assertThrows(ResponseStatusException.class, action); }
}

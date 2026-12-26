package vn.utc.learning;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** One row per "Không" cell of the permission table (design section 13) that a role alone decides. */
@WebMvcTest({QuizController.class, SubmissionController.class})
@Import(SecurityConfig.class)
class AuthorizationTest {
    private static final String ID = "00000000-0000-0000-0000-0000000000aa";
    @Autowired MockMvc mvc;
    @MockitoBean QuizService quizzes;
    @MockitoBean SubmissionService submissions;
    @MockitoBean GradingService grading;

    private static MockHttpServletRequestBuilder call(String method, String path) {
        return request(HttpMethod.valueOf(method), "/api/v1/" + path.replace("{id}", ID))
            .contentType(MediaType.APPLICATION_JSON).content("{}").header("Idempotency-Key", ID);
    }

    @ParameterizedTest(name = "{0} may not {1} {2}")
    @CsvSource({
        "STUDENT, POST, quizzes",
        "ADMIN, POST, quizzes",
        "INSTRUCTOR, POST, quizzes/{id}/submissions",
        "ADMIN, POST, quizzes/{id}/submissions",
        "INSTRUCTOR, GET, submissions/me",
        "ADMIN, GET, submissions/me",
        "STUDENT, GET, quizzes/{id}/submissions",
        "STUDENT, GET, quizzes/{id}/stats",
        "STUDENT, PUT, submissions/{id}/grade"
    })
    void wrongRoleIsForbidden(String role, String method, String path) throws Exception {
        mvc.perform(call(method, path).with(jwt().jwt(j -> j.subject(UUID.randomUUID().toString()).claim("role", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role))))
            .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
    }

    @ParameterizedTest(name = "anonymous may not {0} {1}")
    @CsvSource({
        "POST, quizzes",
        "POST, quizzes/{id}/submissions",
        "GET, submissions/me",
        "GET, quizzes/{id}/submissions",
        "GET, quizzes/{id}/stats",
        "PUT, submissions/{id}/grade",
        "GET, quizzes?courseId={id}",
        "GET, quizzes/{id}",
        "GET, submissions/{id}"
    })
    void anonymousIsUnauthorized(String method, String path) throws Exception {
        mvc.perform(call(method, path)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.detail").exists());
    }
}

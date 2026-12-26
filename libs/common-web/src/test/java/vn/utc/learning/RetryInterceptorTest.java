package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;

class RetryInterceptorTest {
    private final RestClient.Builder builder = RestClient.builder()
        .requestInterceptor(new RetryInterceptor(3, Duration.ofMillis(1)));
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestClient client = builder.build();

    @Test void retriesGetUntilSuccess() {
        server.expect(ExpectedCount.twice(), requestTo("http://course/x")).andRespond(withServiceUnavailable());
        server.expect(requestTo("http://course/x")).andRespond(withSuccess("ok", null));
        assertEquals("ok", client.get().uri("http://course/x").retrieve().body(String.class));
        server.verify();
    }

    @Test void givesUpAfterMaxAttempts() {
        server.expect(ExpectedCount.times(3), requestTo("http://course/x")).andRespond(withServerError());
        assertThrows(HttpServerErrorException.class, () -> client.get().uri("http://course/x").retrieve().body(String.class));
        server.verify();
    }

    @Test void doesNotRetryPost() {
        server.expect(ExpectedCount.once(), requestTo("http://course/x")).andExpect(method(HttpMethod.POST))
            .andRespond(withServiceUnavailable());
        assertThrows(HttpServerErrorException.class, () -> client.post().uri("http://course/x").retrieve().toBodilessEntity());
        server.verify();
    }

    @Test void doesNotRetryClientErrors() {
        server.expect(ExpectedCount.once(), requestTo("http://course/x")).andRespond(withResourceNotFound());
        assertThrows(Exception.class, () -> client.get().uri("http://course/x").retrieve().body(String.class));
        server.verify();
    }
}

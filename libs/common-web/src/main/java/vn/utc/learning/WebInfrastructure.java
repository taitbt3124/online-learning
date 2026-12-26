package vn.utc.learning;

import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Configuration
class WebInfrastructure {
    @Bean RestClient.Builder restBuilder(
        @Value("${app.http.connect-timeout:2s}") Duration connectTimeout,
        @Value("${app.http.read-timeout:3s}") Duration readTimeout,
        @Value("${app.http.max-attempts:3}") int maxAttempts) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory)
            .requestInterceptor(WebInfrastructure::propagateContext)
            .requestInterceptor(new RetryInterceptor(maxAttempts, Duration.ofMillis(200)));
    }

    /** Forwards the Correlation ID and the caller's bearer token to downstream services. */
    static ClientHttpResponse propagateContext(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
        throws IOException {
        String id = MDC.get(CorrelationFilter.MDC_KEY);
        if (id != null) request.getHeaders().set(CorrelationFilter.HEADER, id);
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            String auth = attributes.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            if (auth != null && !request.getHeaders().containsHeader(HttpHeaders.AUTHORIZATION)) {
                request.getHeaders().set(HttpHeaders.AUTHORIZATION, auth);
            }
        }
        return execution.execute(request, body);
    }
}

/**
 * Bounded retry for idempotent calls only (GET, HEAD). Retries on I/O errors and 5xx responses with
 * exponential backoff. Must be the last interceptor so each attempt sends a fresh request.
 */
class RetryInterceptor implements ClientHttpRequestInterceptor {
    private static final Logger LOG = LoggerFactory.getLogger(RetryInterceptor.class);
    private static final Set<HttpMethod> IDEMPOTENT = Set.of(HttpMethod.GET, HttpMethod.HEAD);
    private final int maxAttempts;
    private final Duration backoff;

    RetryInterceptor(int maxAttempts, Duration backoff) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.backoff = backoff;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
        throws IOException {
        if (!IDEMPOTENT.contains(request.getMethod())) return execution.execute(request, body);
        for (int attempt = 1; ; attempt++) {
            try {
                ClientHttpResponse response = execution.execute(request, body);
                if (!response.getStatusCode().is5xxServerError() || attempt >= maxAttempts) return response;
                LOG.warn("Retrying {} {} after status {} (attempt {}/{})", request.getMethod(), request.getURI(),
                    response.getStatusCode().value(), attempt, maxAttempts);
                response.close();
            } catch (IOException error) {
                if (attempt >= maxAttempts) {
                    LOG.warn("Giving up {} {} after {} attempts: {}", request.getMethod(), request.getURI(),
                        attempt, error.toString());
                    throw error;
                }
                LOG.warn("Retrying {} {} after {} (attempt {}/{})", request.getMethod(), request.getURI(),
                    error.getClass().getSimpleName(), attempt, maxAttempts);
            }
            sleep(backoff.multipliedBy(1L << (attempt - 1)));
        }
    }

    private static void sleep(Duration duration) throws IOException {
        try { Thread.sleep(duration.toMillis()); }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting to retry", e);
        }
    }
}

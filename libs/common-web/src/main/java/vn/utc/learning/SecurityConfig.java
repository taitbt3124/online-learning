package vn.utc.learning;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.client.RestTemplate;

/**
 * Security shared by every service: stateless, RS256 bearer tokens, everything closed unless listed in
 * {@code app.security.public-paths}. Roles are checked with @PreAuthorize, course ownership in the services.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {
    /** Health and metrics stay open inside the Docker network; Nginx does not route /actuator. */
    private static final String[] INTERNAL = {"/actuator/health/**", "/actuator/info", "/actuator/prometheus"};
    private final ObjectMapper json;

    SecurityConfig(ObjectMapper json) { this.json = json; }

    @Bean
    SecurityFilterChain api(HttpSecurity http, @Value("${app.security.public-paths:}") String[] publicPaths) throws Exception {
        return http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC).permitAll()
                .requestMatchers(INTERNAL).permitAll()
                .requestMatchers(publicPaths).permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, error) -> write(res, HttpStatus.UNAUTHORIZED, "Cần đăng nhập"))
                .accessDeniedHandler((req, res, error) -> write(res, HttpStatus.FORBIDDEN, "Không có quyền thực hiện")))
            .oauth2ResourceServer(o -> o
                .authenticationEntryPoint((req, res, error) ->
                    write(res, HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn"))
                .jwt(j -> j.jwtAuthenticationConverter(roleConverter()))
                .withObjectPostProcessor(new ObjectPostProcessor<BearerTokenAuthenticationFilter>() {
                    @Override public <O extends BearerTokenAuthenticationFilter> O postProcess(O filter) {
                        filter.setAuthenticationFailureHandler((req, res, error) -> {
                            // The keys could not be loaded: the token may be fine, so do not tell the client to log in again.
                            if (error instanceof AuthenticationServiceException) {
                                write(res, HttpStatus.SERVICE_UNAVAILABLE, "Dịch vụ xác thực chưa sẵn sàng");
                            } else {
                                write(res, HttpStatus.UNAUTHORIZED, "Phiên đăng nhập không hợp lệ hoặc đã hết hạn");
                            }
                        });
                        return filter;
                    }
                }))
            .build();
    }

    static JwtAuthenticationConverter roleConverter() {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            return role == null ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + role));
        });
        return converter;
    }

    /**
     * Verifies tokens with the public keys of User Service. Keys are cached without expiry and fetched again only
     * for an unknown key ID, so the other services keep working while User Service is down.
     */
    @Bean
    @ConditionalOnProperty("app.security.jwks-url")
    JwtDecoder jwtDecoder(@Value("${app.security.jwks-url}") String url, @Value("${app.security.issuer}") String issuer) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        var decoder = NimbusJwtDecoder.withJwkSetUri(url).restOperations(new RestTemplate(factory))
            .cache(new ConcurrentMapCache("jwks")).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    private void write(HttpServletResponse response, HttpStatus status, String detail) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        json.writeValue(response.getWriter(), DependencyErrors.problem(status, detail));
    }
}

package vn.utc.learning;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Puts the request's Correlation ID into the MDC and response, and logs one line per request. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Correlation-ID";
    public static final String MDC_KEY = "correlationId";
    private static final Logger LOG = LoggerFactory.getLogger(CorrelationFilter.class);

    /** Returns the given ID if it is a UUID, otherwise a new one. */
    public static String normalize(String id) {
        try { return UUID.fromString(id == null ? "" : id).toString(); }
        catch (IllegalArgumentException e) { return UUID.randomUUID().toString(); }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, IOException {
        String id = normalize(req.getHeader(HEADER));
        MDC.put(MDC_KEY, id);
        res.setHeader(HEADER, id);
        long started = System.nanoTime();
        try { chain.doFilter(req, res); } finally {
            if (!req.getRequestURI().startsWith("/actuator/")) {
                LOG.info("request method={} path={} status={} durationMs={}", req.getMethod(), req.getRequestURI(),
                    res.getStatus(), (System.nanoTime() - started) / 1_000_000);
            }
            MDC.remove(MDC_KEY);
        }
    }
}

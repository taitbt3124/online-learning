package vn.utc.learning;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class CorrelationFilter extends OncePerRequestFilter {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(CorrelationFilter.class);
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
        throws ServletException, IOException {
        String id = req.getHeader("X-Correlation-ID");
        try { id = UUID.fromString(id == null ? "" : id).toString(); }
        catch (IllegalArgumentException e) { id = UUID.randomUUID().toString(); }
        MDC.put("correlationId", id);
        res.setHeader("X-Correlation-ID", id);
        long started = System.nanoTime();
        try { chain.doFilter(req, res); } finally {
            if (!req.getRequestURI().startsWith("/actuator/")) LOG.info("request method={} path={} status={} durationMs={}", req.getMethod(),
                req.getRequestURI(), res.getStatus(), (System.nanoTime()-started)/1_000_000);
            MDC.remove("correlationId");
        }
    }
}


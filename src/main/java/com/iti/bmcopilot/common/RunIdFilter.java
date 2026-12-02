package com.iti.bmcopilot.common;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * Assigns a correlation id to every HTTP request. A client may pass its own id in
 * {@code X-Run-Id}; otherwise one is generated. The id is echoed back in the response,
 * written to every log line (MDC) and stored with audit and AI usage records.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RunIdFilter extends OncePerRequestFilter {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9-]{8,64}");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String incoming = request.getHeader(RunContext.HEADER);
        String runId = incoming != null && SAFE_ID.matcher(incoming).matches() ? incoming : RunContext.newRunId();
        MDC.put(RunContext.MDC_KEY, runId);
        response.setHeader(RunContext.HEADER, runId);
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(RunContext.MDC_KEY);
        }
    }
}

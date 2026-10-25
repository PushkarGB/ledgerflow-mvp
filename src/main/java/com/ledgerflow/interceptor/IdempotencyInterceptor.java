package com.ledgerflow.interceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Spring MVC interceptor for requests carrying an {@code Idempotency-Key} header.
 * <p>
 * Inspects incoming transfer requests:
 * <ul>
 *   <li>Logs presence of idempotency keys</li>
 *   <li>Validates key constraints (non-blank, max length 255)</li>
 *   <li>Sets request attribute {@code com.ledgerflow.idempotencyKey} for downstream access</li>
 * </ul>
 */
@Component
@Slf4j
public class IdempotencyInterceptor implements HandlerInterceptor {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final String IDEMPOTENCY_KEY_ATTR = "com.ledgerflow.idempotencyKey";
    private static final int MAX_KEY_LENGTH = 255;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String key = request.getHeader(IDEMPOTENCY_KEY_HEADER);

        if (key != null) {
            String trimmedKey = key.trim();
            if (trimmedKey.isEmpty()) {
                throw new IllegalArgumentException("Idempotency-Key header cannot be blank if provided");
            }
            if (trimmedKey.length() > MAX_KEY_LENGTH) {
                throw new IllegalArgumentException(
                        "Idempotency-Key length exceeds maximum allowed length of " + MAX_KEY_LENGTH + " characters");
            }

            log.debug("Idempotency-Key detected: {} for URI: {}", trimmedKey, request.getRequestURI());
            request.setAttribute(IDEMPOTENCY_KEY_ATTR, trimmedKey);
        }

        return true;
    }
}

package com.konselyavisa.payment;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;

/**
 * Canonical payment webhook paths. Security, rate limiting, and MOCK detection must
 * use the decoded, normalized URI so encodings such as {@code M%4FCK} cannot skip JWT.
 */
public final class PaymentWebhookPaths {

    public static final String PREFIX = "/api/v1/payments/webhooks/";

    private PaymentWebhookPaths() {}

    public static boolean isMockWebhook(HttpServletRequest request) {
        try {
            return isMockWebhook(canonicalPath(request));
        } catch (RuntimeException ex) {
            return looksLikeWebhook(request);
        }
    }

    public static boolean isProviderWebhook(HttpServletRequest request) {
        try {
            String path = canonicalPath(request);
            return path.regionMatches(true, 0, PREFIX, 0, PREFIX.length()) && path.length() > PREFIX.length();
        } catch (RuntimeException ex) {
            return looksLikeWebhook(request);
        }
    }

    public static boolean isMockWebhook(String canonicalPath) {
        if (canonicalPath == null || !canonicalPath.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return false;
        }
        String provider = canonicalPath.substring(PREFIX.length());
        return "MOCK".equalsIgnoreCase(provider);
    }

    public static String canonicalPath(HttpServletRequest request) {
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        String combined = (servletPath == null ? "" : servletPath) + (pathInfo == null ? "" : pathInfo);
        if (combined.isBlank()) {
            combined = request.getRequestURI();
        }
        return canonicalize(combined);
    }

    public static String canonicalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String path = raw;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        path = fullyDecode(path).replace('\\', '/');
        Deque<String> segments = new ArrayDeque<>();
        for (String part : path.split("/")) {
            int matrix = part.indexOf(';');
            if (matrix >= 0) {
                part = part.substring(0, matrix);
            }
            if (part.isEmpty() || ".".equals(part)) {
                continue;
            }
            if ("..".equals(part)) {
                if (!segments.isEmpty()) {
                    segments.removeLast();
                }
                continue;
            }
            segments.addLast(part);
        }
        if (segments.isEmpty()) {
            return "/";
        }
        StringBuilder canonical = new StringBuilder();
        for (String segment : segments) {
            canonical.append('/').append(segment);
        }
        return canonical.toString();
    }

    private static String fullyDecode(String path) {
        String current = path;
        for (int i = 0; i < 8; i++) {
            String decoded = URLDecoder.decode(current, StandardCharsets.UTF_8);
            if (decoded.equals(current)) {
                return decoded;
            }
            current = decoded;
        }
        return current;
    }

    private static boolean looksLikeWebhook(HttpServletRequest request) {
        String raw = request.getRequestURI();
        return raw != null && raw.toLowerCase(Locale.ROOT).contains("/payments/webhooks");
    }
}

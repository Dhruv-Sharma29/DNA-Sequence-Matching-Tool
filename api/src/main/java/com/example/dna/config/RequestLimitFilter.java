package com.example.dna.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Request limits in front of the API:
 * <ul>
 *   <li>POST bodies above {@code genomescan.limits.max-body-bytes} get 413
 *       (checked from Content-Length, before the body is read).</li>
 *   <li>POST /api/search and /api/crispr: at most {@code searches-per-minute}
 *       per client address, else 429.</li>
 * </ul>
 * The client address is the request's remote address. Behind the bundled nginx,
 * {@code server.forward-headers-strategy=native} makes that the real client.
 *
 * <p>ponytail: fixed one-minute windows in memory, one server. A shared store
 * (e.g. Redis) would be needed for several API instances.
 */
@Component
public class RequestLimitFilter extends OncePerRequestFilter {

    private final long maxBodyBytes;
    private final int searchesPerMinute;
    private final Map<String, AtomicInteger> counts = new ConcurrentHashMap<>();
    private volatile long window = currentMinute();

    public RequestLimitFilter(@Value("${genomescan.limits.max-body-bytes:12000000}") long maxBodyBytes,
                              @Value("${genomescan.limits.searches-per-minute:60}") int searchesPerMinute) {
        this.maxBodyBytes = maxBodyBytes;
        this.searchesPerMinute = searchesPerMinute;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if ("POST".equals(req.getMethod())) {
            if (req.getContentLengthLong() > maxBodyBytes) {
                reject(res, 413, "Request body too large (limit " + maxBodyBytes + " bytes)");
                return;
            }
            String path = req.getRequestURI();
            if ((path.equals("/api/search") || path.equals("/api/crispr")) && !allow(req.getRemoteAddr())) {
                res.setHeader("Retry-After", "60");
                reject(res, 429, "Too many searches: limit is " + searchesPerMinute + " per minute");
                return;
            }
        }
        chain.doFilter(req, res);
    }

    private boolean allow(String client) {
        long minute = currentMinute();
        if (minute != window) { // new window: forget the old counts
            counts.clear();
            window = minute;
        }
        return counts.computeIfAbsent(client, c -> new AtomicInteger()).incrementAndGet() <= searchesPerMinute;
    }

    private static long currentMinute() {
        return System.currentTimeMillis() / 60_000;
    }

    private static void reject(HttpServletResponse res, int status, String message) throws IOException {
        res.setStatus(status);
        res.setContentType("application/json");
        res.getWriter().write("{\"success\":false,\"error\":\"" + message + "\"}");
    }
}

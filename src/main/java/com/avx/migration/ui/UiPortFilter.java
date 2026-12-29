package com.avx.migration.ui;

import com.avx.migration.config.MigrationMode;
import com.avx.migration.config.MigrationUtilsProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.io.ClassPathResource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Map;

/**
 * Routes requests by port:
 * <ul>
 *   <li>UI port: {@code /api/migrations/**} goes to the controller, anything else is served from the
 *   bundled React build (SPA fallback to {@code index.html}). Host endpoints are not reachable.</li>
 *   <li>Main port: {@code /api/migrations/**} is only reachable in INTERACTIVE mode (v1 behaviour).</li>
 * </ul>
 * Optional basic authentication protects both the UI and the API.
 */
public class UiPortFilter extends OncePerRequestFilter {

    static final String API_PREFIX = "/api/migrations";
    private static final String BUNDLE = "META-INF/db-migrator-ui";
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("html", "text/html;charset=UTF-8"),
            Map.entry("js", "text/javascript;charset=UTF-8"),
            Map.entry("css", "text/css;charset=UTF-8"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("json", "application/json"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("map", "application/json"));

    private final MigrationUtilsProperties properties;

    public UiPortFilter(MigrationUtilsProperties properties) {
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var ui = properties.getUi();
        boolean uiPort = request.getLocalPort() == ui.getPort();
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean api = path.equals(API_PREFIX) || path.startsWith(API_PREFIX + "/");

        if ((uiPort || api) && !authorized(request)) {
            response.setHeader("WWW-Authenticate", "Basic realm=\"DB Migrator\"");
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return;
        }
        if (!uiPort) {
            if (api && properties.getMode() != MigrationMode.INTERACTIVE) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            chain.doFilter(request, response);
            return;
        }
        if (api) {
            chain.doFilter(request, response);
            return;
        }
        serveStatic(path, response);
    }

    private void serveStatic(String path, HttpServletResponse response) throws IOException {
        if (path.contains("..") || path.contains("\\")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (path.isEmpty() || path.equals("/")) {
            path = "/index.html";
        }
        var resource = new ClassPathResource(BUNDLE + path);
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (!resource.exists() && !name.contains(".")) {
            resource = new ClassPathResource(BUNDLE + "/index.html"); // SPA fallback
            name = "index.html";
        }
        if (!resource.exists()) {
            if (name.equals("index.html")) {
                response.setContentType("text/html;charset=UTF-8");
                response.getWriter().write("<h1>DB Migrator</h1><p>The UI bundle is missing from this build "
                        + "(built with -PskipUi). The API is available under <code>/api/migrations</code>.</p>");
                return;
            }
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1) : "";
        response.setContentType(TYPES.getOrDefault(ext, "application/octet-stream"));
        response.setHeader("Cache-Control", name.equals("index.html") ? "no-cache" : "public, max-age=31536000, immutable");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try (var in = resource.getInputStream()) {
            in.transferTo(response.getOutputStream());
        }
    }

    private boolean authorized(HttpServletRequest request) {
        var ui = properties.getUi();
        if (ui.getUsername() == null || ui.getUsername().isBlank()) {
            return true;
        }
        var header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Basic ")) {
            return false;
        }
        String decoded;
        try {
            decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return false;
        }
        var expected = ui.getUsername() + ":" + (ui.getPassword() == null ? "" : ui.getPassword());
        return MessageDigest.isEqual(decoded.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8));
    }
}

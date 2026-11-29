package dev.ucomprotocol.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Servlet {@link OncePerRequestFilter} enforcing UCP {@code 2026-08-25}
 * RFC 9421 HTTP Message Signatures and RFC 9530 {@code Content-Digest}
 * verification on configured request path prefixes.
 * <p>
 * Operating modes:
 * <ul>
 * <li><b>Permissive ({@code requireSignature = false})</b>: Requests without
 * {@code Signature} and {@code Signature-Input} headers pass through untouched,
 * whereas requests carrying signature headers are cryptographically verified.</li>
 * <li><b>Strict ({@code requireSignature = true})</b>: Unsigned requests on
 * matching paths are rejected immediately with HTTP {@code 401} JSON
 * {@code {"error":"signature_missing","message":"..."}}.</li>
 * </ul>
 * <p>
 * When inspecting signed request bodies for {@code Content-Digest} validation,
 * this filter wraps the incoming {@link HttpServletRequest} in a repeatable
 * cached-body wrapper so downstream Spring MVC {@code @RequestBody} controllers
 * can still deserialize the full request stream cleanly.
 */
public class UcpSignatureVerificationFilter extends OncePerRequestFilter {

    /**
     * Request attribute populated with {@link HttpMessageSignatureService.VerificationResult}
     * when a signed request is successfully verified.
     */
    public static final String VERIFIED_SIGNATURE_ATTRIBUTE = "dev.ucomprotocol.security.verifiedSignature";

    /**
     * Default path prefix protected by this filter ({@code /ucp/}).
     */
    public static final List<String> DEFAULT_PROTECTED_PATH_PREFIXES = List.of("/ucp/");

    private final HttpMessageSignatureService signatureService;
    private final List<String> protectedPathPrefixes;
    private final boolean requireSignature;
    private final JsonMapper jsonMapper;

    /**
     * Creates a permissive ({@code requireSignature = false}) verification
     * filter protecting {@code /ucp/}.
     *
     * @param signatureService signature verification service
     */
    public UcpSignatureVerificationFilter(HttpMessageSignatureService signatureService) {
        this(signatureService, DEFAULT_PROTECTED_PATH_PREFIXES, false);
    }

    /**
     * Creates a verification filter protecting {@code /ucp/} with the specified
     * signature enforcement policy.
     *
     * @param signatureService signature verification service
     * @param requireSignature {@code true} to reject unsigned requests on protected paths
     */
    public UcpSignatureVerificationFilter(
            HttpMessageSignatureService signatureService,
            boolean requireSignature) {
        this(signatureService, DEFAULT_PROTECTED_PATH_PREFIXES, requireSignature);
    }

    /**
     * Creates a verification filter with explicit protected path prefixes and
     * signature enforcement policy.
     *
     * @param signatureService      signature verification service
     * @param protectedPathPrefixes path prefixes protected by this filter (e.g., {@code List.of("/ucp/")})
     * @param requireSignature      {@code true} to reject unsigned requests on matching paths
     */
    public UcpSignatureVerificationFilter(
            HttpMessageSignatureService signatureService,
            List<String> protectedPathPrefixes,
            boolean requireSignature) {
        this.signatureService = Objects.requireNonNull(signatureService, "signatureService must not be null");
        this.protectedPathPrefixes = protectedPathPrefixes != null
                ? List.copyOf(protectedPathPrefixes)
                : DEFAULT_PROTECTED_PATH_PREFIXES;
        this.requireSignature = requireSignature;
        this.jsonMapper = JsonMapper.builder().build();
    }

    /**
     * Returns the underlying {@link HttpMessageSignatureService}.
     *
     * @return the signature verification service
     */
    public HttpMessageSignatureService getSignatureService() {
        return signatureService;
    }

    /**
     * Returns the immutable list of URL path prefixes guarded by this filter.
     *
     * @return protected path prefixes
     */
    public List<String> getProtectedPathPrefixes() {
        return protectedPathPrefixes;
    }

    /**
     * Returns whether unsigned requests on protected paths are rejected.
     *
     * @return {@code true} if signatures are strictly required
     */
    public boolean isRequireSignature() {
        return requireSignature;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (protectedPathPrefixes.isEmpty()) {
            return true;
        }
        String path = extractApplicationPath(request);
        for (String prefix : protectedPathPrefixes) {
            if (prefix == null || prefix.isEmpty()) {
                continue;
            }
            if (path.startsWith(prefix)) {
                return false;
            }
            if (prefix.endsWith("/") && prefix.length() > 1
                    && path.equals(prefix.substring(0, prefix.length() - 1))) {
                return false;
            }
        }
        return true;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        boolean hasSignature = hasText(request.getHeader("Signature"));
        boolean hasSignatureInput = hasText(request.getHeader("Signature-Input"));

        if (!hasSignature && !hasSignatureInput) {
            if (!requireSignature) {
                filterChain.doFilter(request, response);
                return;
            }
            writeErrorResponse(response, new HttpSignatureException(
                    HttpSignatureException.SIGNATURE_MISSING,
                    "Missing required HTTP Message Signature headers (Signature and Signature-Input)"));
            return;
        }

        if (hasSignature != hasSignatureInput) {
            writeErrorResponse(response, new HttpSignatureException(
                    HttpSignatureException.SIGNATURE_MISSING,
                    "Incomplete HTTP Message Signature: both Signature and Signature-Input headers are required"));
            return;
        }

        CachedBodyHttpServletRequest wrappedRequest = new CachedBodyHttpServletRequest(request);
        try {
            HttpMessageSignatureService.VerificationRequest verificationRequest =
                    toVerificationRequest(wrappedRequest, wrappedRequest.getCachedBody());
            HttpMessageSignatureService.VerificationResult result =
                    signatureService.verifyRequest(verificationRequest);
            wrappedRequest.setAttribute(VERIFIED_SIGNATURE_ATTRIBUTE, result);
        } catch (HttpSignatureException ex) {
            writeErrorResponse(response, ex);
            return;
        }

        filterChain.doFilter(wrappedRequest, response);
    }

    private void writeErrorResponse(HttpServletResponse response, HttpSignatureException ex) throws IOException {
        response.setStatus(ex.getHttpStatus());
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        Map<String, String> errorPayload = new LinkedHashMap<>();
        errorPayload.put("error", ex.getErrorCode());
        errorPayload.put("message", ex.getMessage());
        response.getWriter().write(jsonMapper.writeValueAsString(errorPayload));
        response.getWriter().flush();
    }

    private static HttpMessageSignatureService.VerificationRequest toVerificationRequest(
            HttpServletRequest request,
            byte[] body) {
        Map<String, String> headers = extractHeaders(request);
        String scheme = request.getScheme() != null ? request.getScheme().toLowerCase(Locale.ROOT) : "http";
        String authority = resolveAuthority(request, headers, scheme);
        String rawUri = request.getRequestURI();
        String path = (rawUri != null && !rawUri.isEmpty()) ? rawUri : "/";
        return new HttpMessageSignatureService.VerificationRequest(
                request.getMethod(),
                scheme,
                authority,
                path,
                request.getQueryString(),
                headers,
                body);
    }

    private static Map<String, String> extractHeaders(HttpServletRequest request) {
        Map<String, String> headers = new LinkedHashMap<>();
        Enumeration<String> names = request.getHeaderNames();
        if (names != null) {
            while (names.hasMoreElements()) {
                String name = names.nextElement();
                Enumeration<String> values = request.getHeaders(name);
                if (values != null) {
                    List<String> list = new ArrayList<>();
                    while (values.hasMoreElements()) {
                        String v = values.nextElement();
                        if (v != null) {
                            list.add(v.trim());
                        }
                    }
                    if (!list.isEmpty()) {
                        headers.put(name.toLowerCase(Locale.ROOT), String.join(", ", list));
                    }
                }
            }
        }
        if (!headers.containsKey("content-type") && hasText(request.getContentType())) {
            headers.put("content-type", request.getContentType().trim());
        }
        return Collections.unmodifiableMap(headers);
    }

    private static String resolveAuthority(
            HttpServletRequest request,
            Map<String, String> headers,
            String scheme) {
        String hostHeader = headers.get("host");
        if (hasText(hostHeader)) {
            return normalizeHostPort(hostHeader.trim(), scheme);
        }
        String serverName = request.getServerName() != null
                ? request.getServerName().toLowerCase(Locale.ROOT)
                : "localhost";
        int port = request.getServerPort();
        boolean isDefault = port <= 0
                || ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        return isDefault ? serverName : serverName + ":" + port;
    }

    private static String normalizeHostPort(String hostPort, String scheme) {
        String lower = hostPort.toLowerCase(Locale.ROOT);
        if ("http".equals(scheme) && lower.endsWith(":80")) {
            return lower.substring(0, lower.length() - 3);
        }
        if ("https".equals(scheme) && lower.endsWith(":443")) {
            return lower.substring(0, lower.length() - 4);
        }
        return lower;
    }

    private static String extractApplicationPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null || uri.isEmpty()) {
            return "/";
        }
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            String stripped = uri.substring(contextPath.length());
            return stripped.isEmpty() ? "/" : stripped;
        }
        return uri;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static final class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {

        private final byte[] cachedBody;

        CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.cachedBody = request.getInputStream().readAllBytes();
        }

        byte[] getCachedBody() {
            return cachedBody;
        }

        @Override
        public int getContentLength() {
            return cachedBody.length;
        }

        @Override
        public long getContentLengthLong() {
            return cachedBody.length;
        }

        @Override
        public ServletInputStream getInputStream() {
            final ByteArrayInputStream byteStream = new ByteArrayInputStream(cachedBody);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return byteStream.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    // Synchronous in-memory buffer is always ready
                }

                @Override
                public int read() {
                    return byteStream.read();
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    return byteStream.read(b, off, len);
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String enc = getCharacterEncoding();
            Charset charset = (enc != null && !enc.isBlank())
                    ? Charset.forName(enc)
                    : StandardCharsets.UTF_8;
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }
    }
}

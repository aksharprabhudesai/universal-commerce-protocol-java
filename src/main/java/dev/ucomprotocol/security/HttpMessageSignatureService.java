package dev.ucomprotocol.security;

import dev.ucomprotocol.ap2.Ap2MandateException;
import dev.ucomprotocol.ap2.Ap2MandateService;
import dev.ucomprotocol.ap2.JwkKey;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.EdECPublicKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cryptographic service implementing UCP {@code 2026-08-25} HTTP Message
 * Signatures (RFC 9421) and {@code Content-Digest} body integrity verification
 * (RFC 9530).
 * <p>
 * Supported signature algorithms:
 * <ul>
 * <li>{@code ES256} / {@code ecdsa-p256-sha256} — ECDSA P-256 with SHA-256 in
 * IEEE P1363 raw {@code r||s} 64-byte format (RFC 9421 §3.3.3).</li>
 * <li>{@code ES384} / {@code ecdsa-p384-sha384} — ECDSA P-384 with SHA-384 in
 * IEEE P1363 raw {@code r||s} 96-byte format (RFC 9421 §3.3.4).</li>
 * <li>{@code ES512} / {@code ecdsa-p521-sha512} — ECDSA P-521 with SHA-512 in
 * IEEE P1363 raw {@code r||s} 132-byte format.</li>
 * <li>{@code EdDSA} / {@code ed25519} — Ed25519 64-byte signature format
 * (RFC 9421 §3.3.6 / RFC 8032).</li>
 * </ul>
 */
public class HttpMessageSignatureService {

    private static final Logger logger = LoggerFactory.getLogger(HttpMessageSignatureService.class);
    private static final Base64.Encoder STD_B64_ENC = Base64.getEncoder();
    private static final Base64.Decoder STD_B64_DEC = Base64.getDecoder();
    private static final long FUTURE_CREATED_TOLERANCE_SECONDS = 60L;

    private final Map<String, TrustedKeyEntry> trustedKeys = new ConcurrentHashMap<>();
    private final @Nullable Duration maxSignatureAge;
    private final Clock clock;
    private final Duration clockSkew;

    /**
     * Creates an {@link HttpMessageSignatureService} with an initially empty
     * trusted key registry and system UTC clock.
     */
    public HttpMessageSignatureService() {
        this(List.of(), null, Clock.systemUTC(), Duration.ZERO);
    }

    /**
     * Creates an {@link HttpMessageSignatureService} pre-populated with trusted
     * public {@link JwkKey} entries.
     *
     * @param trustedKeys trusted public keys keyed by {@code kid}
     */
    public HttpMessageSignatureService(@Nullable List<JwkKey> trustedKeys) {
        this(trustedKeys, null, Clock.systemUTC(), Duration.ZERO);
    }

    /**
     * Creates an {@link HttpMessageSignatureService} with trusted keys and a
     * maximum allowed signature age in seconds for {@code created} timestamps.
     *
     * @param trustedKeys   trusted public keys keyed by {@code kid}
     * @param maxAgeSeconds maximum signature age in seconds ({@code 0} or negative disables max-age enforcement)
     */
    public HttpMessageSignatureService(@Nullable List<JwkKey> trustedKeys, long maxAgeSeconds) {
        this(trustedKeys, maxAgeSeconds > 0 ? Duration.ofSeconds(maxAgeSeconds) : null,
                Clock.systemUTC(), Duration.ZERO);
    }

    /**
     * Creates an {@link HttpMessageSignatureService} with trusted keys and a
     * maximum allowed signature age {@link Duration} for {@code created} timestamps.
     *
     * @param trustedKeys     trusted public keys keyed by {@code kid}
     * @param maxSignatureAge maximum signature age (or {@code null} to disable)
     */
    public HttpMessageSignatureService(@Nullable List<JwkKey> trustedKeys, @Nullable Duration maxSignatureAge) {
        this(trustedKeys, maxSignatureAge, Clock.systemUTC(), Duration.ZERO);
    }

    /**
     * Creates an {@link HttpMessageSignatureService} with a custom {@link Clock}
     * for deterministic timestamp testing.
     *
     * @param trustedKeys trusted public keys keyed by {@code kid}
     * @param clock       clock used for {@code created} and {@code expires} evaluation
     */
    public HttpMessageSignatureService(@Nullable List<JwkKey> trustedKeys, Clock clock) {
        this(trustedKeys, null, clock, Duration.ZERO);
    }

    /**
     * Creates an {@link HttpMessageSignatureService} with trusted keys, custom
     * {@link Clock}, and clock-skew tolerance.
     *
     * @param trustedKeys trusted public keys keyed by {@code kid}
     * @param clock       clock used for {@code created} and {@code expires} evaluation
     * @param clockSkew   allowed skew when checking {@code expires} timestamps
     */
    public HttpMessageSignatureService(
            @Nullable List<JwkKey> trustedKeys,
            Clock clock,
            Duration clockSkew) {
        this(trustedKeys, null, clock, clockSkew);
    }

    /**
     * Creates an {@link HttpMessageSignatureService} with trusted keys, optional
     * maximum signature age, custom {@link Clock}, and clock-skew tolerance.
     *
     * @param trustedKeys     trusted public keys keyed by {@code kid}
     * @param maxSignatureAge optional maximum age enforced against {@code created} timestamps
     * @param clock           clock used for {@code created} and {@code expires} evaluation
     * @param clockSkew       allowed skew when checking {@code created} and {@code expires} timestamps
     */
    public HttpMessageSignatureService(
            @Nullable List<JwkKey> trustedKeys,
            @Nullable Duration maxSignatureAge,
            Clock clock,
            Duration clockSkew) {
        this.maxSignatureAge = (maxSignatureAge != null && !maxSignatureAge.isNegative() && !maxSignatureAge.isZero())
                ? maxSignatureAge
                : null;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.clockSkew = Objects.requireNonNull(clockSkew, "clockSkew must not be null");
        if (trustedKeys != null) {
            registerTrustedKeys(trustedKeys);
        }
    }

    /**
     * Returns the configured maximum allowed signature age for {@code created}
     * timestamps, or {@code null} if max-age enforcement is disabled.
     *
     * @return maximum signature age duration, or {@code null}
     */
    public @Nullable Duration getMaxSignatureAge() {
        return maxSignatureAge;
    }

    /**
     * Registers a trusted public {@link JwkKey} in the verification registry.
     * <p>
     * Per UCP {@code 2026-08-25} open-vocabulary rules, keys using unsupported
     * {@code kty}/{@code crv}/{@code alg} values do not fail key-set loading;
     * instead they are recorded so any signature referencing their {@code kid}
     * fails cleanly with {@link HttpSignatureException#ALGORITHM_UNSUPPORTED}.
     *
     * @param jwk public JWK to register
     */
    public void registerTrustedKey(JwkKey jwk) {
        Objects.requireNonNull(jwk, "jwk must not be null");
        if (jwk.kid() == null || jwk.kid().isBlank()) {
            throw new IllegalArgumentException("jwk.kid must not be null or blank");
        }
        if ("enc".equalsIgnoreCase(jwk.use())) {
            logger.debug("Ignoring non-signing encryption JWK (kid={})", jwk.kid());
            return;
        }
        try {
            String resolvedAlg = resolveJwkAlgorithm(jwk);
            PublicKey publicKey = Ap2MandateService.parsePublicKeyFromJwk(jwk);
            trustedKeys.put(jwk.kid(), new TrustedKeyEntry(jwk, publicKey, resolvedAlg, true));
        } catch (HttpSignatureException | Ap2MandateException | IllegalArgumentException ex) {
            logger.warn("Recording unsupported JWK algorithm/key in registry (kid={}, kty={}, crv={}, alg={}): {}",
                    jwk.kid(), jwk.kty(), jwk.crv(), jwk.alg(), ex.getMessage());
            trustedKeys.put(jwk.kid(), new TrustedKeyEntry(jwk, null, jwk.alg(), false));
        }
    }

    /**
     * Registers multiple trusted public {@link JwkKey} entries.
     *
     * @param jwks collection of public JWKs
     */
    public void registerTrustedKeys(Collection<JwkKey> jwks) {
        Objects.requireNonNull(jwks, "jwks must not be null");
        for (JwkKey jwk : jwks) {
            if (jwk != null && jwk.kid() != null && !jwk.kid().isBlank()) {
                registerTrustedKey(jwk);
            }
        }
    }

    /**
     * Looks up a registered {@link JwkKey} by its key identifier ({@code kid}).
     *
     * @param kid key identifier
     * @return matching {@link JwkKey}, if registered
     */
    public Optional<JwkKey> getTrustedKey(String kid) {
        if (kid == null) {
            return Optional.empty();
        }
        TrustedKeyEntry entry = trustedKeys.get(kid);
        return entry != null ? Optional.of(entry.jwk()) : Optional.empty();
    }

    /**
     * Returns an unmodifiable snapshot of all registered trusted {@link JwkKey}s.
     *
     * @return map of {@code kid} to {@link JwkKey}
     */
    public Map<String, JwkKey> getTrustedKeys() {
        Map<String, JwkKey> result = new LinkedHashMap<>();
        for (Map.Entry<String, TrustedKeyEntry> entry : trustedKeys.entrySet()) {
            result.put(entry.getKey(), entry.getValue().jwk());
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Computes an RFC 9530 {@code Content-Digest} header value using SHA-256
     * ({@code sha-256=:<base64>:}) over the raw message body bytes.
     *
     * @param body raw HTTP message body bytes ({@code null} is treated as empty)
     * @return formatted {@code sha-256=:<base64>:} digest header value
     */
    public String computeContentDigest(byte @Nullable [] body) {
        byte[] bytes = body != null ? body : new byte[0];
        byte[] digest = sha256(bytes);
        return "sha-256=:" + STD_B64_ENC.encodeToString(digest) + ":";
    }

    /**
     * Verifies an RFC 9530 {@code Content-Digest} header value against the raw
     * message body bytes using constant-time digest comparison.
     *
     * @param contentDigestHeader {@code Content-Digest} header value
     * @param body                raw HTTP message body bytes
     * @throws HttpSignatureException with {@code digest_mismatch} if missing, malformed, or mismatched
     */
    public void verifyContentDigest(@Nullable String contentDigestHeader, byte @Nullable [] body) {
        if (contentDigestHeader == null || contentDigestHeader.isBlank()) {
            throw new HttpSignatureException(HttpSignatureException.DIGEST_MISMATCH,
                    "Missing required Content-Digest header");
        }
        Map<String, String> members = parseDictionaryRawMembers(contentDigestHeader);
        String sha256Item = members.get("sha-256");
        if (sha256Item == null) {
            throw new HttpSignatureException(HttpSignatureException.DIGEST_MISMATCH,
                    "Content-Digest header does not contain a sha-256 entry");
        }
        byte[] expectedDigest = parseByteSequence(sha256Item, HttpSignatureException.DIGEST_MISMATCH,
                "Malformed sha-256 byte sequence in Content-Digest header");
        byte[] actualDigest = sha256(body != null ? body : new byte[0]);
        if (!MessageDigest.isEqual(expectedDigest, actualDigest)) {
            throw new HttpSignatureException(HttpSignatureException.DIGEST_MISMATCH,
                    "Body SHA-256 digest does not match Content-Digest header");
        }
    }

    /**
     * Signs an outgoing HTTP request using RFC 9421 default UCP options and
     * returns the generated {@code Signature-Input}, {@code Signature}, and
     * (when a body is present) {@code Content-Digest} headers.
     *
     * @param method     HTTP method (e.g., {@code POST}, {@code GET})
     * @param targetUri  full target request URI
     * @param headers    existing request headers (may be {@code null} or empty)
     * @param body       raw request body bytes (may be {@code null} or empty)
     * @param keyId      signing key {@code kid}
     * @param algorithm  signing algorithm ({@code ES256}, {@code ES384}, {@code ES512}, or {@code EdDSA})
     * @param privateKey JCA private key matching {@code algorithm}
     * @return generated {@link SignedHeaders}
     */
    public SignedHeaders signRequest(
            String method,
            URI targetUri,
            @Nullable Map<String, String> headers,
            byte @Nullable [] body,
            String keyId,
            String algorithm,
            PrivateKey privateKey) {
        return signRequest(method, targetUri, headers, body, keyId, algorithm, privateKey, SigningOptions.defaults());
    }

    /**
     * Signs an outgoing HTTP request using RFC 9421 with customizable
     * {@link SigningOptions}.
     *
     * @param method     HTTP method (e.g., {@code POST}, {@code GET})
     * @param targetUri  full target request URI
     * @param headers    existing request headers (may be {@code null} or empty)
     * @param body       raw request body bytes (may be {@code null} or empty)
     * @param keyId      signing key {@code kid}
     * @param algorithm  signing algorithm ({@code ES256}, {@code ES384}, {@code ES512}, or {@code EdDSA})
     * @param privateKey JCA private key matching {@code algorithm}
     * @param options    RFC 9421 component and parameter options
     * @return generated {@link SignedHeaders}
     */
    public SignedHeaders signRequest(
            String method,
            URI targetUri,
            @Nullable Map<String, String> headers,
            byte @Nullable [] body,
            String keyId,
            String algorithm,
            PrivateKey privateKey,
            SigningOptions options) {
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(targetUri, "targetUri must not be null");
        Objects.requireNonNull(keyId, "keyId must not be null");
        Objects.requireNonNull(privateKey, "privateKey must not be null");
        Objects.requireNonNull(options, "options must not be null");

        String canonicalAlg = normalizeSupportedAlgorithm(algorithm);
        Map<String, String> effectiveHeaders = normalizeHeaderMap(headers);
        boolean hasBody = body != null && body.length > 0;

        List<String> components = resolveSigningComponents(targetUri, effectiveHeaders, hasBody, options);
        String computedDigest = null;
        if (hasBody || containsBaseComponent(components, "content-digest")) {
            computedDigest = effectiveHeaders.get("content-digest");
            if (computedDigest == null || computedDigest.isBlank()) {
                computedDigest = computeContentDigest(body);
                effectiveHeaders.put("content-digest", computedDigest);
            }
        }

        String label = (options.label() != null && !options.label().isBlank()) ? options.label().trim() : "sig1";
        String signatureParamsValue = formatSignatureParams(components, keyId, options);

        VerificationRequest requestData = VerificationRequest.of(method, targetUri, effectiveHeaders, body);
        String signatureBase = buildSignatureBase(components, signatureParamsValue, requestData);
        byte[] sigBytes = signRawBytes(signatureBase.getBytes(StandardCharsets.UTF_8), privateKey, canonicalAlg);

        String signatureInputHeader = label + "=" + signatureParamsValue;
        String signatureHeader = label + "=:" + STD_B64_ENC.encodeToString(sigBytes) + ":";
        return new SignedHeaders(signatureInputHeader, signatureHeader, computedDigest);
    }

    /**
     * Verifies an incoming HTTP request's RFC 9421 {@code Signature-Input},
     * {@code Signature}, and RFC 9530 {@code Content-Digest} headers against the
     * registered trusted {@link JwkKey} set.
     *
     * @param method    HTTP method
     * @param targetUri full target request URI
     * @param headers   request headers
     * @param body      raw request body bytes (may be {@code null} or empty)
     * @return verified {@link VerificationResult} metadata
     * @throws HttpSignatureException if missing, tampered, expired, untrusted, or invalid
     */
    public VerificationResult verifyRequest(
            String method,
            URI targetUri,
            Map<String, String> headers,
            byte @Nullable [] body) {
        return verifyRequest(VerificationRequest.of(method, targetUri, headers, body));
    }

    /**
     * Verifies an incoming {@link VerificationRequest} against the registered
     * trusted {@link JwkKey} set.
     *
     * @param request decomposed HTTP request components, headers, and raw body bytes
     * @return verified {@link VerificationResult} metadata
     * @throws HttpSignatureException if missing, tampered, expired, untrusted, or invalid
     */
    public VerificationResult verifyRequest(VerificationRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        Map<String, String> headers = normalizeHeaderMap(request.headers());

        String sigInputHeader = headers.get("signature-input");
        String sigHeader = headers.get("signature");
        if (sigInputHeader == null || sigInputHeader.isBlank() || sigHeader == null || sigHeader.isBlank()) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_MISSING,
                    "Missing required Signature-Input or Signature header");
        }

        boolean hasBody = request.body() != null && request.body().length > 0;
        String contentDigestHeader = headers.get("content-digest");
        if (hasBody || (contentDigestHeader != null && !contentDigestHeader.isBlank())) {
            verifyContentDigest(contentDigestHeader, request.body());
        }

        List<ParsedSignatureInput> candidates = parseSignatureInputs(sigInputHeader);
        if (candidates.isEmpty()) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signature-Input header contains no valid signature entries");
        }
        Map<String, String> signatureMembers = parseDictionaryRawMembers(sigHeader);

        HttpSignatureException lastFailure = null;
        for (ParsedSignatureInput candidate : candidates) {
            try {
                return verifySingleCandidate(candidate, signatureMembers, request, headers, hasBody);
            } catch (HttpSignatureException ex) {
                lastFailure = ex;
            }
        }
        throw lastFailure != null
                ? lastFailure
                : new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "No valid HTTP Message Signature found");
    }

    /**
     * Constructs the canonical RFC 9421 §2.5 signature base string for the
     * specified component identifiers and serialized {@code @signature-params}
     * value.
     *
     * @param components           ordered list of RFC 9421 component identifiers
     * @param signatureParamsValue serialized inner list and signature parameters
     * @param request              HTTP request context
     * @return canonical multi-line RFC 9421 signature base (LF-delimited, no trailing LF)
     */
    public String buildSignatureBase(
            List<String> components,
            String signatureParamsValue,
            VerificationRequest request) {
        Objects.requireNonNull(components, "components must not be null");
        Objects.requireNonNull(signatureParamsValue, "signatureParamsValue must not be null");
        Objects.requireNonNull(request, "request must not be null");

        Map<String, String> headers = normalizeHeaderMap(request.headers());
        StringBuilder sb = new StringBuilder();
        for (String rawComponent : components) {
            ParsedComponent comp = parseComponentIdentifier(rawComponent);
            String value = resolveComponentValue(comp, request, headers);
            sb.append(comp.canonicalIdentifier()).append(": ").append(value).append('\n');
        }
        sb.append("\"@signature-params\": ").append(signatureParamsValue);
        return sb.toString();
    }

    private VerificationResult verifySingleCandidate(
            ParsedSignatureInput candidate,
            Map<String, String> signatureMembers,
            VerificationRequest request,
            Map<String, String> normalizedHeaders,
            boolean hasBody) {
        String rawSigItem = signatureMembers.get(candidate.label());
        if (rawSigItem == null) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_MISSING,
                    "Signature header is missing entry for label '" + candidate.label() + "'");
        }
        byte[] sigBytes = parseByteSequence(rawSigItem, HttpSignatureException.SIGNATURE_INVALID,
                "Malformed base64 signature byte sequence for label '" + candidate.label() + "'");

        String keyId = candidate.keyId();
        if (keyId == null || keyId.isBlank()) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signature-Input entry '" + candidate.label() + "' omits required keyid parameter");
        }

        long nowEpoch = Instant.now(clock).getEpochSecond();
        long skewSeconds = Math.max(0L, clockSkew.toSeconds());
        if (candidate.expires() != null && nowEpoch > candidate.expires() + skewSeconds) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_EXPIRED,
                    "HTTP Message Signature '" + candidate.label() + "' has expired (expires=" + candidate.expires() + ")");
        }
        if (candidate.created() != null) {
            if (candidate.created() > nowEpoch + Math.max(skewSeconds, FUTURE_CREATED_TOLERANCE_SECONDS)) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "HTTP Message Signature '" + candidate.label() + "' created timestamp is in the future");
            }
            if (maxSignatureAge != null && (nowEpoch - candidate.created()) > maxSignatureAge.toSeconds() + skewSeconds) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_EXPIRED,
                        "HTTP Message Signature '" + candidate.label() + "' exceeds max age of "
                                + maxSignatureAge.toSeconds() + "s");
            }
        }

        String declaredAlg = null;
        if (candidate.alg() != null && !candidate.alg().isBlank()) {
            declaredAlg = normalizeSupportedAlgorithm(candidate.alg());
        }

        TrustedKeyEntry keyEntry = trustedKeys.get(keyId);
        if (keyEntry == null) {
            throw new HttpSignatureException(HttpSignatureException.KEY_NOT_FOUND,
                    "No trusted public key found for keyid='" + keyId + "'");
        }
        if (!keyEntry.supported() || keyEntry.publicKey() == null || keyEntry.algorithm() == null) {
            throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                    "Key algorithm is not supported for keyid='" + keyId + "'");
        }
        if (declaredAlg != null && !declaredAlg.equals(keyEntry.algorithm())) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signature alg parameter '" + candidate.alg() + "' does not match key algorithm '"
                            + keyEntry.algorithm() + "'");
        }

        enforceRequiredCoverage(candidate.components(), normalizedHeaders, hasBody);
        if (containsBaseComponent(candidate.components(), "content-digest") && !hasBody) {
            verifyContentDigest(normalizedHeaders.get("content-digest"), request.body());
        }

        VerificationRequest normalizedRequest = new VerificationRequest(
                request.method(),
                request.scheme(),
                request.authority(),
                request.path(),
                request.query(),
                normalizedHeaders,
                request.body());
        String signatureBase = buildSignatureBase(
                candidate.components(), candidate.serializedSignatureParams(), normalizedRequest);

        boolean valid = verifyRawBytes(
                signatureBase.getBytes(StandardCharsets.UTF_8),
                sigBytes,
                keyEntry.publicKey(),
                keyEntry.algorithm());
        if (!valid) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Cryptographic verification failed for signature '" + candidate.label() + "' (keyid=" + keyId + ")");
        }

        return new VerificationResult(
                candidate.label(),
                keyId,
                keyEntry.algorithm(),
                keyEntry.jwk(),
                candidate.created(),
                candidate.expires(),
                candidate.nonce(),
                candidate.tag(),
                List.copyOf(candidate.components()));
    }

    private void enforceRequiredCoverage(
            List<String> components,
            Map<String, String> headers,
            boolean hasBody) {
        if (!containsBaseComponent(components, "@method")) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signature-Input must cover @method");
        }
        boolean coversTarget = containsBaseComponent(components, "@path")
                || containsBaseComponent(components, "@target-uri")
                || containsBaseComponent(components, "@request-target");
        if (!coversTarget) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signature-Input must cover @path, @target-uri, or @request-target");
        }
        if (hasBody && !containsBaseComponent(components, "content-digest")) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signature-Input must cover content-digest when request has a body");
        }
        if (headers.containsKey("ucp-agent") && !containsBaseComponent(components, "ucp-agent")
                && containsBaseComponent(components, "@authority")
                && containsBaseComponent(components, "idempotency-key")) {
            // UCP-Agent coverage is enforced when UCP headers are signed; remain compatible with custom minimal sets
            logger.debug("UCP-Agent header present without ucp-agent in covered components");
        }
    }

    private static List<String> resolveSigningComponents(
            URI targetUri,
            Map<String, String> normalizedHeaders,
            boolean hasBody,
            SigningOptions options) {
        if (options.components() != null && !options.components().isEmpty()) {
            return List.copyOf(options.components());
        }
        List<String> components = new ArrayList<>();
        components.add("@method");
        components.add("@authority");
        components.add("@path");
        if (targetUri.getRawQuery() != null && !targetUri.getRawQuery().isEmpty()) {
            components.add("@query");
        }
        String label = (options.label() != null && !options.label().isBlank()) ? options.label().trim() : "sig1";
        if (normalizedHeaders.containsKey("signature-agent")) {
            components.add("\"signature-agent\";key=\"" + escapeSfString(label) + "\"");
        }
        if (normalizedHeaders.containsKey("ucp-agent")) {
            components.add("ucp-agent");
        }
        if (normalizedHeaders.containsKey("idempotency-key")) {
            components.add("idempotency-key");
        }
        if (hasBody) {
            components.add("content-digest");
            if (normalizedHeaders.containsKey("content-type")) {
                components.add("content-type");
            }
        }
        return components;
    }

    private String formatSignatureParams(List<String> components, String keyId, SigningOptions options) {
        StringBuilder sb = new StringBuilder();
        sb.append('(');
        for (int i = 0; i < components.size(); i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(parseComponentIdentifier(components.get(i)).canonicalIdentifier());
        }
        sb.append(')');

        if (options.includeCreated()) {
            long createdSec = (options.created() != null ? options.created() : Instant.now(clock)).getEpochSecond();
            sb.append(";created=").append(createdSec);
        } else if (options.created() != null) {
            sb.append(";created=").append(options.created().getEpochSecond());
        }
        if (options.expires() != null) {
            sb.append(";expires=").append(options.expires().getEpochSecond());
        }
        sb.append(";keyid=\"").append(escapeSfString(keyId)).append('"');
        if (options.algParam() != null && !options.algParam().isBlank()) {
            sb.append(";alg=\"").append(escapeSfString(options.algParam().trim())).append('"');
        }
        if (options.nonce() != null && !options.nonce().isBlank()) {
            sb.append(";nonce=\"").append(escapeSfString(options.nonce())).append('"');
        }
        if (options.tag() != null && !options.tag().isBlank()) {
            sb.append(";tag=\"").append(escapeSfString(options.tag())).append('"');
        }
        return sb.toString();
    }

    private static String resolveComponentValue(
            ParsedComponent comp,
            VerificationRequest request,
            Map<String, String> headers) {
        String name = comp.name();
        if (name.startsWith("@")) {
            return switch (name) {
                case "@method" -> request.method().toUpperCase(Locale.ROOT);
                case "@authority" -> request.authority().toLowerCase(Locale.ROOT);
                case "@scheme" -> request.scheme().toLowerCase(Locale.ROOT);
                case "@path" -> (request.path() == null || request.path().isEmpty()) ? "/" : request.path();
                case "@query" -> formatQueryComponent(request.query());
                case "@request-target" -> {
                    String path = (request.path() == null || request.path().isEmpty()) ? "/" : request.path();
                    yield (request.query() != null && !request.query().isEmpty())
                            ? path + "?" + stripLeadingQuestionMark(request.query())
                            : path;
                }
                case "@target-uri" -> {
                    String scheme = request.scheme().toLowerCase(Locale.ROOT);
                    String authority = request.authority().toLowerCase(Locale.ROOT);
                    String path = (request.path() == null || request.path().isEmpty()) ? "/" : request.path();
                    yield (request.query() != null && !request.query().isEmpty())
                            ? scheme + "://" + authority + path + "?" + stripLeadingQuestionMark(request.query())
                            : scheme + "://" + authority + path;
                }
                default -> throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Unsupported RFC 9421 derived component: " + name);
            };
        }

        String headerValue = headers.get(name);
        if (headerValue == null) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Signed HTTP header '" + name + "' is missing from request");
        }
        if (comp.dictionaryKey() != null) {
            Map<String, String> dict = parseDictionaryRawMembers(headerValue);
            String memberVal = dict.get(comp.dictionaryKey());
            if (memberVal == null) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Dictionary header '" + name + "' is missing member key '" + comp.dictionaryKey() + "'");
            }
            return memberVal;
        }
        return headerValue;
    }

    private static String formatQueryComponent(@Nullable String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return "?";
        }
        return rawQuery.startsWith("?") ? rawQuery : "?" + rawQuery;
    }

    private static String stripLeadingQuestionMark(String query) {
        return query.startsWith("?") ? query.substring(1) : query;
    }

    private static boolean containsBaseComponent(List<String> components, String targetName) {
        for (String c : components) {
            if (parseComponentIdentifier(c).name().equals(targetName)) {
                return true;
            }
        }
        return false;
    }

    private static ParsedComponent parseComponentIdentifier(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Empty component identifier in Signature-Input");
        }
        String trimmed = raw.trim();
        if (!trimmed.startsWith("\"")) {
            String lower = trimmed.toLowerCase(Locale.ROOT);
            return new ParsedComponent(lower, null, "\"" + escapeSfString(lower) + "\"");
        }

        int pos = 1;
        StringBuilder nameBuf = new StringBuilder();
        boolean closed = false;
        while (pos < trimmed.length()) {
            char ch = trimmed.charAt(pos++);
            if (ch == '\\' && pos < trimmed.length()) {
                nameBuf.append(trimmed.charAt(pos++));
            } else if (ch == '"') {
                closed = true;
                break;
            } else {
                nameBuf.append(ch);
            }
        }
        if (!closed) {
            throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                    "Unterminated component identifier string: " + raw);
        }
        String name = nameBuf.toString().toLowerCase(Locale.ROOT);
        String rest = trimmed.substring(pos).trim();
        String dictKey = null;
        if (!rest.isEmpty()) {
            Map<String, Object> params = parseStructuredParams(rest);
            Object keyParam = params.get("key");
            if (keyParam instanceof String s) {
                dictKey = s;
            }
        }
        String canonical = "\"" + escapeSfString(name) + "\"" + rest;
        return new ParsedComponent(name, dictKey, canonical);
    }

    private static List<ParsedSignatureInput> parseSignatureInputs(String header) {
        List<String> entries = splitTopLevelComma(header);
        List<ParsedSignatureInput> results = new ArrayList<>(entries.size());
        for (String entry : entries) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eqIdx = trimmed.indexOf('=');
            if (eqIdx <= 0) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Malformed Signature-Input member: " + trimmed);
            }
            String label = trimmed.substring(0, eqIdx).trim();
            String rhs = trimmed.substring(eqIdx + 1).trim();
            if (!rhs.startsWith("(")) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Signature-Input member '" + label + "' must start with an inner list '('");
            }
            int closeParen = findClosingParen(rhs);
            if (closeParen < 0) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Unterminated inner list in Signature-Input for '" + label + "'");
            }
            String innerContent = rhs.substring(1, closeParen).trim();
            String paramsPart = rhs.substring(closeParen + 1).trim();

            List<String> components = parseInnerListItems(innerContent);
            Map<String, Object> params = parseStructuredParams(paramsPart);

            Long created = params.get("created") instanceof Long l ? l : null;
            Long expires = params.get("expires") instanceof Long l ? l : null;
            String keyId = params.get("keyid") instanceof String s ? s : null;
            String alg = params.get("alg") instanceof String s ? s : null;
            String nonce = params.get("nonce") instanceof String s ? s : null;
            String tag = params.get("tag") instanceof String s ? s : null;

            StringBuilder canonicalInner = new StringBuilder("(");
            for (int i = 0; i < components.size(); i++) {
                if (i > 0) {
                    canonicalInner.append(' ');
                }
                canonicalInner.append(components.get(i));
            }
            canonicalInner.append(')').append(paramsPart);

            results.add(new ParsedSignatureInput(
                    label, components, created, expires, keyId, alg, nonce, tag, canonicalInner.toString()));
        }
        return results;
    }

    private static List<String> parseInnerListItems(String innerContent) {
        if (innerContent.isEmpty()) {
            return List.of();
        }
        List<String> items = new ArrayList<>();
        int i = 0;
        int n = innerContent.length();
        while (i < n) {
            while (i < n && Character.isWhitespace(innerContent.charAt(i))) {
                i++;
            }
            if (i >= n) {
                break;
            }
            int start = i;
            boolean inQuotes = false;
            while (i < n) {
                char c = innerContent.charAt(i);
                if (inQuotes) {
                    if (c == '\\' && i + 1 < n) {
                        i += 2;
                        continue;
                    }
                    if (c == '"') {
                        inQuotes = false;
                    }
                    i++;
                } else {
                    if (c == '"') {
                        inQuotes = true;
                        i++;
                    } else if (Character.isWhitespace(c)) {
                        break;
                    } else {
                        i++;
                    }
                }
            }
            if (inQuotes) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Unterminated quoted string inside Signature-Input inner list");
            }
            String token = innerContent.substring(start, i);
            items.add(parseComponentIdentifier(token).canonicalIdentifier());
        }
        return items;
    }

    private static Map<String, Object> parseStructuredParams(String paramsPart) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (paramsPart == null || paramsPart.isBlank()) {
            return params;
        }
        int i = 0;
        int n = paramsPart.length();
        while (i < n) {
            while (i < n && Character.isWhitespace(paramsPart.charAt(i))) {
                i++;
            }
            if (i >= n) {
                break;
            }
            if (paramsPart.charAt(i) != ';') {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Expected ';' before parameter in Signature-Input: " + paramsPart);
            }
            i++;
            while (i < n && Character.isWhitespace(paramsPart.charAt(i))) {
                i++;
            }
            int keyStart = i;
            while (i < n && paramsPart.charAt(i) != '=' && paramsPart.charAt(i) != ';'
                    && !Character.isWhitespace(paramsPart.charAt(i))) {
                i++;
            }
            String key = paramsPart.substring(keyStart, i).toLowerCase(Locale.ROOT);
            if (key.isEmpty()) {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Empty parameter name in Signature-Input");
            }
            if (i >= n || paramsPart.charAt(i) == ';') {
                params.put(key, Boolean.TRUE);
                continue;
            }
            if (paramsPart.charAt(i) != '=') {
                throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                        "Malformed parameter '" + key + "' in Signature-Input");
            }
            i++; // skip '='
            if (i < n && paramsPart.charAt(i) == '"') {
                i++; // skip opening quote
                StringBuilder val = new StringBuilder();
                boolean closed = false;
                while (i < n) {
                    char c = paramsPart.charAt(i++);
                    if (c == '\\' && i < n) {
                        val.append(paramsPart.charAt(i++));
                    } else if (c == '"') {
                        closed = true;
                        break;
                    } else {
                        val.append(c);
                    }
                }
                if (!closed) {
                    throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                            "Unterminated string parameter '" + key + "' in Signature-Input");
                }
                params.put(key, val.toString());
            } else {
                int valStart = i;
                while (i < n && paramsPart.charAt(i) != ';' && !Character.isWhitespace(paramsPart.charAt(i))) {
                    i++;
                }
                String rawVal = paramsPart.substring(valStart, i);
                if (rawVal.matches("-?\\d+")) {
                    try {
                        params.put(key, Long.parseLong(rawVal));
                    } catch (NumberFormatException e) {
                        throw new HttpSignatureException(HttpSignatureException.SIGNATURE_INVALID,
                                "Invalid integer parameter '" + key + "' in Signature-Input", e);
                    }
                } else {
                    params.put(key, rawVal);
                }
            }
        }
        return params;
    }

    private static Map<String, String> parseDictionaryRawMembers(String header) {
        Map<String, String> members = new LinkedHashMap<>();
        for (String part : splitTopLevelComma(header)) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = trimmed.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String val = trimmed.substring(eq + 1).trim();
            members.put(key, val);
        }
        return members;
    }

    private static List<String> splitTopLevelComma(String input) {
        List<String> parts = new ArrayList<>();
        boolean inQuotes = false;
        boolean inByteSeq = false;
        int parenDepth = 0;
        int start = 0;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < input.length()) {
                    i++;
                } else if (c == '"') {
                    inQuotes = false;
                }
            } else if (inByteSeq) {
                if (c == ':') {
                    inByteSeq = false;
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ':') {
                    inByteSeq = true;
                } else if (c == '(') {
                    parenDepth++;
                } else if (c == ')' && parenDepth > 0) {
                    parenDepth--;
                } else if (c == ',' && parenDepth == 0) {
                    parts.add(input.substring(start, i));
                    start = i + 1;
                }
            }
        }
        parts.add(input.substring(start));
        return parts;
    }

    private static int findClosingParen(String rhs) {
        boolean inQuotes = false;
        for (int i = 1; i < rhs.length(); i++) {
            char c = rhs.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < rhs.length()) {
                    i++;
                } else if (c == '"') {
                    inQuotes = false;
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ')') {
                    return i;
                }
            }
        }
        return -1;
    }

    private static byte[] parseByteSequence(String rawItem, String errorCode, String message) {
        String valuePart = rawItem.trim();
        int semi = findUnquotedSemicolon(valuePart);
        if (semi >= 0) {
            valuePart = valuePart.substring(0, semi).trim();
        }
        if (valuePart.length() < 2 || !valuePart.startsWith(":") || !valuePart.endsWith(":")) {
            throw new HttpSignatureException(errorCode, message);
        }
        String b64 = valuePart.substring(1, valuePart.length() - 1);
        try {
            return STD_B64_DEC.decode(b64);
        } catch (IllegalArgumentException e) {
            throw new HttpSignatureException(errorCode, message, e);
        }
    }

    private static int findUnquotedSemicolon(String s) {
        boolean inByteSeq = false;
        boolean inQuotes = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inQuotes) {
                if (c == '\\' && i + 1 < s.length()) {
                    i++;
                } else if (c == '"') {
                    inQuotes = false;
                }
            } else if (inByteSeq) {
                if (c == ':') {
                    inByteSeq = false;
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ':') {
                    inByteSeq = true;
                } else if (c == ';') {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String escapeSfString(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static Map<String, String> normalizeHeaderMap(@Nullable Map<String, String> headers) {
        Map<String, String> normalized = new LinkedHashMap<>();
        if (headers == null) {
            return normalized;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                String lowerKey = entry.getKey().trim().toLowerCase(Locale.ROOT);
                String trimmedVal = entry.getValue().trim();
                normalized.merge(lowerKey, trimmedVal, (existing, next) -> existing + ", " + next);
            }
        }
        return normalized;
    }

    private static String resolveJwkAlgorithm(JwkKey jwk) {
        if (jwk.alg() != null && !jwk.alg().isBlank()) {
            String fromAlg = normalizeSupportedAlgorithm(jwk.alg());
            if ("EC".equalsIgnoreCase(jwk.kty()) && jwk.crv() != null) {
                String fromCrv = curveToAlgorithm(jwk.crv());
                if (!fromAlg.equals(fromCrv)) {
                    throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                            "JWK alg '" + jwk.alg() + "' conflicts with EC curve '" + jwk.crv() + "'");
                }
            }
            return fromAlg;
        }
        if ("EC".equalsIgnoreCase(jwk.kty())) {
            return curveToAlgorithm(jwk.crv() != null ? jwk.crv() : "P-256");
        }
        if ("OKP".equalsIgnoreCase(jwk.kty())) {
            if ("Ed25519".equals(jwk.crv())) {
                return "EdDSA";
            }
            throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                    "Unsupported OKP curve: " + jwk.crv());
        }
        throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                "Unsupported JWK kty: " + jwk.kty());
    }

    private static String curveToAlgorithm(String crv) {
        return switch (crv) {
            case "P-256", "secp256r1" -> "ES256";
            case "P-384", "secp384r1" -> "ES384";
            case "P-521", "secp521r1" -> "ES512";
            default -> throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                    "Unsupported EC curve: " + crv);
        };
    }

    private static String normalizeSupportedAlgorithm(String alg) {
        if (alg == null || alg.isBlank()) {
            throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                    "Signature algorithm must not be blank");
        }
        return switch (alg.trim().toLowerCase(Locale.ROOT)) {
            case "es256", "ecdsa-p256-sha256" -> "ES256";
            case "es384", "ecdsa-p384-sha384" -> "ES384";
            case "es512", "ecdsa-p521-sha512" -> "ES512";
            case "eddsa", "ed25519" -> "EdDSA";
            default -> throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                    "Unsupported HTTP Message Signature algorithm: " + alg);
        };
    }

    private static String jcaSignatureAlgorithm(String canonicalAlg) {
        return switch (canonicalAlg) {
            case "ES256" -> "SHA256withECDSAinP1363Format";
            case "ES384" -> "SHA384withECDSAinP1363Format";
            case "ES512" -> "SHA512withECDSAinP1363Format";
            case "EdDSA" -> "Ed25519";
            default -> throw new HttpSignatureException(HttpSignatureException.ALGORITHM_UNSUPPORTED,
                    "Unsupported signature algorithm: " + canonicalAlg);
        };
    }

    private static int expectedSignatureByteLength(String canonicalAlg) {
        return switch (canonicalAlg) {
            case "ES256", "EdDSA" -> 64;
            case "ES384" -> 96;
            case "ES512" -> 132;
            default -> -1;
        };
    }

    private static byte[] signRawBytes(byte[] data, PrivateKey privateKey, String canonicalAlg) {
        try {
            Signature sig = Signature.getInstance(jcaSignatureAlgorithm(canonicalAlg));
            sig.initSign(privateKey);
            sig.update(data);
            return sig.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign HTTP message with " + canonicalAlg, e);
        }
    }

    private static boolean verifyRawBytes(
            byte[] data,
            byte[] signatureBytes,
            PublicKey publicKey,
            String canonicalAlg) {
        int expectedLen = expectedSignatureByteLength(canonicalAlg);
        if (expectedLen > 0 && signatureBytes.length != expectedLen) {
            return false;
        }
        if ("EdDSA".equals(canonicalAlg) && !(publicKey instanceof EdECPublicKey)) {
            return false;
        }
        if (!"EdDSA".equals(canonicalAlg) && !(publicKey instanceof ECPublicKey)) {
            return false;
        }
        try {
            Signature sig = Signature.getInstance(jcaSignatureAlgorithm(canonicalAlg));
            sig.initVerify(publicKey);
            sig.update(data);
            return sig.verify(signatureBytes);
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static byte[] sha256(byte[] input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", e);
        }
    }

    private static String extractAuthority(URI uri) {
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            String rawAuthority = uri.getRawAuthority();
            return rawAuthority != null ? rawAuthority.toLowerCase(Locale.ROOT) : "localhost";
        }
        int port = uri.getPort();
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "https";
        boolean isDefaultPort = port < 0
                || ("http".equals(scheme) && port == 80)
                || ("https".equals(scheme) && port == 443);
        return isDefaultPort
                ? host.toLowerCase(Locale.ROOT)
                : host.toLowerCase(Locale.ROOT) + ":" + port;
    }

    private record TrustedKeyEntry(
            JwkKey jwk,
            @Nullable PublicKey publicKey,
            @Nullable String algorithm,
            boolean supported) {
    }

    private record ParsedComponent(
            String name,
            @Nullable String dictionaryKey,
            String canonicalIdentifier) {
    }

    private record ParsedSignatureInput(
            String label,
            List<String> components,
            @Nullable Long created,
            @Nullable Long expires,
            @Nullable String keyId,
            @Nullable String alg,
            @Nullable String nonce,
            @Nullable String tag,
            String serializedSignatureParams) {
    }

    /**
     * Options controlling RFC 9421 {@code Signature-Input} covered components
     * and signature metadata parameters during {@link #signRequest}.
     *
     * @param label          signature dictionary label (defaults to {@code sig1})
     * @param components     explicit covered components (or {@code null} for UCP defaults)
     * @param created        explicit {@code created} timestamp (defaults to {@code Instant.now()})
     * @param includeCreated whether to emit {@code created} when {@code created} is {@code null}
     * @param expires        optional {@code expires} timestamp
     * @param algParam       optional {@code alg} signature parameter (e.g., {@code ecdsa-p256-sha256} or {@code ed25519})
     * @param nonce          optional anti-replay {@code nonce} parameter
     * @param tag            optional application {@code tag} parameter (e.g., {@code web-bot-auth})
     */
    public record SigningOptions(
            String label,
            @Nullable List<String> components,
            @Nullable Instant created,
            boolean includeCreated,
            @Nullable Instant expires,
            @Nullable String algParam,
            @Nullable String nonce,
            @Nullable String tag) {

        /**
         * Returns default UCP signing options ({@code sig1} label, automatic
         * component selection, and current {@code created} timestamp).
         *
         * @return default {@link SigningOptions}
         */
        public static SigningOptions defaults() {
            return builder().build();
        }

        /**
         * Creates a fluent builder for {@link SigningOptions}.
         *
         * @return new {@link Builder}
         */
        public static Builder builder() {
            return new Builder();
        }

        /**
         * Fluent builder for {@link SigningOptions}.
         */
        public static final class Builder {
            private String label = "sig1";
            private List<String> components;
            private Instant created;
            private boolean includeCreated = true;
            private Instant expires;
            private String algParam;
            private String nonce;
            private String tag;

            private Builder() {
            }

            /**
             * Sets the signature dictionary label (e.g., {@code sig1}).
             *
             * @param label signature label
             * @return this builder
             */
            public Builder label(String label) {
                this.label = label;
                return this;
            }

            /**
             * Sets explicit RFC 9421 covered component identifiers.
             *
             * @param components ordered list of component identifiers
             * @return this builder
             */
            public Builder components(List<String> components) {
                this.components = components;
                return this;
            }

            /**
             * Sets the {@code created} timestamp parameter.
             *
             * @param created creation timestamp
             * @return this builder
             */
            public Builder created(@Nullable Instant created) {
                this.created = created;
                return this;
            }

            /**
             * Sets whether to automatically include {@code created} when no
             * explicit {@code created} timestamp is supplied.
             *
             * @param includeCreated {@code true} to emit {@code created}
             * @return this builder
             */
            public Builder includeCreated(boolean includeCreated) {
                this.includeCreated = includeCreated;
                return this;
            }

            /**
             * Sets the {@code expires} timestamp parameter.
             *
             * @param expires expiration timestamp
             * @return this builder
             */
            public Builder expires(@Nullable Instant expires) {
                this.expires = expires;
                return this;
            }

            /**
             * Sets the optional {@code alg} parameter in {@code @signature-params}.
             *
             * @param algParam algorithm identifier (e.g., {@code ecdsa-p256-sha256} or {@code ed25519})
             * @return this builder
             */
            public Builder algParam(@Nullable String algParam) {
                this.algParam = algParam;
                return this;
            }

            /**
             * Sets the optional {@code nonce} parameter in {@code @signature-params}.
             *
             * @param nonce unique nonce string
             * @return this builder
             */
            public Builder nonce(@Nullable String nonce) {
                this.nonce = nonce;
                return this;
            }

            /**
             * Sets the optional {@code tag} parameter in {@code @signature-params}.
             *
             * @param tag signature tag (e.g., {@code web-bot-auth})
             * @return this builder
             */
            public Builder tag(@Nullable String tag) {
                this.tag = tag;
                return this;
            }

            /**
             * Builds an immutable {@link SigningOptions} instance.
             *
             * @return configured {@link SigningOptions}
             */
            public SigningOptions build() {
                return new SigningOptions(
                        label,
                        components != null ? List.copyOf(components) : null,
                        created,
                        includeCreated,
                        expires,
                        algParam,
                        nonce,
                        tag);
            }
        }
    }

    /**
     * Generated RFC 9421 / RFC 9530 HTTP headers produced by {@link #signRequest}.
     *
     * @param signatureInput value for the {@code Signature-Input} header
     * @param signature      value for the {@code Signature} header
     * @param contentDigest  value for the {@code Content-Digest} header (or {@code null} if bodyless)
     */
    public record SignedHeaders(
            String signatureInput,
            String signature,
            @Nullable String contentDigest) {

        /**
         * Converts the generated signature headers into an ordered map suitable
         * for attaching directly to an outgoing HTTP client request.
         *
         * @return map containing {@code Signature-Input}, {@code Signature}, and optional {@code Content-Digest}
         */
        public Map<String, String> toHeaderMap() {
            Map<String, String> map = new LinkedHashMap<>();
            if (contentDigest != null) {
                map.put("Content-Digest", contentDigest);
            }
            map.put("Signature-Input", signatureInput);
            map.put("Signature", signature);
            return Collections.unmodifiableMap(map);
        }
    }

    /**
     * Transport-neutral representation of an incoming HTTP request for RFC 9421
     * signature verification.
     *
     * @param method    HTTP method (e.g., {@code POST}, {@code GET})
     * @param scheme    URI scheme (e.g., {@code https}, {@code http})
     * @param authority target host (and non-default port)
     * @param path      raw request path
     * @param query     raw query string without leading {@code ?} (or {@code null})
     * @param headers   HTTP request headers
     * @param body      raw request body bytes (or {@code null})
     */
    public record VerificationRequest(
            String method,
            String scheme,
            String authority,
            String path,
            @Nullable String query,
            Map<String, String> headers,
            byte @Nullable [] body) {

        /**
         * Creates a {@link VerificationRequest} from an HTTP method, target
         * {@link URI}, header map, and raw body bytes.
         *
         * @param method    HTTP method
         * @param targetUri target request URI
         * @param headers   request headers
         * @param body      raw body bytes
         * @return populated {@link VerificationRequest}
         */
        public static VerificationRequest of(
                String method,
                URI targetUri,
                @Nullable Map<String, String> headers,
                byte @Nullable [] body) {
            Objects.requireNonNull(method, "method must not be null");
            Objects.requireNonNull(targetUri, "targetUri must not be null");
            String scheme = targetUri.getScheme() != null ? targetUri.getScheme() : "https";
            String path = (targetUri.getRawPath() != null && !targetUri.getRawPath().isEmpty())
                    ? targetUri.getRawPath()
                    : "/";
            String authority = extractAuthority(targetUri);
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    if ("host".equalsIgnoreCase(entry.getKey())
                            && entry.getValue() != null
                            && !entry.getValue().isBlank()) {
                        String lowerHost = entry.getValue().trim().toLowerCase(Locale.ROOT);
                        if ("http".equalsIgnoreCase(scheme) && lowerHost.endsWith(":80")) {
                            authority = lowerHost.substring(0, lowerHost.length() - 3);
                        } else if ("https".equalsIgnoreCase(scheme) && lowerHost.endsWith(":443")) {
                            authority = lowerHost.substring(0, lowerHost.length() - 4);
                        } else {
                            authority = lowerHost;
                        }
                        break;
                    }
                }
            }
            return new VerificationRequest(
                    method,
                    scheme,
                    authority,
                    path,
                    targetUri.getRawQuery(),
                    headers != null ? headers : Map.of(),
                    body);
        }
    }

    /**
     * Metadata returned after successful cryptographic verification of an
     * incoming RFC 9421 HTTP Message Signature.
     *
     * @param label             verified signature label (e.g., {@code sig1})
     * @param keyId             matched signer key ID ({@code kid})
     * @param algorithm         verified JWA algorithm ({@code ES256}, {@code ES384}, {@code ES512}, or {@code EdDSA})
     * @param key               matched public {@link JwkKey}
     * @param created           signature {@code created} epoch seconds, if present
     * @param expires           signature {@code expires} epoch seconds, if present
     * @param nonce             signature {@code nonce}, if present
     * @param tag               signature {@code tag}, if present
     * @param coveredComponents ordered list of verified RFC 9421 component identifiers
     */
    public record VerificationResult(
            String label,
            String keyId,
            String algorithm,
            JwkKey key,
            @Nullable Long created,
            @Nullable Long expires,
            @Nullable String nonce,
            @Nullable String tag,
            List<String> coveredComponents) {
    }
}

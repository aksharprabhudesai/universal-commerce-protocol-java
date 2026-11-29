package com.example.ucp.security;

import dev.ucomprotocol.ap2.Ap2MandateService;
import dev.ucomprotocol.ap2.JwkKey;
import dev.ucomprotocol.security.HttpMessageSignatureService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Simulated agent/platform RFC 9421 HTTP message signer active when
 * {@code ucp.signatures.enabled=true}.
 * <p>
 * Generates an ephemeral Ed25519 ({@code OKP} / {@code EdDSA}) key pair
 * ({@code demo-http-signer-ed25519}), registers its public JWK with the
 * storefront's {@link HttpMessageSignatureService}, and produces RFC 9421
 * {@code Signature-Input}, {@code Signature}, and RFC 9530
 * {@code Content-Digest} headers so developers and AI agents can test signed
 * UCP HTTP requests locally.
 */
@Service
@ConditionalOnProperty(prefix = "ucp.signatures", name = "enabled", havingValue = "true")
public class DemoHttpSignatureService {

    public static final String DEMO_SIGNER_KID = "demo-http-signer-ed25519";
    public static final String DEMO_SIGNER_ALG = "EdDSA";

    private final HttpMessageSignatureService signatureService;
    private final PrivateKey signerPrivateKey;
    private final JwkKey signerPublicJwk;

    public DemoHttpSignatureService(HttpMessageSignatureService signatureService) {
        this.signatureService = signatureService;
        KeyPair kp = Ap2MandateService.generateKeyPair(DEMO_SIGNER_ALG);
        this.signerPrivateKey = kp.getPrivate();
        this.signerPublicJwk = Ap2MandateService.toPublicJwk(kp.getPublic(), DEMO_SIGNER_KID, DEMO_SIGNER_ALG);
        this.signatureService.registerTrustedKey(this.signerPublicJwk);
    }

    public JwkKey getSignerPublicJwk() {
        return signerPublicJwk;
    }

    public JwkKey getPublicJwk() {
        return signerPublicJwk;
    }

    public Map<String, Object> signHttpRequest(
            String method,
            String targetUri,
            String body,
            String contentType) {
        return signHttpRequest(method, targetUri, Map.of(), body);
    }

    public Map<String, Object> signHttpRequest(
            String method,
            String targetUri,
            Map<String, String> headers,
            String body) {
        String effectiveMethod = (method != null && !method.isBlank()) ? method.trim().toUpperCase() : "POST";
        URI uri = URI.create(targetUri != null && !targetUri.isBlank()
                ? targetUri.trim()
                : "http://localhost:8082/ucp/v1/ask");
        Map<String, String> reqHeaders = headers != null ? headers : Map.of();
        byte[] bodyBytes = body != null ? body.getBytes(StandardCharsets.UTF_8) : new byte[0];

        HttpMessageSignatureService.SignedHeaders signed = signatureService.signRequest(
                effectiveMethod,
                uri,
                reqHeaders,
                bodyBytes,
                DEMO_SIGNER_KID,
                DEMO_SIGNER_ALG,
                signerPrivateKey);

        Map<String, String> headerMap = signed.toHeaderMap();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("keyId", DEMO_SIGNER_KID);
        result.put("algorithm", DEMO_SIGNER_ALG);
        result.put("method", effectiveMethod);
        result.put("targetUri", uri.toString());
        result.put("signatureInput", signed.signatureInput());
        result.put("signature", signed.signature());
        if (signed.contentDigest() != null) {
            result.put("contentDigest", signed.contentDigest());
        }
        result.put("headers", headerMap);
        return result;
    }
}

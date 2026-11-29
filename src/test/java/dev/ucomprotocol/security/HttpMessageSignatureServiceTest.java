package dev.ucomprotocol.security;

import dev.ucomprotocol.ap2.Ap2MandateService;
import dev.ucomprotocol.ap2.JwkKey;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HttpMessageSignatureServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-08-25T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);

    private KeyPair es256Keys;
    private KeyPair es384Keys;
    private KeyPair es512Keys;
    private KeyPair ed25519Keys;
    private HttpMessageSignatureService signatureService;

    @BeforeEach
    void setUp() {
        es256Keys = Ap2MandateService.generateKeyPair("ES256");
        es384Keys = Ap2MandateService.generateKeyPair("ES384");
        es512Keys = Ap2MandateService.generateKeyPair("ES512");
        ed25519Keys = Ap2MandateService.generateEd25519KeyPair();

        JwkKey es256Jwk = Ap2MandateService.toPublicJwk(es256Keys.getPublic(), "platform-es256", "ES256");
        JwkKey es384Jwk = Ap2MandateService.toPublicJwk(es384Keys.getPublic(), "platform-es384", "ES384");
        JwkKey es512Jwk = Ap2MandateService.toPublicJwk(es512Keys.getPublic(), "platform-es512", "ES512");
        JwkKey ed25519Jwk = Ap2MandateService.toPublicJwk(ed25519Keys.getPublic(), "platform-ed25519", "EdDSA");
        // Open-vocabulary unsupported key should not break key-set registration
        JwkKey unsupportedRsaJwk = new JwkKey("legacy-rsa-key", "RSA", null, "AQAB", null, "sig", "RS256");

        signatureService = new HttpMessageSignatureService(
                List.of(es256Jwk, es384Jwk, es512Jwk, ed25519Jwk, unsupportedRsaJwk),
                FIXED_CLOCK);
    }

    @Test
    void signsAndVerifiesEs256PostRequestWithContentDigest() {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/checkout-sessions");
        byte[] body = "{\"productId\":\"prod-1\",\"quantity\":2}".getBytes(StandardCharsets.UTF_8);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        headers.put("UCP-Agent", "profile=\"https://platform.example/.well-known/ucp\"");
        headers.put("Idempotency-Key", "550e8400-e29b-41d4-a716-446655440000");

        HttpMessageSignatureService.SignedHeaders signed = signatureService.signRequest(
                "POST", uri, headers, body, "platform-es256", "ES256", es256Keys.getPrivate());

        assertNotNull(signed.contentDigest());
        assertTrue(signed.contentDigest().startsWith("sha-256=:"));
        assertTrue(signed.signatureInput().contains("\"@method\" \"@authority\" \"@path\""));
        assertTrue(signed.signatureInput().contains("\"content-digest\""));
        assertTrue(signed.signatureInput().contains(";keyid=\"platform-es256\""));

        // Verify raw P1363 signature length is 64 bytes
        String rawB64 = signed.signature().substring("sig1=:".length(), signed.signature().length() - 1);
        assertEquals(64, Base64.getDecoder().decode(rawB64).length);

        headers.putAll(signed.toHeaderMap());
        HttpMessageSignatureService.VerificationResult result =
                signatureService.verifyRequest("POST", uri, headers, body);

        assertEquals("sig1", result.label());
        assertEquals("platform-es256", result.keyId());
        assertEquals("ES256", result.algorithm());
        assertEquals(FIXED_NOW.getEpochSecond(), result.created());
    }

    @Test
    void signsAndVerifiesEd25519WebBotAuthCompatibleRequest() {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/catalog/search?q=espresso&limit=5");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("UCP-Agent", "profile=\"https://platform.example/.well-known/ucp\"");
        headers.put("Signature-Agent", "sig1=\"https://platform.example/.well-known/ucp\";type=jwks_uri");

        HttpMessageSignatureService.SigningOptions options = HttpMessageSignatureService.SigningOptions.builder()
                .created(FIXED_NOW)
                .expires(FIXED_NOW.plusSeconds(3600))
                .algParam("ed25519")
                .nonce("nonce-xyz-987")
                .tag("web-bot-auth")
                .build();

        HttpMessageSignatureService.SignedHeaders signed = signatureService.signRequest(
                "GET", uri, headers, null, "platform-ed25519", "EdDSA", ed25519Keys.getPrivate(), options);

        assertNull(signed.contentDigest());
        assertTrue(signed.signatureInput().contains("\"@query\""));
        assertTrue(signed.signatureInput().contains("\"signature-agent\";key=\"sig1\""));
        assertTrue(signed.signatureInput().contains(";tag=\"web-bot-auth\""));

        headers.putAll(signed.toHeaderMap());
        HttpMessageSignatureService.VerificationResult result =
                signatureService.verifyRequest("GET", uri, headers, null);

        assertEquals("platform-ed25519", result.keyId());
        assertEquals("EdDSA", result.algorithm());
        assertEquals("nonce-xyz-987", result.nonce());
        assertEquals("web-bot-auth", result.tag());
        assertEquals(FIXED_NOW.plusSeconds(3600).getEpochSecond(), result.expires());
    }

    @Test
    void signsAndVerifiesEs384AndEs512WithTargetUri() {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/orders");
        byte[] body = "{\"cartId\":\"cart-42\"}".getBytes(StandardCharsets.UTF_8);

        HttpMessageSignatureService.SigningOptions opts384 = HttpMessageSignatureService.SigningOptions.builder()
                .components(List.of("@method", "@target-uri", "content-digest"))
                .algParam("ecdsa-p384-sha384")
                .build();
        Map<String, String> headers384 = new LinkedHashMap<>();
        var signed384 = signatureService.signRequest(
                "POST", uri, headers384, body, "platform-es384", "ES384", es384Keys.getPrivate(), opts384);
        headers384.putAll(signed384.toHeaderMap());
        var res384 = signatureService.verifyRequest("POST", uri, headers384, body);
        assertEquals("ES384", res384.algorithm());

        HttpMessageSignatureService.SigningOptions opts512 = HttpMessageSignatureService.SigningOptions.builder()
                .components(List.of("@method", "@target-uri", "content-digest"))
                .algParam("ecdsa-p521-sha512")
                .build();
        Map<String, String> headers512 = new LinkedHashMap<>();
        var signed512 = signatureService.signRequest(
                "POST", uri, headers512, body, "platform-es512", "ES512", es512Keys.getPrivate(), opts512);
        headers512.putAll(signed512.toHeaderMap());
        var res512 = signatureService.verifyRequest("POST", uri, headers512, body);
        assertEquals("ES512", res512.algorithm());
    }

    @Test
    void rejectsTamperedBodyWithDigestMismatch() {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/checkout-sessions");
        byte[] originalBody = "{\"amount\":25.00}".getBytes(StandardCharsets.UTF_8);
        byte[] tamperedBody = "{\"amount\":1.00}".getBytes(StandardCharsets.UTF_8);

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        var signed = signatureService.signRequest(
                "POST", uri, headers, originalBody, "platform-es256", "ES256", es256Keys.getPrivate());
        headers.putAll(signed.toHeaderMap());

        HttpSignatureException ex = assertThrows(HttpSignatureException.class,
                () -> signatureService.verifyRequest("POST", uri, headers, tamperedBody));
        assertEquals(HttpSignatureException.DIGEST_MISMATCH, ex.getErrorCode());
        assertEquals(400, ex.getHttpStatus());
    }

    @Test
    void rejectsExpiredSignature() {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/carts/c1");
        HttpMessageSignatureService.SigningOptions expiredOptions = HttpMessageSignatureService.SigningOptions.builder()
                .created(FIXED_NOW.minusSeconds(600))
                .expires(FIXED_NOW.minusSeconds(10))
                .build();

        Map<String, String> headers = new LinkedHashMap<>();
        var signed = signatureService.signRequest(
                "GET", uri, headers, null, "platform-es256", "ES256", es256Keys.getPrivate(), expiredOptions);
        headers.putAll(signed.toHeaderMap());

        HttpSignatureException ex = assertThrows(HttpSignatureException.class,
                () -> signatureService.verifyRequest("GET", uri, headers, null));
        assertEquals(HttpSignatureException.SIGNATURE_EXPIRED, ex.getErrorCode());
        assertEquals(401, ex.getHttpStatus());

        // Also verify maxSignatureAge enforcement against created timestamp
        JwkKey es256Jwk = Ap2MandateService.toPublicJwk(es256Keys.getPublic(), "platform-es256", "ES256");
        HttpMessageSignatureService maxAgeService = new HttpMessageSignatureService(
                List.of(es256Jwk), java.time.Duration.ofSeconds(300), FIXED_CLOCK, java.time.Duration.ZERO);
        HttpMessageSignatureService.SigningOptions staleCreatedOpts = HttpMessageSignatureService.SigningOptions.builder()
                .created(FIXED_NOW.minusSeconds(301))
                .build();
        Map<String, String> staleHeaders = new LinkedHashMap<>();
        var signedStale = maxAgeService.signRequest(
                "GET", uri, staleHeaders, null, "platform-es256", "ES256", es256Keys.getPrivate(), staleCreatedOpts);
        staleHeaders.putAll(signedStale.toHeaderMap());

        HttpSignatureException maxAgeEx = assertThrows(HttpSignatureException.class,
                () -> maxAgeService.verifyRequest("GET", uri, staleHeaders, null));
        assertEquals(HttpSignatureException.SIGNATURE_EXPIRED, maxAgeEx.getErrorCode());
    }

    @Test
    void rejectsUnknownKeyIdAndUnsupportedAlgorithm() {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/carts/c1");
        KeyPair unknownKeyPair = Ap2MandateService.generateKeyPair("ES256");

        Map<String, String> unknownHeaders = new LinkedHashMap<>();
        var signedUnknown = signatureService.signRequest(
                "GET", uri, unknownHeaders, null, "unknown-kid-999", "ES256", unknownKeyPair.getPrivate());
        unknownHeaders.putAll(signedUnknown.toHeaderMap());

        HttpSignatureException keyNotFound = assertThrows(HttpSignatureException.class,
                () -> signatureService.verifyRequest("GET", uri, unknownHeaders, null));
        assertEquals(HttpSignatureException.KEY_NOT_FOUND, keyNotFound.getErrorCode());
        assertEquals(401, keyNotFound.getHttpStatus());

        Map<String, String> rsaHeaders = new LinkedHashMap<>();
        rsaHeaders.put("Signature-Input", "sig1=(\"@method\" \"@authority\" \"@path\");keyid=\"legacy-rsa-key\"");
        rsaHeaders.put("Signature", "sig1=:" + Base64.getEncoder().encodeToString(new byte[64]) + ":");

        HttpSignatureException unsupported = assertThrows(HttpSignatureException.class,
                () -> signatureService.verifyRequest("GET", uri, rsaHeaders, null));
        assertEquals(HttpSignatureException.ALGORITHM_UNSUPPORTED, unsupported.getErrorCode());
        assertEquals(400, unsupported.getHttpStatus());
    }

    @Test
    void rejectsAsn1DerEncodedEcdsaSignature() throws Exception {
        URI uri = URI.create("https://merchant.example.com/ucp/v1/carts/c1");
        String params = "(\"@method\" \"@authority\" \"@path\");created="
                + FIXED_NOW.getEpochSecond() + ";keyid=\"platform-es256\"";
        var req = HttpMessageSignatureService.VerificationRequest.of("GET", uri, Map.of(), null);
        String sigBase = signatureService.buildSignatureBase(List.of("@method", "@authority", "@path"), params, req);

        Signature derSigner = Signature.getInstance("SHA256withECDSA");
        derSigner.initSign(es256Keys.getPrivate());
        derSigner.update(sigBase.getBytes(StandardCharsets.UTF_8));
        byte[] derBytes = derSigner.sign();

        Map<String, String> headers = Map.of(
                "Signature-Input", "sig1=" + params,
                "Signature", "sig1=:" + Base64.getEncoder().encodeToString(derBytes) + ":");

        HttpSignatureException ex = assertThrows(HttpSignatureException.class,
                () -> signatureService.verifyRequest("GET", uri, headers, null));
        assertEquals(HttpSignatureException.SIGNATURE_INVALID, ex.getErrorCode());
    }

    @Test
    void filterPermissiveModeAllowsUnsignedAndVerifiesSignedWhilePreservingRequestBody() throws Exception {
        UcpSignatureVerificationFilter permissiveFilter = new UcpSignatureVerificationFilter(
                signatureService, List.of("/ucp/"), false);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestCheckoutController())
                .addFilters(permissiveFilter)
                .build();

        String payload = "{\"productId\":\"sku-espresso\",\"quantity\":3}";
        byte[] bodyBytes = payload.getBytes(StandardCharsets.UTF_8);

        // 1. Unsigned request passes through in permissive mode and @RequestBody deserializes
        mockMvc.perform(post("/ucp/v1/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyBytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value("sku-espresso"))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.verifiedKeyId").value("unsigned"));

        // 2. Validly signed Ed25519 request is verified AND @RequestBody still deserializes cleanly!
        URI targetUri = URI.create("http://localhost/ucp/v1/checkout");
        var signed = signatureService.signRequest(
                "POST",
                targetUri,
                Map.of("Content-Type", MediaType.APPLICATION_JSON_VALUE),
                bodyBytes,
                "platform-ed25519",
                "EdDSA",
                ed25519Keys.getPrivate());

        mockMvc.perform(post("/ucp/v1/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Content-Digest", signed.contentDigest())
                        .header("Signature-Input", signed.signatureInput())
                        .header("Signature", signed.signature())
                        .content(bodyBytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value("sku-espresso"))
                .andExpect(jsonPath("$.quantity").value(3))
                .andExpect(jsonPath("$.verifiedKeyId").value("platform-ed25519"));

        // 3. Signed request with tampered body is rejected even in permissive mode
        mockMvc.perform(post("/ucp/v1/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Content-Digest", signed.contentDigest())
                        .header("Signature-Input", signed.signatureInput())
                        .header("Signature", signed.signature())
                        .content("{\"productId\":\"sku-espresso\",\"quantity\":999}".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("digest_mismatch"))
                .andExpect(jsonPath("$.message").isString());
    }

    @Test
    void filterStrictModeRejectsUnsignedOnProtectedPathsAndAllowsPublicDiscovery() throws Exception {
        UcpSignatureVerificationFilter strictFilter = new UcpSignatureVerificationFilter(
                signatureService, List.of("/ucp/"), true);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new TestCheckoutController())
                .addFilters(strictFilter)
                .build();

        byte[] bodyBytes = "{\"productId\":\"sku-grinder\",\"quantity\":1}".getBytes(StandardCharsets.UTF_8);

        // 1. Unsigned request on /ucp/v1/checkout rejected with 401 signature_missing JSON
        mockMvc.perform(post("/ucp/v1/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(bodyBytes))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("signature_missing"))
                .andExpect(jsonPath("$.message").isString());

        // 2. Unsigned request on /.well-known/ucp (outside /ucp/) passes through untouched
        mockMvc.perform(get("/.well-known/ucp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("public-discovery"));

        // 3. Validly signed ES256 request on /ucp/v1/checkout succeeds and deserializes @RequestBody
        URI targetUri = URI.create("http://localhost/ucp/v1/checkout");
        var signed = signatureService.signRequest(
                "POST",
                targetUri,
                Map.of("Content-Type", MediaType.APPLICATION_JSON_VALUE),
                bodyBytes,
                "platform-es256",
                "ES256",
                es256Keys.getPrivate());

        mockMvc.perform(post("/ucp/v1/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Content-Digest", signed.contentDigest())
                        .header("Signature-Input", signed.signatureInput())
                        .header("Signature", signed.signature())
                        .content(bodyBytes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value("sku-grinder"))
                .andExpect(jsonPath("$.quantity").value(1))
                .andExpect(jsonPath("$.verifiedKeyId").value("platform-es256"));
    }

    record CheckoutPayload(String productId, int quantity) {
    }

    @RestController
    static class TestCheckoutController {

        @PostMapping("/ucp/v1/checkout")
        public Map<String, Object> createCheckout(
                @RequestBody CheckoutPayload payload,
                HttpServletRequest request) {
            Object attr = request.getAttribute(UcpSignatureVerificationFilter.VERIFIED_SIGNATURE_ATTRIBUTE);
            String verifiedKid = (attr instanceof HttpMessageSignatureService.VerificationResult res)
                    ? res.keyId()
                    : "unsigned";
            return Map.of(
                    "productId", payload.productId(),
                    "quantity", payload.quantity(),
                    "verifiedKeyId", verifiedKid);
        }

        @GetMapping("/.well-known/ucp")
        public Map<String, String> discovery() {
            return Map.of("status", "public-discovery");
        }
    }
}

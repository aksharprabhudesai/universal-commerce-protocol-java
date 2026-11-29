package com.example.ucp;

import com.example.ucp.security.DemoHttpSignatureService;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UcpExampleApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void discoveryAndAgentCardAdvertiseAllV05CapabilitiesExtensionsKeysAndTransports() throws Exception {
        mockMvc.perform(get("/.well-known/ucp"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ucp.version").value("2026-08-25"))
                .andExpect(jsonPath("$.ucp.services['dev.ucp.shopping'].length()").value(3))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.catalog.search']").isArray())
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.catalog.lookup']").isArray())
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.cart']").isArray())
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.checkout']").isArray())
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.common.ask'][0].schema")
                        .value("https://ucp.dev/2026-08-25/schemas/common/ask.json"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.ask'][0].schema")
                        .value("https://ucp.dev/2026-08-25/schemas/common/ask.json"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.common.location.search'][0].schema")
                        .value("https://ucp.dev/2026-08-25/schemas/common/location_search.json"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.common.location.lookup'][0].schema")
                        .value("https://ucp.dev/2026-08-25/schemas/common/location_lookup.json"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.fulfillment'][0].extends")
                        .value("dev.ucp.shopping.checkout"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.discount'][0].extends.length()")
                        .value(2))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.discount'][0].extends[0]")
                        .value("dev.ucp.shopping.checkout"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.discount'][0].extends[1]")
                        .value("dev.ucp.shopping.cart"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.buyer_consent'][0].extends")
                        .value("dev.ucp.shopping.checkout"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.common.payment.ap2_mandate'][0].extends")
                        .value("dev.ucp.shopping.checkout"))
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.shopping.order']").isArray())
                .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.common.identity_linking']").isArray())
                .andExpect(jsonPath("$.ucp.payment_handlers['com.example.processor_tokenizer'][0].id")
                        .value("processor_tokenizer"))
                .andExpect(jsonPath("$.ucp.payment_handlers['com.example.processor_tokenizer'][0].available_instruments[0].type")
                        .value("card"))
                .andExpect(jsonPath("$.keys.length()").value(2))
                .andExpect(jsonPath("$.keys[0].kid").value("storefront-wba-ed25519"))
                .andExpect(jsonPath("$.keys[0].kty").value("OKP"))
                .andExpect(jsonPath("$.keys[0].crv").value("Ed25519"))
                .andExpect(jsonPath("$.keys[0].y").doesNotExist())
                .andExpect(jsonPath("$.keys[1].kid").value("storefront-ap2-2026"))
                .andExpect(jsonPath("$.keys[1].kty").value("EC"))
                .andExpect(jsonPath("$.keys[1].crv").value("P-256"));

        mockMvc.perform(get("/.well-known/agent-card.json"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value("0.5.0"))
                .andExpect(jsonPath("$.protocolVersion").value("2026-08-25"))
                .andExpect(jsonPath("$.skills.length()").value(10));
    }

    @Test
    void askAndLocationRestEndpointsAnswerQuestionsAndResolveFlagshipStores() throws Exception {
        // 1. Product-grounded Ask query
        mockMvc.perform(post("/ucp/v1/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"query\":\"Which espresso machines do you have in stock?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("Barista Pro Espresso Machine")))
                .andExpect(jsonPath("$.matchedProductIds[0]").value("prod-espresso-01"))
                .andExpect(jsonPath("$.citations").isArray());

        // 2. Store-hours & promo Ask queries
        mockMvc.perform(get("/ucp/v1/ask").param("q", "What are your store hours and pickup locations?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("San Francisco Roastery")))
                .andExpect(jsonPath("$.citations.length()").value(3));

        mockMvc.perform(get("/ucp/v1/ask").param("q", "Do you have any active promo codes or express shipping?"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("WELCOME10")))
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("COFFEE20")));

        // 3. Location search (all 3 flagship stores + spatial radius filter around San Francisco)
        mockMvc.perform(get("/ucp/v1/locations").param("pickupOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));

        mockMvc.perform(post("/ucp/v1/locations/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":37.7858,\"longitude\":-122.4065,\"radiusKm\":25.0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1))
                .andExpect(jsonPath("$.items[0].id").value("loc-sf-flagship"))
                .andExpect(jsonPath("$.items[0].city").value("San Francisco"));

        // 4. Location lookup by ID
        mockMvc.perform(get("/ucp/v1/locations/loc-nyc-soho"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("CremaCraft New York SoHo Showroom"))
                .andExpect(jsonPath("$.curbsidePickupSupported").value(true));
    }

    @Test
    void fullRestShoppingJourneyWithExtensionsEnforcesAp2MandateOverUpdatedTotal() throws Exception {
        // 1. Create cart ($200 subtotal: $149 grinder + $34*2=$68 cups = $217.00)
        MvcResult cartRes = mockMvc.perform(post("/ucp/v1/carts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "cust-demo-01",
                                  "items": [
                                    {"productId": "prod-grinder-02", "quantity": 1},
                                    {"productId": "prod-mugs-03", "quantity": 2}
                                  ]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(217.00))
                .andReturn();

        String cartId = objectMapper.readTree(cartRes.getResponse().getContentAsString()).get("id").asString();

        // 2. Create checkout session -> $217.00 signed with ap2.merchant_authorization
        MvcResult chkRes = mockMvc.perform(post("/ucp/v1/checkout-sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cartId\":\"" + cartId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY_FOR_COMPLETE"))
                .andExpect(jsonPath("$.totalAmount").value(217.00))
                .andExpect(jsonPath("$.fulfillment.options.length()").value(3))
                .andExpect(jsonPath("$.ap2.merchant_authorization").isNotEmpty())
                .andReturn();

        String checkoutId = objectMapper.readTree(chkRes.getResponse().getContentAsString()).get("id").asString();

        // 3. Sign an early mandate BEFORE extensions are applied ($217.00)
        MvcResult staleMandateRes = mockMvc.perform(post("/ucp/v1/ap2/mandates/sign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkoutId\":\"" + checkoutId + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String staleMandate = objectMapper.readTree(staleMandateRes.getResponse().getContentAsString())
                .get("checkoutMandate").asString();

        // 4. Apply checkout extensions: WELCOME10 (10% off $217.00 = $21.70) + COFFEE20 ($20.00)
        //    + Express 2-Day Air ($15.00) + Buyer Consent -> new total = 217.00 - 41.70 + 15.00 = 190.30
        mockMvc.perform(patch("/ucp/v1/checkout-sessions/" + checkoutId + "/extensions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "promoCodes": ["WELCOME10", "COFFEE20"],
                                  "fulfillment": {
                                    "method": "shipping",
                                    "selectedOptionId": "ship-express",
                                    "destination": {
                                      "recipientName": "Alex Rivera",
                                      "streetLine1": "500 Howard St",
                                      "city": "San Francisco",
                                      "stateProvince": "CA",
                                      "postalCode": "94105",
                                      "country": "US"
                                    }
                                  },
                                  "buyerConsent": {
                                    "termsAccepted": true,
                                    "privacyAccepted": true,
                                    "marketingOptIn": true
                                  }
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.discounts.totalDiscountAmount").value(41.70))
                .andExpect(jsonPath("$.fulfillment.selectedOptionId").value("ship-express"))
                .andExpect(jsonPath("$.buyerConsent.termsAccepted").value(true))
                .andExpect(jsonPath("$.totalAmount").value(190.30))
                .andExpect(jsonPath("$.ap2.merchant_authorization").isNotEmpty());

        // 5. Submitting the stale pre-discount mandate MUST fail because the checkout total changed!
        mockMvc.perform(post("/ucp/v1/checkout-sessions/" + checkoutId + "/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ap2\":{\"checkout_mandate\":\"" + staleMandate + "\"}}"))
                .andExpect(status().isBadRequest());

        // 6. Sign a fresh SD-JWT+kb mandate over the updated $190.30 checkout and complete order
        MvcResult freshMandateRes = mockMvc.perform(post("/ucp/v1/ap2/mandates/sign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"checkoutId\":\"" + checkoutId + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String freshMandate = objectMapper.readTree(freshMandateRes.getResponse().getContentAsString())
                .get("checkoutMandate").asString();

        MvcResult completeRes = mockMvc.perform(post("/ucp/v1/checkout-sessions/" + checkoutId + "/complete")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"ap2\":{\"checkout_mandate\":\"" + freshMandate + "\"}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.totalAmount").value(190.30))
                .andExpect(jsonPath("$.orderId").isNotEmpty())
                .andReturn();

        String orderId = objectMapper.readTree(completeRes.getResponse().getContentAsString()).get("orderId").asString();

        // 7. Inspect placed order -> reflects exact discounted + express shipping total ($190.30)
        mockMvc.perform(get("/ucp/v1/orders/" + orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.customerEmail").value("alex@example.com"))
                .andExpect(jsonPath("$.totalAmount").value(190.30));
    }

    @Test
    void rfc9421SignedHttpRequestsVerifySignatureAndRejectTamperedContentDigest() throws Exception {
        String requestBody = "{\"query\":\"What are your store hours?\"}";
        String targetUri = "http://localhost/ucp/v1/ask";

        MvcResult signRes = mockMvc.perform(post("/ucp/v1/signatures/demo-sign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "method": "POST",
                                  "targetUri": "http://localhost/ucp/v1/ask",
                                  "body": "{\\"query\\":\\"What are your store hours?\\"}",
                                  "contentType": "application/json"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keyId").value(DemoHttpSignatureService.DEMO_SIGNER_KID))
                .andExpect(jsonPath("$.signatureInput").isNotEmpty())
                .andExpect(jsonPath("$.signature").isNotEmpty())
                .andExpect(jsonPath("$.contentDigest").isNotEmpty())
                .andReturn();

        JsonNode signed = objectMapper.readTree(signRes.getResponse().getContentAsString());
        String sigInput = signed.get("signatureInput").asString();
        String sig = signed.get("signature").asString();
        String digest = signed.get("contentDigest").asString();

        // 1. Valid RFC 9421 signed request passes UcpSignatureVerificationFilter AND controller reads @RequestBody
        mockMvc.perform(post(targetUri)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Signature-Input", sigInput)
                        .header("Signature", sig)
                        .header("Content-Digest", digest)
                        .content(requestBody.getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("San Francisco Roastery")));

        // 2. Tampering with the body while keeping the signed Content-Digest fails at filter layer
        mockMvc.perform(post(targetUri)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Signature-Input", sigInput)
                        .header("Signature", sig)
                        .header("Content-Digest", digest)
                        .content("{\"query\":\"Tampered query body!\"}".getBytes(StandardCharsets.UTF_8)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("digest_mismatch"));
    }

    @Test
    void fullMcpAgentJourneyWithAskLocationsCheckoutExtensionsAndAp2Mandate() throws Exception {
        // 1. MCP initialize (v0.5.0)
        mockMvc.perform(post("/ucp/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-03-26"}}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.protocolVersion").value("2025-03-26"))
                .andExpect(jsonPath("$.result.serverInfo.version").value("0.5.0"));

        // 2. MCP tools/list (21 tools including ask_merchant, search_locations, lookup_location, apply_checkout_extensions)
        mockMvc.perform(post("/ucp/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"jsonrpc":"2.0","id":2,"method":"tools/list"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tools.length()").value(21));

        // 3. Call ask_merchant, search_locations, lookup_location via MCP
        JsonNode askPayload = callMcpTool(3, "ask_merchant", "{\"query\":\"Do you offer promo codes?\"}");
        assertThat(askPayload.get("answer").asString()).contains("WELCOME10");

        JsonNode locSearch = callMcpTool(4, "search_locations", "{\"city\":\"Seattle\"}");
        assertThat(locSearch.get("count").asInt()).isEqualTo(1);
        assertThat(locSearch.at("/items/0/id").asString()).isEqualTo("loc-sea-roastery");

        JsonNode locLookup = callMcpTool(5, "lookup_location", "{\"locationId\":\"loc-sf-flagship\"}");
        assertThat(locLookup.get("city").asString()).isEqualTo("San Francisco");

        // 4. Create cart, add $499.00 espresso machine, create checkout
        JsonNode cartPayload = callMcpTool(6, "create_cart", "{\"customerId\":\"cust-demo-01\"}");
        String cartId = cartPayload.get("id").asString();
        callMcpTool(7, "update_cart",
                "{\"cartId\":\"" + cartId + "\",\"action\":\"add\",\"productId\":\"prod-espresso-01\",\"quantity\":1}");
        JsonNode checkout = callMcpTool(8, "create_checkout", "{\"cartId\":\"" + cartId + "\"}");
        String checkoutId = checkout.get("id").asString();

        // 5. Apply COFFEE20 ($20 off) + SF store pickup ($0) + buyer consent -> $479.00
        JsonNode extendedCheckout = callMcpTool(9, "apply_checkout_extensions",
                "{\"checkoutId\":\"" + checkoutId + "\",\"promoCode\":\"COFFEE20\","
                        + "\"fulfillmentMethod\":\"pickup\",\"pickupLocationId\":\"loc-sf-flagship\","
                        + "\"selectedOptionId\":\"pickup-store\",\"termsAccepted\":true,\"privacyAccepted\":true}");
        assertThat(extendedCheckout.get("totalAmount").decimalValue()).isEqualByComparingTo("479.00");
        assertThat(extendedCheckout.at("/fulfillment/locationId").asString()).isEqualTo("loc-sf-flagship");

        // 6. Sign AP2 mandate over $479.00 checkout & complete order
        JsonNode signedMandate = callMcpTool(10, "sign_ap2_checkout_mandate",
                "{\"checkoutId\":\"" + checkoutId + "\"}");
        String mandate = signedMandate.get("checkoutMandate").asString();

        JsonNode completed = callMcpTool(11, "complete_checkout",
                "{\"checkoutId\":\"" + checkoutId + "\",\"checkoutMandate\":\"" + mandate + "\"}");
        assertThat(completed.get("status").asString()).isEqualTo("COMPLETED");

        JsonNode order = callMcpTool(12, "get_order", "{\"orderId\":\"" + completed.get("orderId").asString() + "\"}");
        assertThat(order.get("totalAmount").decimalValue()).isEqualByComparingTo("479.00");
    }

    @Nested
    @SpringBootTest(properties = "ucp.signatures.require-signature=true")
    @AutoConfigureMockMvc
    class WhenStrictHttpSignaturesRequired {

        @Autowired
        private MockMvc strictMockMvc;

        @Autowired
        private DemoHttpSignatureService demoHttpSignatureService;

        @Test
        void unsignedProtectedRequestsAreRejectedWith401WhileSignedRequestsSucceed() throws Exception {
            // Discovery at /.well-known/ucp remains public
            strictMockMvc.perform(get("/.well-known/ucp"))
                    .andExpect(status().isOk());

            // Unsigned request to /ucp/v1/ask is rejected with 401 signature_missing
            strictMockMvc.perform(post("/ucp/v1/ask")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"query\":\"espresso\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.error").value("signature_missing"));

            // Signed request succeeds with 200 OK
            String body = "{\"query\":\"espresso\"}";
            Map<String, Object> signed = demoHttpSignatureService.signHttpRequest(
                    "POST", "http://localhost/ucp/v1/ask", body, "application/json");

            strictMockMvc.perform(post("http://localhost/ucp/v1/ask")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("Signature-Input", String.valueOf(signed.get("signatureInput")))
                            .header("Signature", String.valueOf(signed.get("signature")))
                            .header("Content-Digest", String.valueOf(signed.get("contentDigest")))
                            .content(body.getBytes(StandardCharsets.UTF_8)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.answer").value(org.hamcrest.Matchers.containsString("Barista Pro")));
        }
    }

    @Nested
    @SpringBootTest(properties = "ucp.ap2.enabled=false")
    @AutoConfigureMockMvc
    class WhenAp2DisabledInConfig {

        @Autowired
        private MockMvc disabledMockMvc;

        @Autowired
        private ObjectMapper disabledMapper;

        @Test
        void storefrontAllowsDirectCheckoutWithoutMandateWhenAp2Disabled() throws Exception {
            disabledMockMvc.perform(get("/.well-known/ucp"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ucp.payment_handlers").isMap())
                    .andExpect(jsonPath("$.keys.length()").value(1))
                    .andExpect(jsonPath("$.keys[0].kid").value("storefront-wba-ed25519"))
                    .andExpect(jsonPath("$.ucp.capabilities['dev.ucp.common.payment.ap2_mandate']").doesNotExist());

            MvcResult chkRes = disabledMockMvc.perform(post("/ucp/v1/checkout-sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"customerId\":\"cust-demo-01\",\"items\":[{\"productId\":\"prod-mugs-03\",\"quantity\":1}]}"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.ap2").doesNotExist())
                    .andReturn();

            String checkoutId = disabledMapper.readTree(chkRes.getResponse().getContentAsString()).get("id").asString();

            disabledMockMvc.perform(post("/ucp/v1/checkout-sessions/" + checkoutId + "/complete"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"));
        }
    }

    private JsonNode callMcpTool(int id, String toolName, String argsJson) throws Exception {
        MvcResult result = mockMvc.perform(post("/ucp/mcp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"jsonrpc\":\"2.0\",\"id\":" + id
                                + ",\"method\":\"tools/call\",\"params\":{\"name\":\"" + toolName
                                + "\",\"arguments\":" + argsJson + "}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.isError").value(false))
                .andReturn();
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        String text = root.at("/result/content/0/text").asString();
        return objectMapper.readTree(text);
    }
}

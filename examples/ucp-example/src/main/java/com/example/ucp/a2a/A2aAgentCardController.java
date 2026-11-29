package com.example.ucp.a2a;

import dev.ucomprotocol.autoconfigure.UcpProperties;
import dev.ucomprotocol.discovery.UcpDiscoveryController;
import dev.ucomprotocol.spi.CommerceAdapter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Exposes an Agent-to-Agent (A2A) Agent Card at
 * {@code /.well-known/agent-card.json} advertising the sample store's UCP
 * 2026-08-25 shopping, Ask Q&amp;A, location discovery, checkout extensions,
 * AP2 Mandate, RFC 9421 HTTP signature, and transport capabilities.
 */
@RestController
public class A2aAgentCardController {

    private final UcpProperties properties;
    private final CommerceAdapter commerceAdapter;

    public A2aAgentCardController(UcpProperties properties, CommerceAdapter commerceAdapter) {
        this.properties = properties;
        this.commerceAdapter = commerceAdapter;
    }

    @GetMapping("/.well-known/agent-card.json")
    public Map<String, Object> getAgentCard() {
        Map<String, Object> card = new LinkedHashMap<>();
        card.put("name", "UCP Java Sample Storefront Agent");
        card.put("description",
                "Reference Universal Commerce Protocol (UCP " + UcpDiscoveryController.UCP_VERSION
                        + ") merchant service supporting natural-language Ask, store location discovery, catalog search, cart management, checkout extensions, AP2-protected checkout sessions, RFC 9421 HTTP message signatures, order tracking, and customer identity linking.");
        card.put("url", properties.getServices().getRestEndpoint());
        card.put("version", "0.5.0");
        card.put("protocolVersion", UcpDiscoveryController.UCP_VERSION);
        card.put("discoveryUrl", "http://localhost:8082/.well-known/ucp");
        card.put("mcpEndpoint", properties.getServices().getMcpEndpoint());
        card.put("defaultInputModes", List.of("application/json", "text/plain"));
        card.put("defaultOutputModes", List.of("application/json"));
        card.put("capabilities", Map.of("streaming", false, "pushNotifications", false));

        List<Map<String, Object>> skills = new ArrayList<>();
        if (commerceAdapter.getAskAdapter() != null) {
            skills.add(Map.of(
                    "id", UcpDiscoveryController.SHOPPING_ASK_CAPABILITY,
                    "name", "Merchant & Shopping Ask Q&A",
                    "description", "Answer natural-language questions about products, store hours, shipping, promo codes, and AP2 mandates.",
                    "examples", List.of(
                            "What are your store hours and pickup locations?",
                            "What promo codes and shipping options are available?")));
        }
        if (commerceAdapter.getLocationAdapter() != null) {
            skills.add(Map.of(
                    "id", UcpDiscoveryController.LOCATION_SEARCH_CAPABILITY,
                    "name", "Store Location Search & Lookup",
                    "description", "Search physical flagship roastery locations by city, coordinates, or pickup support and look up store details by ID.",
                    "examples", List.of(
                            "Find pickup stores in San Francisco",
                            "Look up location loc-nyc-soho")));
        }
        skills.add(Map.of(
                "id", "dev.ucp.shopping.catalog",
                "name", "Catalog Search & Lookup",
                "description", "Search products by keyword/category or look up product details by ID or SKU.",
                "examples", List.of(
                        "Search for espresso machines and grinders",
                        "Look up product prod-espresso-01")));
        skills.add(Map.of(
                "id", "dev.ucp.shopping.cart",
                "name", "Shopping Cart Management",
                "description", "Create carts and add, update, or remove line items.",
                "examples", List.of("Create a cart for cust-demo-01 and add 2 ceramic espresso cups")));
        skills.add(Map.of(
                "id", "dev.ucp.shopping.checkout",
                "name", "Checkout Lifecycle",
                "description", "Initiate, update, complete, or cancel UCP checkout sessions.",
                "examples", List.of("Create a checkout session for my cart and complete the purchase")));
        if (properties.getExtensions().isFulfillmentEnabled()
                || properties.getExtensions().isDiscountEnabled()
                || properties.getExtensions().isBuyerConsentEnabled()) {
            skills.add(Map.of(
                    "id", "dev.ucp.shopping.extensions",
                    "name", "Checkout Fulfillment, Discounts & Buyer Consent",
                    "description",
                    "Apply shipping or store pickup options, evaluate promo codes (WELCOME10, COFFEE20), and capture buyer terms/privacy consent on checkout sessions.",
                    "examples", List.of("Apply promo code WELCOME10, select Express 2-Day Air shipping, and accept terms")));
        }
        if (properties.getAp2().isEnabled()) {
            skills.add(Map.of(
                    "id", UcpDiscoveryController.AP2_MANDATE_CAPABILITY,
                    "name", "AP2 Cryptographic Checkout Mandates",
                    "description",
                    "Verifies merchant detached JWS checkout signatures (ap2.merchant_authorization) and enforces SD-JWT+kb checkout mandates (ap2.checkout_mandate) before order placement.",
                    "examples", List.of("Sign an AP2 checkout mandate for my checkout session and complete the order")));
        }
        if (properties.getSignatures().isEnabled()) {
            skills.add(Map.of(
                    "id", "dev.ucp.security.http_signatures",
                    "name", "RFC 9421 HTTP Message Signatures",
                    "description",
                    "Verifies RFC 9421 Signature/Signature-Input headers and RFC 9530 Content-Digest integrity on signed agent HTTP calls.",
                    "examples", List.of("Sign an HTTP POST to /ucp/v1/ask using EdDSA and verify Content-Digest")));
        }
        skills.add(Map.of(
                "id", "dev.ucp.shopping.order",
                "name", "Order Lookup & Cancellation",
                "description", "Inspect confirmed orders by ID/customer or cancel an order.",
                "examples", List.of("Check the status of my placed order")));
        skills.add(Map.of(
                "id", "dev.ucp.common.identity_linking",
                "name", "Customer Identity Linking",
                "description", "Retrieve or register customer profiles for personalized orders.",
                "examples", List.of("Look up customer cust-demo-01")));

        card.put("skills", List.copyOf(skills));
        return card;
    }
}

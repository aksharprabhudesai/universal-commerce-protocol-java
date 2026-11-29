package dev.ucomprotocol.autoconfigure;

import dev.ucomprotocol.ap2.Ap2CommerceAdapter;
import dev.ucomprotocol.ap2.Ap2MandateService;
import dev.ucomprotocol.ap2.JwkKey;
import dev.ucomprotocol.discovery.UcpDiscoveryController;
import dev.ucomprotocol.model.AskRequest;
import dev.ucomprotocol.model.AskResponse;
import dev.ucomprotocol.model.BuyerConsentInfo;
import dev.ucomprotocol.model.Cart;
import dev.ucomprotocol.model.Checkout;
import dev.ucomprotocol.model.DiscountInfo;
import dev.ucomprotocol.model.FulfillmentInfo;
import dev.ucomprotocol.model.StoreLocation;
import dev.ucomprotocol.resilience.ResilientCommerceAdapter;
import dev.ucomprotocol.security.HttpMessageSignatureService;
import dev.ucomprotocol.security.UcpSignatureVerificationFilter;
import dev.ucomprotocol.spi.AskAdapter;
import dev.ucomprotocol.spi.CartAdapter;
import dev.ucomprotocol.spi.CatalogAdapter;
import dev.ucomprotocol.spi.CommerceAdapter;
import dev.ucomprotocol.spi.CustomerAdapter;
import dev.ucomprotocol.spi.OrderAdapter;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class UcpV05FeaturesAutoConfigurationTest {

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(UcpAutoConfiguration.class));

    private final ApplicationContextRunner nonWebRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(UcpAutoConfiguration.class));

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void defaultsAdvertiseAskAndLocationFromMockAdapterWhileExtensionsAndSignaturesStayOptIn() {
        webRunner.run(context -> {
            assertThat(context).doesNotHaveBean(HttpMessageSignatureService.class);
            assertThat(context).doesNotHaveBean(UcpSignatureVerificationFilter.class);

            CommerceAdapter adapter = context.getBean(CommerceAdapter.class);
            assertThat(adapter.getAskAdapter()).isNotNull();
            assertThat(adapter.getAskAdapter().ask("shipping policy").getAnswer()).contains("shipping policy");
            assertThat(adapter.getLocationAdapter()).isNotNull();
            assertThat(adapter.getLocationAdapter().searchLocations("San Francisco")).hasSize(1);
            assertThat(adapter.getLocationAdapter().getLocationById("loc-1")).isPresent();

            UcpDiscoveryController discovery = context.getBean(UcpDiscoveryController.class);
            JsonNode root = jsonMapper.valueToTree(discovery.getDiscoveryInfo());
            JsonNode caps = root.path("ucp").path("capabilities");

            assertThat(caps.at("/dev.ucp.common.ask/0/spec").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/specification/common/ask/");
            assertThat(caps.at("/dev.ucp.common.ask/0/schema").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/schemas/common/ask.json");
            assertThat(caps.at("/dev.ucp.shopping.ask/0/spec").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/specification/shopping/ask/");
            assertThat(caps.at("/dev.ucp.shopping.ask/0/schema").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/schemas/common/ask.json");

            assertThat(caps.at("/dev.ucp.common.location.search/0/spec").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/specification/common/location/search/");
            assertThat(caps.at("/dev.ucp.common.location.search/0/schema").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/schemas/common/location_search.json");
            assertThat(caps.at("/dev.ucp.common.location.lookup/0/spec").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/specification/common/location/lookup/");
            assertThat(caps.at("/dev.ucp.common.location.lookup/0/schema").asString())
                    .isEqualTo("https://ucp.dev/2026-08-25/schemas/common/location_lookup.json");

            assertThat(caps.has("dev.ucp.shopping.fulfillment")).isFalse();
            assertThat(caps.has("dev.ucp.shopping.discount")).isFalse();
            assertThat(caps.has("dev.ucp.shopping.buyer_consent")).isFalse();
        });
    }

    @Test
    void shoppingExtensionsAdvertiseMultiParentDiscountAndSingleParentFulfillmentAndConsent() {
        webRunner
                .withPropertyValues(
                        "ucp.extensions.fulfillment-enabled=true",
                        "ucp.extensions.discount-enabled=true",
                        "ucp.extensions.buyer-consent-enabled=true")
                .run(context -> {
                    UcpDiscoveryController discovery = context.getBean(UcpDiscoveryController.class);
                    JsonNode caps = jsonMapper.valueToTree(discovery.getDiscoveryInfo())
                            .path("ucp")
                            .path("capabilities");

                    JsonNode fulfillment = caps.at("/dev.ucp.shopping.fulfillment/0");
                    assertThat(fulfillment.path("spec").asString())
                            .isEqualTo("https://ucp.dev/2026-08-25/specification/shopping/extensions/fulfillment/");
                    assertThat(fulfillment.path("schema").asString())
                            .isEqualTo("https://ucp.dev/2026-08-25/schemas/shopping/fulfillment.json");
                    assertThat(fulfillment.path("extends").asString())
                            .isEqualTo("dev.ucp.shopping.checkout");

                    JsonNode discount = caps.at("/dev.ucp.shopping.discount/0");
                    assertThat(discount.path("spec").asString())
                            .isEqualTo("https://ucp.dev/2026-08-25/specification/shopping/extensions/discount/");
                    assertThat(discount.path("schema").asString())
                            .isEqualTo("https://ucp.dev/2026-08-25/schemas/shopping/discount.json");
                    assertThat(discount.path("extends").isArray()).isTrue();
                    assertThat(discount.path("extends").size()).isEqualTo(2);
                    assertThat(discount.at("/extends/0").asString()).isEqualTo("dev.ucp.shopping.checkout");
                    assertThat(discount.at("/extends/1").asString()).isEqualTo("dev.ucp.shopping.cart");

                    JsonNode consent = caps.at("/dev.ucp.shopping.buyer_consent/0");
                    assertThat(consent.path("spec").asString())
                            .isEqualTo("https://ucp.dev/2026-08-25/specification/shopping/extensions/buyer-consent/");
                    assertThat(consent.path("schema").asString())
                            .isEqualTo("https://ucp.dev/2026-08-25/schemas/shopping/buyer_consent.json");
                    assertThat(consent.path("extends").asString())
                            .isEqualTo("dev.ucp.shopping.checkout");
                });
    }

    @Test
    void extensionsRespectParentCapabilityPresenceAndAskRespectsShoppingFlag() {
        CommerceAdapter commonAskOnlyNoCheckout = new CommerceAdapter() {
            @Override
            public CatalogAdapter getCatalogAdapter() {
                return null;
            }

            @Override
            public CartAdapter getCartAdapter() {
                return new dev.ucomprotocol.spi.mock.MockCommerceAdapter().getCartAdapter();
            }

            @Override
            public OrderAdapter getOrderAdapter() {
                return null;
            }

            @Override
            public CustomerAdapter getCustomerAdapter() {
                return null;
            }

            @Override
            public AskAdapter getAskAdapter() {
                return new AskAdapter() {
                    @Override
                    public AskResponse ask(AskRequest request) {
                        return AskResponse.builder().answer("Store hours: 9am-6pm").build();
                    }

                    @Override
                    public boolean supportsShoppingAsk() {
                        return false;
                    }
                };
            }
        };

        webRunner
                .withBean(CommerceAdapter.class, () -> commonAskOnlyNoCheckout)
                .withPropertyValues(
                        "ucp.extensions.fulfillment-enabled=true",
                        "ucp.extensions.discount-enabled=true",
                        "ucp.extensions.buyer-consent-enabled=true")
                .run(context -> {
                    UcpDiscoveryController discovery = context.getBean(UcpDiscoveryController.class);
                    JsonNode caps = jsonMapper.valueToTree(discovery.getDiscoveryInfo())
                            .path("ucp")
                            .path("capabilities");

                    assertThat(caps.has("dev.ucp.common.ask")).isTrue();
                    assertThat(caps.has("dev.ucp.shopping.ask")).isFalse();
                    assertThat(caps.has("dev.ucp.common.location.search")).isFalse();
                    assertThat(caps.has("dev.ucp.shopping.fulfillment")).isFalse();
                    assertThat(caps.has("dev.ucp.shopping.buyer_consent")).isFalse();
                    assertThat(caps.at("/dev.ucp.shopping.discount/0/extends").asString())
                            .isEqualTo("dev.ucp.shopping.cart");
                });
    }

    @Test
    void ap2AndResilienceDecoratorsPreserveCheckoutExtensionsAndWrapAskAndLocation() {
        AtomicInteger askAttempts = new AtomicInteger();
        CommerceAdapter custom = new dev.ucomprotocol.spi.mock.MockCommerceAdapter() {
            @Override
            public AskAdapter getAskAdapter() {
                return request -> {
                    if (askAttempts.incrementAndGet() < 2) {
                        throw new IllegalStateException("transient ask error");
                    }
                    return AskResponse.builder().answer("Recovered: " + request.getQuery()).build();
                };
            }
        };

        RetryRegistry retryRegistry = RetryRegistry.of(RetryConfig.custom()
                .maxAttempts(3)
                .waitDuration(Duration.ofMillis(1))
                .build());

        webRunner
                .withBean(CommerceAdapter.class, () -> custom)
                .withBean(CircuitBreakerRegistry.class, CircuitBreakerRegistry::ofDefaults)
                .withBean(RetryRegistry.class, () -> retryRegistry)
                .withPropertyValues(
                        "ucp.ap2.enabled=true",
                        "ucp.ap2.allow-embedded-agent-jwk=true")
                .run(context -> {
                    CommerceAdapter adapter = context.getBean(CommerceAdapter.class);
                    assertThat(adapter).isInstanceOf(Ap2CommerceAdapter.class);
                    assertThat(((Ap2CommerceAdapter) adapter).getDelegate())
                            .isInstanceOf(ResilientCommerceAdapter.class);

                    AskResponse askRes = adapter.getAskAdapter().ask("espresso");
                    assertThat(askRes.getAnswer()).isEqualTo("Recovered: espresso");
                    assertThat(askAttempts.get()).isEqualTo(2);

                    List<StoreLocation> locations = adapter.getLocationAdapter().searchLocations("SF");
                    assertThat(locations).hasSize(1);

                    Cart cart = Cart.builder()
                            .id("cart-ext-1")
                            .customerId("cust-1")
                            .currency("USD")
                            .items(List.of(Cart.CartItem.builder()
                                    .id("item-1")
                                    .productId("prod-1")
                                    .name("Espresso Machine")
                                    .quantity(1)
                                    .unitPrice(new BigDecimal("500.00"))
                                    .totalPrice(new BigDecimal("500.00"))
                                    .build()))
                            .totalAmount(new BigDecimal("500.00"))
                            .discounts(DiscountInfo.builder()
                                    .codes(List.of("WELCOME10"))
                                    .totalDiscountAmount(new BigDecimal("50.00"))
                                    .build())
                            .build();

                    Checkout created = adapter.getCheckoutAdapter().createCheckout(cart);
                    assertThat(created.getDiscounts()).isNotNull();
                    assertThat(created.getDiscounts().getCodes()).containsExactly("WELCOME10");

                    Checkout update = Checkout.builder()
                            .totalAmount(new BigDecimal("465.00"))
                            .fulfillment(FulfillmentInfo.builder()
                                    .method(FulfillmentInfo.METHOD_SHIPPING)
                                    .selectedOptionId("ship-express")
                                    .build())
                            .discounts(DiscountInfo.builder()
                                    .codes(List.of("WELCOME10"))
                                    .totalDiscountAmount(new BigDecimal("50.00"))
                                    .build())
                            .buyerConsent(BuyerConsentInfo.builder()
                                    .termsAccepted(true)
                                    .privacyAccepted(true)
                                    .consentedAt(Instant.parse("2026-08-25T12:00:00Z"))
                                    .build())
                            .build();

                    Checkout updated = adapter.getCheckoutAdapter().updateCheckout(created.getId(), update);
                    assertThat(updated.getTotalAmount()).isEqualByComparingTo("465.00");
                    assertThat(updated.getFulfillment().getSelectedOptionId()).isEqualTo("ship-express");
                    assertThat(updated.getDiscounts().getTotalDiscountAmount()).isEqualByComparingTo("50.00");
                    assertThat(updated.getBuyerConsent().getTermsAccepted()).isTrue();
                    assertThat(updated.getAp2().getMerchantAuthorization()).contains("..");

                    Ap2MandateService ap2Service = context.getBean(Ap2MandateService.class);
                    KeyPair agentKp = Ap2MandateService.generateEcKeyPair("ES256");
                    String mandate = ap2Service.mintCheckoutMandate(
                            updated,
                            (ECPrivateKey) agentKp.getPrivate(),
                            (ECPublicKey) agentKp.getPublic(),
                            "ext-agent-1",
                            Duration.ofMinutes(5));

                    Checkout completed = adapter.getCheckoutAdapter().completeCheckout(
                            updated.getId(),
                            Checkout.Ap2Data.builder().checkoutMandate(mandate).build());
                    assertThat(completed.getStatus()).isEqualTo(Checkout.CheckoutStatus.COMPLETED);
                    assertThat(completed.getFulfillment().getSelectedOptionId()).isEqualTo("ship-express");
                    assertThat(completed.getBuyerConsent().getTermsAccepted()).isTrue();
                });
    }

    @Test
    void httpSignaturesAutoConfigurationRegistersServiceAndServletFilterWithTrustedKeys() {
        KeyPair agentEdKp = Ap2MandateService.generateKeyPair("EdDSA");
        JwkKey agentJwk = Ap2MandateService.toPublicJwk(agentEdKp.getPublic(), "agent-sig-ed25519", "EdDSA");

        webRunner
                .withPropertyValues(
                        "ucp.signatures.enabled=true",
                        "ucp.signatures.require-signature=true",
                        "ucp.signatures.max-age-seconds=120",
                        "ucp.signatures.protected-paths[0]=/ucp/v1/",
                        "ucp.signatures.trusted-keys[0].kid=" + agentJwk.kid(),
                        "ucp.signatures.trusted-keys[0].kty=OKP",
                        "ucp.signatures.trusted-keys[0].crv=Ed25519",
                        "ucp.signatures.trusted-keys[0].x=" + agentJwk.x(),
                        "ucp.signatures.trusted-keys[0].alg=EdDSA")
                .run(context -> {
                    assertThat(context).hasSingleBean(HttpMessageSignatureService.class);
                    assertThat(context).hasSingleBean(UcpSignatureVerificationFilter.class);

                    HttpMessageSignatureService sigService = context.getBean(HttpMessageSignatureService.class);
                    UcpSignatureVerificationFilter filter = context.getBean(UcpSignatureVerificationFilter.class);

                    assertThat(sigService.getMaxSignatureAge()).isEqualTo(Duration.ofSeconds(120));
                    assertThat(sigService.getTrustedKey("agent-sig-ed25519")).isPresent();
                    assertThat(filter.isRequireSignature()).isTrue();
                    assertThat(filter.getProtectedPathPrefixes()).containsExactly("/ucp/v1/");

                    byte[] body = "{\"query\":\"kettle\"}".getBytes(StandardCharsets.UTF_8);
                    URI uri = URI.create("https://shop.example.com/ucp/v1/ask");
                    HttpMessageSignatureService.SignedHeaders signed = sigService.signRequest(
                            "POST",
                            uri,
                            Map.of("Content-Type", "application/json"),
                            body,
                            "agent-sig-ed25519",
                            "EdDSA",
                            agentEdKp.getPrivate());

                    Map<String, String> verifyHeaders = new java.util.LinkedHashMap<>(signed.toHeaderMap());
                    verifyHeaders.put("Content-Type", "application/json");
                    HttpMessageSignatureService.VerificationResult verified = sigService.verifyRequest(
                            "POST",
                            uri,
                            verifyHeaders,
                            body);
                    assertThat(verified.keyId()).isEqualTo("agent-sig-ed25519");
                });

        nonWebRunner
                .withPropertyValues("ucp.signatures.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(HttpMessageSignatureService.class);
                    assertThat(context).doesNotHaveBean(UcpSignatureVerificationFilter.class);
                });
    }
}

package dev.ucomprotocol.model;

import dev.ucomprotocol.ap2.JcsCanonicalizer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class ShoppingExtensionsModelTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void fulfillmentInfoSupportsShippingAndPickupBuildersAndRoundTripsWithJackson3() throws Exception {
        FulfillmentInfo shipping = FulfillmentInfo.builder()
                .method(FulfillmentInfo.METHOD_SHIPPING)
                .destination(FulfillmentInfo.DestinationAddress.builder()
                        .id("dest-home-1")
                        .recipientName("Ada Lovelace")
                        .streetLine1("123 Analytical Way")
                        .city("San Francisco")
                        .stateProvince("CA")
                        .postalCode("94107")
                        .country("US")
                        .build())
                .options(List.of(
                        FulfillmentInfo.FulfillmentOption.builder()
                                .id("opt-standard")
                                .label("Standard Shipping")
                                .description("Arrives in 3-5 business days")
                                .amount(new BigDecimal("5.00"))
                                .carrier("UPS")
                                .estimatedWindow("3-5 business days")
                                .earliestFulfillmentTime(Instant.parse("2026-09-01T00:00:00Z"))
                                .latestFulfillmentTime(Instant.parse("2026-09-03T00:00:00Z"))
                                .build(),
                        FulfillmentInfo.FulfillmentOption.builder()
                                .id("opt-express")
                                .label("Express Shipping")
                                .amount(new BigDecimal("15.00"))
                                .estimatedWindow("1-2 business days")
                                .build()))
                .selectedOptionId("opt-standard")
                .instructions("Leave at front porch")
                .trackingNumber("1Z999AA10123456784")
                .trackingUrl("https://carrier.example.com/track/1Z999AA10123456784")
                .build();

        String json = jsonMapper.writeValueAsString(shipping);
        JsonNode tree = jsonMapper.readTree(json);

        // NON_NULL omits unset fields such as locationId and streetLine2
        assertThat(tree.has("locationId")).isFalse();
        assertThat(tree.path("destination").has("streetLine2")).isFalse();
        assertThat(tree.path("method").asString()).isEqualTo("shipping");
        assertThat(tree.path("selectedOptionId").asString()).isEqualTo("opt-standard");
        assertThat(tree.at("/options/0/label").asString()).isEqualTo("Standard Shipping");

        FulfillmentInfo deserialized = jsonMapper.readValue(json, FulfillmentInfo.class);
        assertThat(deserialized).isEqualTo(shipping);

        FulfillmentInfo pickup = FulfillmentInfo.builder()
                .method(FulfillmentInfo.METHOD_PICKUP)
                .locationId("loc-uptown-01")
                .options(List.of(FulfillmentInfo.FulfillmentOption.builder()
                        .id("opt-curbside")
                        .label("Curbside Pickup")
                        .amount(BigDecimal.ZERO)
                        .estimatedWindow("Ready in 2 hours")
                        .build()))
                .selectedOptionId("opt-curbside")
                .build();

        JsonNode pickupTree = jsonMapper.valueToTree(pickup);
        assertThat(pickupTree.path("method").asString()).isEqualTo("pickup");
        assertThat(pickupTree.path("locationId").asString()).isEqualTo("loc-uptown-01");
        assertThat(pickupTree.has("destination")).isFalse();
        assertThat(pickupTree.has("trackingNumber")).isFalse();
    }

    @Test
    void discountInfoSerializesCodesAppliedDiscountsAndAllocationsCleanly() throws Exception {
        DiscountInfo discountInfo = DiscountInfo.builder()
                .codes(List.of("SUMMER20", "FREESHIP"))
                .applied(List.of(
                        DiscountInfo.AppliedDiscount.builder()
                                .code("SUMMER20")
                                .description("Summer Sale 20% Off")
                                .amount(new BigDecimal("29.80"))
                                .type("percentage")
                                .automatic(false)
                                .method(DiscountInfo.METHOD_ACROSS)
                                .priority(1)
                                .allocations(List.of(DiscountInfo.Allocation.builder()
                                        .path("$.items[0]")
                                        .amount(new BigDecimal("29.80"))
                                        .build()))
                                .build(),
                        DiscountInfo.AppliedDiscount.builder()
                                .description("Loyalty Automatic Bonus")
                                .amount(new BigDecimal("5.00"))
                                .type("fixed_amount")
                                .automatic(true)
                                .priority(2)
                                .build()))
                .totalDiscountAmount(new BigDecimal("34.80"))
                .build();

        String json = jsonMapper.writeValueAsString(discountInfo);
        JsonNode tree = jsonMapper.readTree(json);

        assertThat(tree.path("codes").size()).isEqualTo(2);
        assertThat(tree.at("/applied/0/code").asString()).isEqualTo("SUMMER20");
        assertThat(tree.at("/applied/1").has("code")).isFalse();
        assertThat(tree.at("/applied/1/automatic").asBoolean()).isTrue();
        assertThat(tree.at("/applied/0/allocations/0/path").asString()).isEqualTo("$.items[0]");

        DiscountInfo roundTrip = jsonMapper.readValue(json, DiscountInfo.class);
        assertThat(roundTrip).isEqualTo(discountInfo);
    }

    @Test
    void buyerConsentInfoSupportsErgonomicFlagsAndUcpPurposeSegments() throws Exception {
        Instant timestamp = Instant.parse("2026-08-25T18:30:00Z");

        BuyerConsentInfo consent = BuyerConsentInfo.builder()
                .termsAccepted(true)
                .privacyAccepted(true)
                .marketingOptIn(false)
                .smsOptIn(true)
                .consentedAt(timestamp)
                .policyVersion("2026.08")
                .purposes(Map.of(
                        BuyerConsentInfo.PURPOSE_MARKETING,
                        BuyerConsentInfo.ConsentPurpose.builder()
                                .granted(false)
                                .source(BuyerConsentInfo.SOURCE_BUSINESS)
                                .description("Promotional communications")
                                .segments(Map.of(
                                        BuyerConsentInfo.SEGMENT_MARKETING_SMS,
                                        BuyerConsentInfo.ConsentSegment.builder()
                                                .granted(true)
                                                .source(BuyerConsentInfo.SOURCE_PLATFORM)
                                                .description("SMS order and promotional alerts")
                                                .build()))
                                .build()))
                .build();

        String json = jsonMapper.writeValueAsString(consent);
        JsonNode tree = jsonMapper.readTree(json);

        assertThat(tree.path("termsAccepted").asBoolean()).isTrue();
        assertThat(tree.path("marketingOptIn").asBoolean()).isFalse();
        assertThat(tree.path("smsOptIn").asBoolean()).isTrue();
        assertThat(tree.path("consentedAt").asString()).isEqualTo("2026-08-25T18:30:00Z");
        assertThat(tree.path("policyVersion").asString()).isEqualTo("2026.08");

        JsonNode smsSegment = tree.path("purposes")
                .path("dev.ucp.consent.marketing")
                .path("segments")
                .path("dev.ucp.consent.marketing.sms");
        assertThat(smsSegment.path("granted").asBoolean()).isTrue();
        assertThat(smsSegment.path("source").asString()).isEqualTo("platform");

        BuyerConsentInfo roundTrip = jsonMapper.readValue(json, BuyerConsentInfo.class);
        assertThat(roundTrip).isEqualTo(consent);

        // Partial consent omits unset Boolean flags rather than defaulting them to false
        BuyerConsentInfo partial = BuyerConsentInfo.builder()
                .termsAccepted(true)
                .build();
        JsonNode partialTree = jsonMapper.valueToTree(partial);
        assertThat(partialTree.has("termsAccepted")).isTrue();
        assertThat(partialTree.has("smsOptIn")).isFalse();
        assertThat(partialTree.has("marketingOptIn")).isFalse();
    }

    @Test
    void jcsCanonicalizerProducesDeterministicCanonicalBytesForAllExtensionModels() {
        FulfillmentInfo f1 = FulfillmentInfo.builder()
                .method("shipping")
                .selectedOptionId("opt-1")
                .options(List.of(FulfillmentInfo.FulfillmentOption.builder()
                        .id("opt-1")
                        .label("Standard")
                        .amount(new BigDecimal("10.00"))
                        .build()))
                .build();
        FulfillmentInfo f2 = FulfillmentInfo.builder()
                .method("shipping")
                .selectedOptionId("opt-1")
                .options(List.of(FulfillmentInfo.FulfillmentOption.builder()
                        .id("opt-1")
                        .label("Standard")
                        .amount(new BigDecimal("10"))
                        .build()))
                .build();

        String canonF1 = new String(JcsCanonicalizer.canonicalize(jsonMapper.valueToTree(f1)), StandardCharsets.UTF_8);
        String canonF2 = new String(JcsCanonicalizer.canonicalize(jsonMapper.valueToTree(f2)), StandardCharsets.UTF_8);
        assertThat(canonF1)
                .isEqualTo(canonF2)
                .isEqualTo("{\"method\":\"shipping\",\"options\":[{\"amount\":10,\"id\":\"opt-1\",\"label\":\"Standard\"}],\"selectedOptionId\":\"opt-1\"}");

        DiscountInfo d1 = DiscountInfo.builder()
                .codes(List.of("VIP"))
                .totalDiscountAmount(new BigDecimal("12.50"))
                .build();
        String canonD1 = new String(JcsCanonicalizer.canonicalize(jsonMapper.valueToTree(d1)), StandardCharsets.UTF_8);
        assertThat(canonD1).isEqualTo("{\"codes\":[\"VIP\"],\"totalDiscountAmount\":12.5}");

        // Verify map insertion order in BuyerConsentInfo.purposes does not affect JCS output
        Map<String, BuyerConsentInfo.ConsentPurpose> orderA = new LinkedHashMap<>();
        orderA.put(BuyerConsentInfo.PURPOSE_MARKETING, BuyerConsentInfo.ConsentPurpose.builder()
                .granted(true).source("platform").build());
        orderA.put(BuyerConsentInfo.PURPOSE_ANALYTICS, BuyerConsentInfo.ConsentPurpose.builder()
                .granted(false).source("business").build());

        Map<String, BuyerConsentInfo.ConsentPurpose> orderB = new LinkedHashMap<>();
        orderB.put(BuyerConsentInfo.PURPOSE_ANALYTICS, BuyerConsentInfo.ConsentPurpose.builder()
                .granted(false).source("business").build());
        orderB.put(BuyerConsentInfo.PURPOSE_MARKETING, BuyerConsentInfo.ConsentPurpose.builder()
                .granted(true).source("platform").build());

        BuyerConsentInfo cA = BuyerConsentInfo.builder()
                .termsAccepted(true)
                .consentedAt(Instant.parse("2026-08-25T00:00:00Z"))
                .purposes(orderA)
                .build();
        BuyerConsentInfo cB = BuyerConsentInfo.builder()
                .termsAccepted(true)
                .consentedAt(Instant.parse("2026-08-25T00:00:00Z"))
                .purposes(orderB)
                .build();

        byte[] bytesA = JcsCanonicalizer.canonicalize(jsonMapper.valueToTree(cA));
        byte[] bytesB = JcsCanonicalizer.canonicalize(jsonMapper.valueToTree(cB));
        assertThat(bytesA).isEqualTo(bytesB);
    }
}

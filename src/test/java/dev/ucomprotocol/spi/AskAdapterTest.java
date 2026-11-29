package dev.ucomprotocol.spi;

import dev.ucomprotocol.ap2.JcsCanonicalizer;
import dev.ucomprotocol.model.AskRequest;
import dev.ucomprotocol.model.AskResponse;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AskAdapterTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void askRequestSerializesCleanlyAndOmitsNullFields() throws Exception {
        Instant expiresAt = Instant.parse("2026-08-25T18:30:00Z");
        AskRequest request = AskRequest.builder()
                .query("Does this jacket run small, and can sale items be returned?")
                .ids(List.of("gid://business.example/Product/alpine-shell"))
                .productId("alpine-shell")
                .categoryId("outerwear")
                .checkoutId("chk-101")
                .customerId("cust-42")
                .locale("en-US")
                .conversationId("conv-001")
                .conversation(AskRequest.Conversation.builder()
                        .id("conv-001")
                        .expiresAt(expiresAt)
                        .build())
                .context(AskRequest.Context.builder()
                        .addressCountry("US")
                        .addressRegion("CA")
                        .postalCode("94043")
                        .language("en-US")
                        .currency("USD")
                        .intent("winter hiking shell")
                        .eligibility(List.of("com.example.loyalty_gold"))
                        .build())
                .signals(Map.of("dev.ucp.user_agent", "UCP-Agent/1.0"))
                .build();

        String json = jsonMapper.writeValueAsString(request);
        JsonNode tree = jsonMapper.readTree(json);

        assertThat(tree.path("query").asString())
                .isEqualTo("Does this jacket run small, and can sale items be returned?");
        assertThat(tree.at("/ids/0").asString())
                .isEqualTo("gid://business.example/Product/alpine-shell");
        assertThat(tree.at("/conversation/id").asString()).isEqualTo("conv-001");
        assertThat(tree.at("/conversation/expires_at").asString()).isEqualTo("2026-08-25T18:30:00Z");
        assertThat(tree.at("/context/address_country").asString()).isEqualTo("US");
        assertThat(tree.at("/context/postal_code").asString()).isEqualTo("94043");
        assertThat(tree.has("context")).isTrue();
        assertThat(tree.at("/context").has("location")).isFalse();

        AskRequest deserialized = jsonMapper.readValue(json, AskRequest.class);
        assertThat(deserialized).isEqualTo(request);

        String canonical = new String(JcsCanonicalizer.canonicalize(tree), StandardCharsets.UTF_8);
        assertThat(canonical).contains("\"query\":\"Does this jacket run small, and can sale items be returned?\"");
    }

    @Test
    void minimalAskRequestOmitsAllOptionalProperties() throws Exception {
        AskRequest minimal = AskRequest.builder()
                .query("What is your return policy?")
                .build();

        JsonNode tree = jsonMapper.valueToTree(minimal);
        assertThat(tree.size()).isEqualTo(1);
        assertThat(tree.path("query").asString()).isEqualTo("What is your return policy?");
    }

    @Test
    void askResponseSupportsCitationsLinksMessagesFollowUpsAndMetadata() throws Exception {
        AskResponse response = AskResponse.builder()
                .answer("The Alpine Shell runs true to size. Sale items can be returned within 14 days for store credit.")
                .formattedAnswer(AskResponse.AnswerContent.builder()
                        .markdown("The **Alpine Shell** runs true to size. Sale items can be returned within 14 days.")
                        .build())
                .conversationId("conv-001")
                .citations(List.of(AskResponse.Citation.builder()
                        .title("Refund Policy")
                        .url("https://business.example.com/policies/refunds")
                        .type("refund_policy")
                        .snippet("Sale items may be returned within 14 days for store credit.")
                        .build()))
                .links(List.of(
                        AskResponse.Link.builder()
                                .type("product")
                                .url("https://business.example.com/products/alpine-shell")
                                .title("Alpine Shell Jacket")
                                .id("gid://business.example/Product/alpine-shell")
                                .build(),
                        AskResponse.Link.builder()
                                .type("refund_policy")
                                .url("https://business.example.com/policies/refunds")
                                .title("Refund Policy")
                                .build()))
                .messages(List.of(AskResponse.Message.builder()
                        .type("info")
                        .code(AskResponse.OPERATION_NOT_PERFORMED_CODE)
                        .content("No cart operation was performed.")
                        .contentType("plain")
                        .build()))
                .suggestedFollowUps(List.of(
                        "Is the Alpine Shell waterproof?",
                        "What sizes are currently in stock?"))
                .matchedProductIds(List.of("alpine-shell"))
                .confidence(0.96)
                .metadata(Map.of("model", "merchant-kb-v2"))
                .build();

        AskResponse.AnswerContent resolvedContent = response.toAnswerContent();
        assertThat(resolvedContent).isNotNull();
        assertThat(resolvedContent.getPlain()).isEqualTo(response.getAnswer());
        assertThat(resolvedContent.getMarkdown()).contains("**Alpine Shell**");

        String json = jsonMapper.writeValueAsString(response);
        JsonNode tree = jsonMapper.readTree(json);

        assertThat(tree.path("answer").asString()).contains("Alpine Shell runs true to size");
        assertThat(tree.at("/links/0/id").asString()).isEqualTo("gid://business.example/Product/alpine-shell");
        assertThat(tree.at("/links/1").has("id")).isFalse();
        assertThat(tree.at("/messages/0/code").asString()).isEqualTo("operation_not_performed");
        assertThat(tree.at("/messages/0/content_type").asString()).isEqualTo("plain");
        assertThat(tree.at("/suggestedFollowUps/0").asString()).isEqualTo("Is the Alpine Shell waterproof?");
        assertThat(tree.at("/matchedProductIds/0").asString()).isEqualTo("alpine-shell");
        assertThat(tree.path("confidence").asDouble()).isEqualTo(0.96);

        AskResponse roundTrip = jsonMapper.readValue(json, AskResponse.class);
        assertThat(roundTrip).isEqualTo(response);
    }

    @Test
    void askAdapterLambdaDefaultsShoppingAskToTrueAndSupportsQueryOverload() {
        AskAdapter defaultShoppingAdapter = request -> AskResponse.builder()
                .answer("Answered: " + request.getQuery())
                .matchedProductIds(request.getProductId() != null ? List.of(request.getProductId()) : null)
                .build();

        assertThat(defaultShoppingAdapter.supportsShoppingAsk()).isTrue();
        assertThat(AskAdapter.COMMON_ASK_CAPABILITY).isEqualTo("dev.ucp.common.ask");
        assertThat(AskAdapter.SHOPPING_ASK_CAPABILITY).isEqualTo("dev.ucp.shopping.ask");

        AskResponse simpleReply = defaultShoppingAdapter.ask("What are your store hours?");
        assertThat(simpleReply.getAnswer()).isEqualTo("Answered: What are your store hours?");
        assertThat(simpleReply.getMatchedProductIds()).isNull();
        assertThat(simpleReply.toAnswerContent().getPlain()).isEqualTo("Answered: What are your store hours?");

        AskResponse scopedReply = defaultShoppingAdapter.ask(AskRequest.builder()
                .query("Is this machine washable?")
                .productId("prod-77")
                .build());
        assertThat(scopedReply.getMatchedProductIds()).containsExactly("prod-77");
    }

    @Test
    void askAdapterCanDisableShoppingAskAdvertisement() {
        AskAdapter commonOnlyAdapter = new AskAdapter() {
            @Override
            public AskResponse ask(AskRequest request) {
                return AskResponse.builder().answer("General FAQ answer").build();
            }

            @Override
            public boolean supportsShoppingAsk() {
                return false;
            }
        };

        assertThat(commonOnlyAdapter.supportsShoppingAsk()).isFalse();
        assertThat(commonOnlyAdapter.ask("Where are you headquartered?").getAnswer())
                .isEqualTo("General FAQ answer");
    }
}

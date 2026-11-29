package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Represents a natural-language question request in the Universal Commerce Protocol
 * ({@code dev.ucp.common.ask} and shopping vertical Q&amp;A {@code dev.ucp.shopping.ask})
 * for UCP specification version {@code 2026-08-25}.
 * <p>
 * The Ask capability provides read-only natural-language Q&amp;A about a business's
 * catalog products, policies, locations, checkouts, and services without mutating
 * structured commerce resources.
 *
 * @see <a href="https://ucp.dev/2026-08-25/specification/common/ask/">UCP 2026-08-25 Common Ask Specification</a>
 * @see <a href="https://ucp.dev/2026-08-25/schemas/common/ask.json">UCP 2026-08-25 Common Ask Schema</a>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AskRequest {

    /** Required natural-language question asked on behalf of the buyer. */
    private String query;

    /**
     * Optional identifiers grounding the question in specific business resources
     * (e.g., UCP Global IDs such as {@code gid://business.example/Product/alpine-shell},
     * SKUs, handles, or URLs).
     */
    private List<String> ids;

    /** Optional conversation state to continue a multi-turn Q&amp;A session. */
    private Conversation conversation;

    /**
     * Optional provisional buyer and market context signals (locality, language,
     * currency, intent, store location, and eligibility claims).
     */
    private Context context;

    /**
     * Optional platform-observed environment signals (keyed by reverse-domain names
     * such as {@code dev.ucp.buyer_ip} or {@code dev.ucp.user_agent}).
     */
    private Map<String, Object> signals;

    /** Optional product identifier scoping the question to a specific catalog item. */
    private String productId;

    /** Optional category identifier scoping the question to a catalog category. */
    private String categoryId;

    /** Optional checkout identifier scoping the question to an active checkout session. */
    private String checkoutId;

    /** Optional customer identifier for authenticated personalized Q&amp;A. */
    private String customerId;

    /** Optional IETF BCP 47 locale tag preferred for the answer (e.g., {@code en-US}). */
    private String locale;

    /** Optional shorthand conversation identifier for multi-turn continuation. */
    private String conversationId;

    /**
     * Multi-turn conversation token defined in {@code ask.json#/$defs/conversation}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Conversation {

        /** Opaque, business-issued conversation identifier. */
        private String id;

        /** Optional RFC 3339 expiration timestamp after which conversation context may be discarded. */
        @JsonProperty("expires_at")
        private Instant expiresAt;
    }

    /**
     * Provisional buyer and market localization context conforming to
     * {@code schemas/common/types/context.json}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Context {

        /** ISO 3166-1 alpha-2 (or alpha-3) country code (e.g., {@code US}). */
        @JsonProperty("address_country")
        private String addressCountry;

        /** First-level administrative region within the country (e.g., {@code CA}). */
        @JsonProperty("address_region")
        private String addressRegion;

        /** Postal or ZIP code (e.g., {@code 94043}). */
        @JsonProperty("postal_code")
        private String postalCode;

        /** Opaque business location identifier (e.g., preferred store ID). */
        private String location;

        /** Background description of the buyer's shopping intent. */
        private String intent;

        /** Preferred content language as an IETF BCP 47 tag (e.g., {@code en}, {@code fr-CA}). */
        private String language;

        /** Preferred ISO 4217 currency code (e.g., {@code USD}, {@code EUR}). */
        private String currency;

        /** Non-identifying reverse-domain eligibility claims (e.g., {@code com.example.loyalty_gold}). */
        private List<String> eligibility;
    }
}

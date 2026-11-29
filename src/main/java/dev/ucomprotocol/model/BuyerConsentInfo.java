package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.Map;

/**
 * Buyer consent decisions and policy acceptance metadata in the Universal
 * Commerce Protocol ({@code dev.ucp.shopping.buyer_consent}, version
 * {@code 2026-08-25}).
 * <p>
 * Extends {@code dev.ucp.shopping.cart} and {@code dev.ucp.shopping.checkout}
 * with explicit buyer acknowledgments (terms, privacy, marketing, SMS), audit
 * metadata ({@code consentedAt}, {@code policyVersion}), and optional UCP
 * reverse-DNS per-purpose and per-segment consent declarations.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BuyerConsentInfo {

    /** Well-known UCP consent purpose for marketing communications. */
    public static final String PURPOSE_MARKETING = "dev.ucp.consent.marketing";

    /** Well-known UCP consent purpose for analytics and performance measurement. */
    public static final String PURPOSE_ANALYTICS = "dev.ucp.consent.analytics";

    /** Well-known UCP consent purpose for remembering buyer preferences. */
    public static final String PURPOSE_PREFERENCES = "dev.ucp.consent.preferences";

    /** Well-known UCP consent purpose for sale or sharing of personal data. */
    public static final String PURPOSE_SALE_OR_SHARING = "dev.ucp.consent.sale_or_sharing";

    /** Well-known UCP marketing channel segment for email communications. */
    public static final String SEGMENT_MARKETING_EMAIL = "dev.ucp.consent.marketing.email";

    /** Well-known UCP marketing channel segment for SMS text communications. */
    public static final String SEGMENT_MARKETING_SMS = "dev.ucp.consent.marketing.sms";

    /** UCP consent source indicating a business default policy value. */
    public static final String SOURCE_BUSINESS = "business";

    /** UCP consent source indicating an explicit buyer preference captured by the platform. */
    public static final String SOURCE_PLATFORM = "platform";

    /** Whether the buyer has accepted the merchant's terms of service. */
    private Boolean termsAccepted;

    /** Whether the buyer has acknowledged or accepted the merchant's privacy policy. */
    private Boolean privacyAccepted;

    /** Whether the buyer has opted in to promotional marketing communications. */
    private Boolean marketingOptIn;

    /** Whether the buyer has opted in to SMS text communications. */
    private Boolean smsOptIn;

    /** Timestamp when the buyer's consent decisions were captured. */
    private Instant consentedAt;

    /** Version identifier of the merchant terms or privacy policy accepted by the buyer. */
    private String policyVersion;

    /**
     * Optional UCP 2026-08-25 per-purpose consent map keyed by reverse-DNS
     * purpose identifier (for example, {@value #PURPOSE_MARKETING}).
     */
    private Map<String, ConsentPurpose> purposes;

    /**
     * Per-purpose consent state as defined in {@code buyer_consent.json#/$defs/consent_purpose}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ConsentPurpose {
        /** Whether consent has been granted for this purpose. */
        private Boolean granted;

        /** Party asserting {@link #granted} ({@value #SOURCE_BUSINESS} or {@value #SOURCE_PLATFORM}). */
        private String source;

        /** Human-readable description of what the buyer is consenting to. */
        private String description;

        /** Optional channel, vendor, or program refinements keyed by reverse-DNS segment ID. */
        private Map<String, ConsentSegment> segments;
    }

    /**
     * Per-segment consent refinement overriding a parent {@link ConsentPurpose}
     * for a specific scope (for example, {@value #SEGMENT_MARKETING_SMS}).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ConsentSegment {
        /** Whether consent has been granted for this segment scope. */
        private Boolean granted;

        /** Party asserting {@link #granted} ({@value #SOURCE_BUSINESS} or {@value #SOURCE_PLATFORM}). */
        private String source;

        /** Human-readable description of what the buyer is consenting to within this segment. */
        private String description;
    }
}

package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Discount codes and applied promotions for a cart or checkout session in the
 * Universal Commerce Protocol ({@code dev.ucp.shopping.discount}, version
 * {@code 2026-08-25}).
 * <p>
 * Extends {@code dev.ucp.shopping.cart} and {@code dev.ucp.shopping.checkout}
 * with submitted promotional codes, code-based and automatic applied discounts,
 * target allocations, and aggregate discount totals.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DiscountInfo {

    /** UCP allocation method where a discount is applied independently per item. */
    public static final String METHOD_EACH = "each";

    /** UCP allocation method where a discount is split proportionally across eligible items. */
    public static final String METHOD_ACROSS = "across";

    /**
     * Promotional or discount codes submitted for evaluation (case-insensitive).
     */
    private List<String> codes;

    /**
     * Discounts successfully applied to the cart or checkout (both code-based
     * and automatic merchant rules).
     */
    private List<AppliedDiscount> applied;

    /**
     * Total monetary amount discounted across all applied promotions.
     */
    private BigDecimal totalDiscountAmount;

    /**
     * Details of an individual discount applied to a cart or checkout session.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AppliedDiscount {
        /** Promotional code that triggered this discount (omitted for automatic discounts). */
        private String code;

        /** Human-readable discount title or description (for example, {@code Summer Sale 20% Off}). */
        private String description;

        /** Total monetary amount discounted by this promotion. */
        private BigDecimal amount;

        /** Discount classification (for example, {@code percentage}, {@code fixed_amount}, or {@code free_shipping}). */
        private String type;

        /** Whether this discount was applied automatically by merchant rules without a code. */
        private Boolean automatic;

        /** Optional UCP allocation method ({@value #METHOD_EACH} or {@value #METHOD_ACROSS}). */
        private String method;

        /** Optional stacking calculation priority (lower numbers applied first, starting at {@code 1}). */
        private Integer priority;

        /** Optional flag indicating whether this discount requires additional eligibility verification. */
        private Boolean provisional;

        /** Optional reverse-DNS eligibility claim accepted for this discount. */
        private String eligibility;

        /** Optional breakdown of how this discount amount was allocated across targets. */
        private List<Allocation> allocations;
    }

    /**
     * Breakdown of how a discount amount was allocated to a specific target path.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Allocation {
        /** RFC 9535 JSONPath identifying the allocation target (for example, {@code $.items[0]}). */
        private String path;

        /** Monetary amount allocated to this target. */
        private BigDecimal amount;
    }
}

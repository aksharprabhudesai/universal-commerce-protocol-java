package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Fulfillment details for physical goods in the Universal Commerce Protocol
 * ({@code dev.ucp.shopping.fulfillment}, version {@code 2026-08-25}).
 * <p>
 * Supports shipping and store pickup methods, destination addresses or pickup
 * location identifiers, selectable fulfillment options with pricing and
 * estimated windows, buyer delivery instructions, and shipment tracking.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FulfillmentInfo {

    /** Well-known UCP fulfillment method type for carrier delivery. */
    public static final String METHOD_SHIPPING = "shipping";

    /** Well-known UCP fulfillment method type for store or curbside pickup. */
    public static final String METHOD_PICKUP = "pickup";

    /**
     * Selected fulfillment method type (for example, {@value #METHOD_SHIPPING}
     * or {@value #METHOD_PICKUP}).
     */
    private String method;

    /**
     * Shipping destination address when fulfilling via {@value #METHOD_SHIPPING}.
     */
    private DestinationAddress destination;

    /**
     * Business pickup location identifier when fulfilling via {@value #METHOD_PICKUP}
     * (corresponds to UCP {@code selected_destination_id} / {@code business_location}).
     */
    private String locationId;

    /**
     * Available fulfillment options (for example, Standard Shipping, Express,
     * or Curbside Pickup).
     */
    private List<FulfillmentOption> options;

    /**
     * Identifier of the currently selected fulfillment option from {@link #options}.
     */
    private String selectedOptionId;

    /**
     * Special delivery or pickup instructions provided by the buyer.
     */
    private String instructions;

    /**
     * Carrier tracking number once the fulfillment package has been dispatched.
     */
    private String trackingNumber;

    /**
     * URL where the buyer or platform can track fulfillment progress.
     */
    private String trackingUrl;

    /**
     * Postal shipping destination address for physical delivery.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class DestinationAddress {
        /** Optional business-scoped identifier for this shipping destination. */
        private String id;

        /** Full name of the recipient. */
        private String recipientName;

        /** Primary street address line. */
        private String streetLine1;

        /** Optional secondary address line (apartment, suite, unit). */
        private String streetLine2;

        /** City or locality name. */
        private String city;

        /** State, province, or administrative region. */
        private String stateProvince;

        /** Postal or ZIP code. */
        private String postalCode;

        /** ISO 3166-1 alpha-2 country code (for example, {@code US}). */
        private String country;

        /** Contact phone number for delivery notifications. */
        private String phoneNumber;
    }

    /**
     * A selectable fulfillment option with cost and timing estimates
     * (for example, {@code Standard Shipping} or {@code In-Store Pickup}).
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class FulfillmentOption {
        /** Unique identifier for this fulfillment option. */
        private String id;

        /** Short human-readable label distinguishing this option (for example, {@code Standard}). */
        private String label;

        /** Optional supplementary context for the label (for example, {@code Arrives in 3-5 business days}). */
        private String description;

        /** Monetary fee for selecting this fulfillment option. */
        private BigDecimal amount;

        /** Optional shipping carrier name (for example, {@code UPS} or {@code FedEx}). */
        private String carrier;

        /** Human-readable or ISO-formatted estimated delivery or pickup window. */
        private String estimatedWindow;

        /** Optional earliest estimated fulfillment timestamp. */
        private Instant earliestFulfillmentTime;

        /** Optional latest estimated fulfillment timestamp. */
        private Instant latestFulfillmentTime;
    }
}

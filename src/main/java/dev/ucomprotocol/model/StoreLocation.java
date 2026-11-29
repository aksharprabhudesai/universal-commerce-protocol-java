package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Represents a physical business location (such as a retail store, restaurant,
 * warehouse, or pickup locker) in the Universal Commerce Protocol
 * ({@code dev.ucp.common.location.search} and
 * {@code dev.ucp.common.location.lookup}).
 * <p>
 * Models location identity, postal address fields, WGS 84 geographic
 * coordinates, IANA timezone, contact details, regular and exception operating
 * hours schedules, pickup/fulfillment capabilities, UCP reverse-DNS amenities,
 * and extensible attributes.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class StoreLocation {

    /**
     * Stable, opaque, business-scoped location identifier (e.g.,
     * {@code "loc_downtown"}).
     */
    private String id;

    /**
     * Buyer-facing display name of the location (e.g.,
     * {@code "Downtown Flagship Store"}).
     */
    private String name;

    /**
     * Primary street address line (e.g., {@code "100 Market St"}).
     */
    private String streetAddress;

    /**
     * Optional address extension such as suite, floor, or unit number.
     */
    private String extendedAddress;

    /**
     * City or locality name (e.g., {@code "San Francisco"}).
     */
    private String city;

    /**
     * State, province, or administrative region (e.g., {@code "CA"}).
     */
    private String region;

    /**
     * Postal or ZIP code (e.g., {@code "94105"}).
     */
    private String postalCode;

    /**
     * Country code, recommended in ISO 3166-1 alpha-2 format (e.g., {@code "US"}).
     */
    private String country;

    /**
     * WGS 84 latitude in decimal degrees ({@code -90.0} to {@code 90.0}).
     */
    private Double latitude;

    /**
     * WGS 84 longitude in decimal degrees ({@code -180.0} to {@code 180.0}).
     */
    private Double longitude;

    /**
     * IANA Time Zone Database identifier defining this location's canonical
     * local civil-time frame (e.g., {@code "America/Los_Angeles"}).
     */
    private String timezone;

    /**
     * Contact phone number for the location.
     */
    private String phone;

    /**
     * Contact email address for the location.
     */
    private String email;

    /**
     * Regular weekly operating hours interpreted in this location's
     * {@link #timezone}. Multiple entries for the same day represent split shifts.
     */
    private List<OperatingHours> operatingHours;

    /**
     * Date-specific operating-hour exceptions or full closures interpreted in
     * this location's {@link #timezone}.
     */
    private List<ExceptionHours> exceptionHours;

    /**
     * Whether buyer local/in-store pickup is supported at this location.
     */
    private Boolean pickupSupported;

    /**
     * Whether curbside pickup is supported at this location.
     */
    private Boolean curbsidePickupSupported;

    /**
     * Fulfillment modes or capabilities supported by this location (for example,
     * {@code "in_store_pickup"}, {@code "curbside_pickup"},
     * {@code "ship_from_store"}, {@code "local_delivery"}).
     */
    private List<String> fulfillmentCapabilities;

    /**
     * Optional UCP amenities map keyed by reverse-domain amenity identifier
     * (for example, {@code "dev.ucp.amenity.shopping.in_store_pickup"} or
     * {@code "dev.ucp.amenity.parking"}) with buyer-facing descriptions as values.
     */
    private Map<String, String> amenities;

    /**
     * Additional dynamic, business-specific attributes for the location.
     */
    private Map<String, Object> attributes;

    /**
     * Represents a recurring weekly operating interval ({@code daily_hour.json}
     * in UCP {@code 2026-08-25}) interpreted in the containing location's
     * {@link StoreLocation#getTimezone() timezone}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class OperatingHours {

        /**
         * Stable UCP lowercase day-of-week identifier ({@code "monday"},
         * {@code "tuesday"}, {@code "wednesday"}, {@code "thursday"},
         * {@code "friday"}, {@code "saturday"}, or {@code "sunday"}).
         */
        private String day;

        /**
         * Opening local time in 24-hour {@code HH:MM} format (e.g., {@code "09:00"}).
         */
        private String opens;

        /**
         * Closing local time in 24-hour {@code HH:MM} format (e.g., {@code "21:00"}).
         */
        private String closes;
    }

    /**
     * Represents a date-specific operating-hour exception or full closure
     * ({@code exception_hour.json} in UCP {@code 2026-08-25}) interpreted in
     * the containing location's {@link StoreLocation#getTimezone() timezone}.
     * <p>
     * When both {@link #opens} and {@link #closes} are {@code null}, the entry
     * represents a full closure across the inclusive date range.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ExceptionHours {

        /**
         * Optional short human-readable heading naming the exception
         * (e.g., {@code "Holiday hours"} or {@code "Thanksgiving"}).
         */
        private String title;

        /**
         * First inclusive local civil date ({@code YYYY-MM-DD}) to which this
         * exception applies.
         */
        private String validFrom;

        /**
         * Last inclusive local civil date ({@code YYYY-MM-DD}) to which this
         * exception applies.
         */
        private String validThrough;

        /**
         * Optional opening local time in 24-hour {@code HH:MM} format; omitted
         * alongside {@link #closes} for a full-day closure.
         */
        private String opens;

        /**
         * Optional closing local time in 24-hour {@code HH:MM} format; omitted
         * alongside {@link #opens} for a full-day closure.
         */
        private String closes;
    }
}

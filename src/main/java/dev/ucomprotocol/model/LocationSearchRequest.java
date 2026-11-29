package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * Search criteria for discovering physical business locations in the Universal
 * Commerce Protocol ({@code dev.ucp.common.location.search}).
 * <p>
 * Supports free-text natural language queries, locality/address criteria,
 * explicit WGS 84 center-and-radius spatial search, pickup filtering, result
 * pagination limits, and optional UCP {@code 2026-08-25} structured filters
 * (instantaneous open-at check, reverse-DNS amenities, and provisional item
 * availability). All supplied structured filters combine conjunctively
 * ({@code AND}).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class LocationSearchRequest {

    /**
     * Free-text search query for natural language location discovery
     * (e.g., {@code "downtown store"} or {@code "stores near Union Square"}).
     */
    private String query;

    /**
     * City or locality filter (e.g., {@code "San Francisco"}).
     */
    private String city;

    /**
     * Optional state, province, or administrative region filter (e.g., {@code "CA"}).
     */
    private String region;

    /**
     * Postal or ZIP code filter (e.g., {@code "94105"}).
     */
    private String postalCode;

    /**
     * ISO 3166-1 country code filter (e.g., {@code "US"}).
     */
    private String country;

    /**
     * WGS 84 latitude in decimal degrees of the explicit search center point
     * ({@code -90.0} to {@code 90.0}).
     */
    private Double latitude;

    /**
     * WGS 84 longitude in decimal degrees of the explicit search center point
     * ({@code -180.0} to {@code 180.0}).
     */
    private Double longitude;

    /**
     * Inclusive maximum search radius in kilometers around
     * ({@link #latitude}, {@link #longitude}). Corresponds to UCP
     * {@code distance.max} (in meters = {@code radiusKm * 1000}).
     */
    private Double radiusKm;

    /**
     * Maximum number of matching locations to return.
     */
    private Integer limit;

    /**
     * When {@code true}, restricts results to locations that support buyer pickup.
     */
    private Boolean pickupOnly;

    /**
     * Optional RFC 3339 instant ({@code filters.hours.open_at}) at which matching
     * locations must be open when evaluated in each location's authoritative
     * {@code timezone}.
     */
    private Instant openAt;

    /**
     * Optional list of required UCP reverse-DNS amenity identifiers
     * ({@code filters.amenities}, e.g.,
     * {@code "dev.ucp.amenity.shopping.curbside_pickup"}); all entries combine
     * with {@code AND}.
     */
    private List<String> amenities;

    /**
     * Optional list of product or item identifiers ({@code filters.items}) that
     * must currently be available at candidate locations; all entries combine
     * with {@code AND}.
     */
    private List<String> itemIds;
}

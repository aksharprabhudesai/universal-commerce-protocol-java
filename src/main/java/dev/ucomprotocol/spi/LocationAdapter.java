package dev.ucomprotocol.spi;

import dev.ucomprotocol.model.LocationSearchRequest;
import dev.ucomprotocol.model.StoreLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Service Provider Interface (SPI) for Universal Commerce Protocol (UCP)
 * {@code 2026-08-25} Location Search ({@code dev.ucp.common.location.search})
 * and Location Lookup ({@code dev.ucp.common.location.lookup}) capabilities.
 * <p>
 * Implement this interface to expose physical business locations (such as
 * retail stores, restaurants, pickup lockers, or fulfillment centers) for
 * discovery, spatial filtering, operating-hours inspection, and identifier
 * resolution.
 *
 * @see <a href="https://ucp.dev/2026-08-25/specification/common/location/">UCP Location Overview</a>
 * @see <a href="https://ucp.dev/2026-08-25/specification/common/location/search/">UCP Location Search</a>
 * @see <a href="https://ucp.dev/2026-08-25/specification/common/location/lookup/">UCP Location Lookup</a>
 */
public interface LocationAdapter {

    /**
     * Searches for physical business locations matching the supplied search
     * criteria ({@code dev.ucp.common.location.search}).
     * <p>
     * Per UCP {@code 2026-08-25}, all explicit spatial and structured filter
     * criteria in {@code request} combine conjunctively ({@code AND}), and a
     * well-formed search that matches no locations returns an empty list.
     *
     * @param request the location search request criteria (may be empty or
     *                {@code null} for a bounded default browse)
     * @return a list of matching {@link StoreLocation} entries, or an empty list
     *         if none match
     */
    List<StoreLocation> searchLocations(LocationSearchRequest request);

    /**
     * Convenience method that searches for physical business locations using a
     * free-text query string.
     * <p>
     * Delegates to {@link #searchLocations(LocationSearchRequest)} with a
     * {@link LocationSearchRequest} containing {@code query}.
     *
     * @param query the free-text search query
     * @return a list of matching {@link StoreLocation} entries, or an empty list
     *         if none match
     */
    default List<StoreLocation> searchLocations(String query) {
        return searchLocations(LocationSearchRequest.builder()
                .query(query)
                .build());
    }

    /**
     * Retrieves full details for a single location by its canonical or alias
     * identifier ({@code dev.ucp.common.location.lookup}).
     *
     * @param locationId the identifier of the location to look up
     * @return an {@link Optional} containing the resolved {@link StoreLocation}
     *         if found, or {@link Optional#empty()} otherwise
     */
    Optional<StoreLocation> getLocationById(String locationId);

    /**
     * Resolves a batch of location identifiers to distinct {@link StoreLocation}
     * records ({@code dev.ucp.common.location.lookup}).
     * <p>
     * Per UCP {@code 2026-08-25} batch lookup semantics, duplicate request
     * identifiers are deduplicated and multiple aliases resolving to the same
     * canonical {@link StoreLocation#getId() Location.id} are returned at most
     * once. Unresolved identifiers are omitted without failing the batch.
     *
     * @param locationIds list of canonical or alias location identifiers
     * @return unmodifiable list of distinct resolved {@link StoreLocation}
     *         entries
     */
    default List<StoreLocation> getLocationsByIds(List<String> locationIds) {
        if (locationIds == null || locationIds.isEmpty()) {
            return Collections.emptyList();
        }
        Set<String> requestedDistinct = new LinkedHashSet<>();
        for (String id : locationIds) {
            if (id != null && !id.isBlank()) {
                requestedDistinct.add(id);
            }
        }
        List<StoreLocation> results = new ArrayList<>();
        Set<String> seenCanonicalIds = new LinkedHashSet<>();
        for (String reqId : requestedDistinct) {
            getLocationById(reqId).ifPresent(loc -> {
                String canonicalId = loc.getId() != null ? loc.getId() : reqId;
                if (seenCanonicalIds.add(canonicalId)) {
                    results.add(loc);
                }
            });
        }
        return Collections.unmodifiableList(results);
    }
}

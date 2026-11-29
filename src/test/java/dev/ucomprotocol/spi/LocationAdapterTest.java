package dev.ucomprotocol.spi;

import dev.ucomprotocol.model.LocationSearchRequest;
import dev.ucomprotocol.model.StoreLocation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class LocationAdapterTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private StoreLocation downtownStore;
    private StoreLocation somaWarehouse;
    private LocationAdapter locationAdapter;

    @BeforeEach
    void setUp() {
        downtownStore = StoreLocation.builder()
                .id("loc_sf_downtown")
                .name("Downtown Flagship Store")
                .streetAddress("100 Market St")
                .extendedAddress("Suite 100")
                .city("San Francisco")
                .region("CA")
                .postalCode("94105")
                .country("US")
                .latitude(37.7936)
                .longitude(-122.3958)
                .timezone("America/Los_Angeles")
                .phone("+1-415-555-0100")
                .email("downtown@shop.example.com")
                .operatingHours(List.of(
                        StoreLocation.OperatingHours.builder()
                                .day("monday")
                                .opens("09:00")
                                .closes("21:00")
                                .build(),
                        StoreLocation.OperatingHours.builder()
                                .day("saturday")
                                .opens("10:00")
                                .closes("20:00")
                                .build()))
                .exceptionHours(List.of(
                        StoreLocation.ExceptionHours.builder()
                                .title("Holiday Eve")
                                .validFrom("2026-12-24")
                                .validThrough("2026-12-24")
                                .opens("10:00")
                                .closes("16:00")
                                .build(),
                        StoreLocation.ExceptionHours.builder()
                                .title("Holiday Closure")
                                .validFrom("2026-12-25")
                                .validThrough("2026-12-25")
                                .build()))
                .pickupSupported(true)
                .curbsidePickupSupported(true)
                .fulfillmentCapabilities(List.of("in_store_pickup", "curbside_pickup", "ship_from_store"))
                .amenities(Map.of(
                        "dev.ucp.amenity.shopping.in_store_pickup", "In-store pickup",
                        "dev.ucp.amenity.shopping.curbside_pickup", "Curbside pickup",
                        "dev.ucp.amenity.wi_fi", "Free customer Wi-Fi"))
                .attributes(Map.of("floorCount", 2, "wheelchairAccessible", true))
                .build();

        somaWarehouse = StoreLocation.builder()
                .id("loc_sf_warehouse")
                .name("SoMa Fulfillment Hub")
                .streetAddress("850 Bryant St")
                .city("San Francisco")
                .region("CA")
                .postalCode("94103")
                .country("US")
                .latitude(37.7753)
                .longitude(-122.4039)
                .timezone("America/Los_Angeles")
                .pickupSupported(false)
                .curbsidePickupSupported(false)
                .fulfillmentCapabilities(List.of("local_delivery", "ship_from_store"))
                .build();

        List<StoreLocation> catalog = List.of(downtownStore, somaWarehouse);

        locationAdapter = new LocationAdapter() {
            @Override
            public List<StoreLocation> searchLocations(LocationSearchRequest request) {
                if (request == null) {
                    return catalog;
                }
                return catalog.stream()
                        .filter(loc -> {
                            if (request.getQuery() != null && !request.getQuery().isBlank()) {
                                String q = request.getQuery().toLowerCase(Locale.ROOT);
                                boolean matchesName = loc.getName() != null
                                        && loc.getName().toLowerCase(Locale.ROOT).contains(q);
                                boolean matchesCity = loc.getCity() != null
                                        && loc.getCity().toLowerCase(Locale.ROOT).contains(q);
                                if (!matchesName && !matchesCity) {
                                    return false;
                                }
                            }
                            if (request.getCity() != null
                                    && !request.getCity().equalsIgnoreCase(loc.getCity())) {
                                return false;
                            }
                            if (request.getPostalCode() != null
                                    && !request.getPostalCode().equalsIgnoreCase(loc.getPostalCode())) {
                                return false;
                            }
                            if (request.getCountry() != null
                                    && !request.getCountry().equalsIgnoreCase(loc.getCountry())) {
                                return false;
                            }
                            if (Boolean.TRUE.equals(request.getPickupOnly())
                                    && !Boolean.TRUE.equals(loc.getPickupSupported())) {
                                return false;
                            }
                            if (request.getLatitude() != null
                                    && request.getLongitude() != null
                                    && request.getRadiusKm() != null) {
                                double distKm = haversineKm(
                                        request.getLatitude(),
                                        request.getLongitude(),
                                        loc.getLatitude(),
                                        loc.getLongitude());
                                if (distKm > request.getRadiusKm()) {
                                    return false;
                                }
                            }
                            if (request.getAmenities() != null && !request.getAmenities().isEmpty()) {
                                if (loc.getAmenities() == null
                                        || !loc.getAmenities().keySet().containsAll(request.getAmenities())) {
                                    return false;
                                }
                            }
                            return true;
                        })
                        .limit(request.getLimit() != null && request.getLimit() > 0
                                ? request.getLimit()
                                : Long.MAX_VALUE)
                        .toList();
            }

            @Override
            public Optional<StoreLocation> getLocationById(String locationId) {
                if ("downtown-alias".equals(locationId)) {
                    return Optional.of(downtownStore);
                }
                return catalog.stream()
                        .filter(loc -> loc.getId().equals(locationId))
                        .findFirst();
            }
        };
    }

    @Test
    void storeLocationSerializesAndDeserializesCleanlyWithJackson3() throws Exception {
        String json = jsonMapper.writeValueAsString(downtownStore);
        JsonNode node = jsonMapper.readTree(json);

        assertThat(node.path("id").asString()).isEqualTo("loc_sf_downtown");
        assertThat(node.path("name").asString()).isEqualTo("Downtown Flagship Store");
        assertThat(node.path("streetAddress").asString()).isEqualTo("100 Market St");
        assertThat(node.path("city").asString()).isEqualTo("San Francisco");
        assertThat(node.path("postalCode").asString()).isEqualTo("94105");
        assertThat(node.path("country").asString()).isEqualTo("US");
        assertThat(node.path("latitude").asDouble()).isEqualTo(37.7936);
        assertThat(node.path("longitude").asDouble()).isEqualTo(-122.3958);
        assertThat(node.path("timezone").asString()).isEqualTo("America/Los_Angeles");
        assertThat(node.path("pickupSupported").asBoolean()).isTrue();
        assertThat(node.path("operatingHours")).hasSize(2);
        assertThat(node.path("exceptionHours")).hasSize(2);
        // Full closure exception entry omits null opens and closes via @JsonInclude(NON_NULL)
        JsonNode fullClosure = node.path("exceptionHours").get(1);
        assertThat(fullClosure.path("title").asString()).isEqualTo("Holiday Closure");
        assertThat(fullClosure.has("opens")).isFalse();
        assertThat(fullClosure.has("closes")).isFalse();

        StoreLocation deserialized = jsonMapper.readValue(json, StoreLocation.class);
        assertThat(deserialized).isEqualTo(downtownStore);
    }

    @Test
    void minimalStoreLocationOmitsNullFieldsInJson() throws Exception {
        StoreLocation minimal = StoreLocation.builder()
                .id("loc_minimal")
                .name("Pop-Up Kiosk")
                .build();

        JsonNode node = jsonMapper.valueToTree(minimal);
        assertThat(node.path("id").asString()).isEqualTo("loc_minimal");
        assertThat(node.path("name").asString()).isEqualTo("Pop-Up Kiosk");
        assertThat(node.has("streetAddress")).isFalse();
        assertThat(node.has("latitude")).isFalse();
        assertThat(node.has("operatingHours")).isFalse();
        assertThat(node.has("attributes")).isFalse();
    }

    @Test
    void locationSearchRequestSerializesAndRoundTripsCleanly() throws Exception {
        Instant openInstant = Instant.parse("2026-08-25T18:30:00Z");
        LocationSearchRequest request = LocationSearchRequest.builder()
                .query("flagship")
                .city("San Francisco")
                .region("CA")
                .postalCode("94105")
                .country("US")
                .latitude(37.7900)
                .longitude(-122.4000)
                .radiusKm(5.0)
                .limit(10)
                .pickupOnly(true)
                .openAt(openInstant)
                .amenities(List.of("dev.ucp.amenity.shopping.curbside_pickup"))
                .itemIds(List.of("sku-espresso-machine"))
                .build();

        String json = jsonMapper.writeValueAsString(request);
        JsonNode node = jsonMapper.readTree(json);
        assertThat(node.path("query").asString()).isEqualTo("flagship");
        assertThat(node.path("radiusKm").asDouble()).isEqualTo(5.0);
        assertThat(node.path("limit").asInt()).isEqualTo(10);
        assertThat(node.path("pickupOnly").asBoolean()).isTrue();

        LocationSearchRequest roundTripped = jsonMapper.readValue(json, LocationSearchRequest.class);
        assertThat(roundTripped).isEqualTo(request);

        LocationSearchRequest queryOnly = new LocationSearchRequest();
        queryOnly.setQuery("downtown");
        JsonNode sparseNode = jsonMapper.valueToTree(queryOnly);
        assertThat(sparseNode.has("query")).isTrue();
        assertThat(sparseNode.has("city")).isFalse();
        assertThat(sparseNode.has("radiusKm")).isFalse();
    }

    @Test
    void searchLocationsSupportsQueryPickupSpatialRadiusAmenitiesAndLimit() {
        // Convenience String query overload delegates to searchLocations(LocationSearchRequest)
        List<StoreLocation> byQuery = locationAdapter.searchLocations("Flagship");
        assertThat(byQuery).containsExactly(downtownStore);

        // Pickup-only filter excludes warehouse
        List<StoreLocation> pickupStores = locationAdapter.searchLocations(
                LocationSearchRequest.builder()
                        .city("San Francisco")
                        .pickupOnly(true)
                        .build());
        assertThat(pickupStores).containsExactly(downtownStore);

        // Tight 1.0 km radius around Ferry Building (37.7955, -122.3937) matches Downtown (~0.28 km) but not SoMa (~2.4 km)
        List<StoreLocation> withinOneKm = locationAdapter.searchLocations(
                LocationSearchRequest.builder()
                        .latitude(37.7955)
                        .longitude(-122.3937)
                        .radiusKm(1.0)
                        .build());
        assertThat(withinOneKm).containsExactly(downtownStore);

        // Amenity filter
        List<StoreLocation> withWifi = locationAdapter.searchLocations(
                LocationSearchRequest.builder()
                        .amenities(List.of("dev.ucp.amenity.wi_fi"))
                        .build());
        assertThat(withWifi).containsExactly(downtownStore);

        // Limit caps result size
        List<StoreLocation> limited = locationAdapter.searchLocations(
                LocationSearchRequest.builder()
                        .country("US")
                        .limit(1)
                        .build());
        assertThat(limited).hasSize(1);
    }

    @Test
    void getLocationByIdAndBatchLookupHandleAliasesDuplicatesAndUnknownIds() {
        assertThat(locationAdapter.getLocationById("loc_sf_downtown")).contains(downtownStore);
        assertThat(locationAdapter.getLocationById("loc_unknown")).isEmpty();

        // Batch lookup deduplicates duplicate IDs, collapses aliases resolving to same canonical ID, and omits unknown IDs
        List<StoreLocation> batch = locationAdapter.getLocationsByIds(
                List.of("loc_sf_downtown", "downtown-alias", "loc_sf_downtown", "unknown_id", "loc_sf_warehouse"));
        assertThat(batch).containsExactly(downtownStore, somaWarehouse);
        assertThat(locationAdapter.getLocationsByIds(List.of())).isEmpty();
    }

    private static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}

package dev.ucomprotocol.spi.mock;

import dev.ucomprotocol.model.AskRequest;
import dev.ucomprotocol.model.AskResponse;
import dev.ucomprotocol.model.Cart;
import dev.ucomprotocol.model.Checkout;
import dev.ucomprotocol.model.Customer;
import dev.ucomprotocol.model.LocationSearchRequest;
import dev.ucomprotocol.model.Order;
import dev.ucomprotocol.model.Product;
import dev.ucomprotocol.model.StoreLocation;
import dev.ucomprotocol.spi.AskAdapter;
import dev.ucomprotocol.spi.CartAdapter;
import dev.ucomprotocol.spi.CatalogAdapter;
import dev.ucomprotocol.spi.CheckoutAdapter;
import dev.ucomprotocol.spi.CommerceAdapter;
import dev.ucomprotocol.spi.CustomerAdapter;
import dev.ucomprotocol.spi.LocationAdapter;
import dev.ucomprotocol.spi.OrderAdapter;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Default in-memory mock implementation of {@link CommerceAdapter} for local
 * development and testing.
 */
public class MockCommerceAdapter implements CommerceAdapter {

    private final CatalogAdapter catalogAdapter = new CatalogAdapter() {
        @Override
        public Optional<Product> getProductById(String id) {
            return Optional.of(Product.builder()
                    .id(id)
                    .name("Mock Product")
                    .price(BigDecimal.TEN)
                    .currency("USD")
                    .build());
        }

        @Override
        public List<Product> searchProducts(String query) {
            return Collections.emptyList();
        }

        @Override
        public List<Product> getProductsByCategory(String categoryId) {
            return Collections.emptyList();
        }
    };

    private final CartAdapter cartAdapter = new CartAdapter() {
        @Override
        public Cart getCart(String cartId) {
            return Cart.builder().id(cartId).build();
        }

        @Override
        public Cart createCart(String customerId) {
            return Cart.builder().id("mock-cart-" + System.currentTimeMillis()).customerId(customerId).build();
        }

        @Override
        public Cart addToCart(String cartId, String productId, int quantity) {
            return Cart.builder().id(cartId).build();
        }

        @Override
        public Cart removeFromCart(String cartId, String itemId) {
            return Cart.builder().id(cartId).build();
        }

        @Override
        public Cart updateItemQuantity(String cartId, String itemId, int quantity) {
            return Cart.builder().id(cartId).build();
        }
    };

    private final Map<String, Checkout> checkouts = new ConcurrentHashMap<>();

    private final CheckoutAdapter checkoutAdapter = new CheckoutAdapter() {
        @Override
        public Checkout createCheckout(Cart cart) {
            Checkout created = Checkout.builder()
                    .id("mock-checkout-" + System.nanoTime())
                    .customerId(cart != null ? cart.getCustomerId() : null)
                    .currency(cart != null && cart.getCurrency() != null ? cart.getCurrency() : "USD")
                    .items(cart != null && cart.getItems() != null ? cart.getItems() : Collections.emptyList())
                    .totalAmount(cart != null ? cart.getTotalAmount() : BigDecimal.ZERO)
                    .discounts(cart != null ? cart.getDiscounts() : null)
                    .status(Checkout.CheckoutStatus.READY_FOR_COMPLETE)
                    .build();
            checkouts.put(created.getId(), created);
            return created;
        }

        @Override
        public Optional<Checkout> getCheckout(String checkoutId) {
            Checkout existing = checkouts.get(checkoutId);
            if (existing != null) {
                return Optional.of(existing);
            }
            return Optional.of(Checkout.builder()
                    .id(checkoutId)
                    .currency("USD")
                    .status(Checkout.CheckoutStatus.READY_FOR_COMPLETE)
                    .build());
        }

        @Override
        public Checkout updateCheckout(String checkoutId, Checkout checkout) {
            Checkout existing = checkouts.get(checkoutId);
            Checkout updated = Checkout.builder()
                    .id(checkoutId)
                    .customerId(checkout != null && checkout.getCustomerId() != null
                            ? checkout.getCustomerId()
                            : (existing != null ? existing.getCustomerId() : null))
                    .currency(checkout != null && checkout.getCurrency() != null
                            ? checkout.getCurrency()
                            : (existing != null ? existing.getCurrency() : "USD"))
                    .items(checkout != null && checkout.getItems() != null && !checkout.getItems().isEmpty()
                            ? checkout.getItems()
                            : (existing != null ? existing.getItems() : Collections.emptyList()))
                    .totalAmount(checkout != null && checkout.getTotalAmount() != null
                            ? checkout.getTotalAmount()
                            : (existing != null ? existing.getTotalAmount() : BigDecimal.ZERO))
                    .fulfillment(checkout != null && checkout.getFulfillment() != null
                            ? checkout.getFulfillment()
                            : (existing != null ? existing.getFulfillment() : null))
                    .discounts(checkout != null && checkout.getDiscounts() != null
                            ? checkout.getDiscounts()
                            : (existing != null ? existing.getDiscounts() : null))
                    .buyerConsent(checkout != null && checkout.getBuyerConsent() != null
                            ? checkout.getBuyerConsent()
                            : (existing != null ? existing.getBuyerConsent() : null))
                    .status(checkout != null && checkout.getStatus() != null
                            ? checkout.getStatus()
                            : Checkout.CheckoutStatus.READY_FOR_COMPLETE)
                    .build();
            checkouts.put(checkoutId, updated);
            return updated;
        }

        @Override
        public Checkout completeCheckout(String checkoutId) {
            Checkout existing = checkouts.get(checkoutId);
            Checkout completed = Checkout.builder()
                    .id(checkoutId)
                    .customerId(existing != null ? existing.getCustomerId() : null)
                    .currency(existing != null ? existing.getCurrency() : "USD")
                    .items(existing != null ? existing.getItems() : Collections.emptyList())
                    .totalAmount(existing != null ? existing.getTotalAmount() : null)
                    .fulfillment(existing != null ? existing.getFulfillment() : null)
                    .discounts(existing != null ? existing.getDiscounts() : null)
                    .buyerConsent(existing != null ? existing.getBuyerConsent() : null)
                    .status(Checkout.CheckoutStatus.COMPLETED)
                    .orderId("mock-order-" + checkoutId)
                    .build();
            checkouts.put(checkoutId, completed);
            return completed;
        }

        @Override
        public Checkout cancelCheckout(String checkoutId) {
            Checkout existing = checkouts.get(checkoutId);
            Checkout canceled = Checkout.builder()
                    .id(checkoutId)
                    .customerId(existing != null ? existing.getCustomerId() : null)
                    .currency(existing != null ? existing.getCurrency() : "USD")
                    .items(existing != null ? existing.getItems() : Collections.emptyList())
                    .totalAmount(existing != null ? existing.getTotalAmount() : null)
                    .fulfillment(existing != null ? existing.getFulfillment() : null)
                    .discounts(existing != null ? existing.getDiscounts() : null)
                    .buyerConsent(existing != null ? existing.getBuyerConsent() : null)
                    .status(Checkout.CheckoutStatus.CANCELED)
                    .build();
            checkouts.put(checkoutId, canceled);
            return canceled;
        }
    };

    private final OrderAdapter orderAdapter = new OrderAdapter() {
        @Override
        public Order createOrder(String cartId) {
            return Order.builder().id("mock-order").build();
        }

        @Override
        public Order getOrder(String orderId) {
            return Order.builder().id(orderId).build();
        }

        @Override
        public List<Order> getOrdersByCustomer(String customerId) {
            return Collections.emptyList();
        }

        @Override
        public Order cancelOrder(String orderId) {
            return Order.builder().id(orderId).status(Order.OrderStatus.CANCELLED).build();
        }
    };

    private final CustomerAdapter customerAdapter = new CustomerAdapter() {
        @Override
        public Optional<Customer> getCustomer(String id) {
            return Optional.of(Customer.builder().id(id).firstName("Mock").lastName("User").build());
        }

        @Override
        public Customer createCustomer(Customer customer) {
            return customer;
        }

        @Override
        public Customer updateCustomer(String id, Customer customer) {
            return customer;
        }
    };

    private final AskAdapter askAdapter = request -> {
        String query = request != null && request.getQuery() != null ? request.getQuery() : "";
        return AskResponse.builder()
                .answer("Mock merchant response for query: " + query)
                .confidence(1.0)
                .build();
    };

    private static final StoreLocation MOCK_LOCATION = StoreLocation.builder()
            .id("mock-location-1")
            .name("Mock Flagship Store")
            .streetAddress("100 Market St")
            .city("San Francisco")
            .region("CA")
            .postalCode("94105")
            .country("US")
            .latitude(37.7936)
            .longitude(-122.3958)
            .timezone("America/Los_Angeles")
            .pickupSupported(true)
            .build();

    private final LocationAdapter locationAdapter = new LocationAdapter() {
        @Override
        public List<StoreLocation> searchLocations(LocationSearchRequest request) {
            return List.of(MOCK_LOCATION);
        }

        @Override
        public Optional<StoreLocation> getLocationById(String locationId) {
            if (locationId == null || locationId.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(StoreLocation.builder()
                    .id(locationId)
                    .name(MOCK_LOCATION.getName())
                    .streetAddress(MOCK_LOCATION.getStreetAddress())
                    .city(MOCK_LOCATION.getCity())
                    .region(MOCK_LOCATION.getRegion())
                    .postalCode(MOCK_LOCATION.getPostalCode())
                    .country(MOCK_LOCATION.getCountry())
                    .latitude(MOCK_LOCATION.getLatitude())
                    .longitude(MOCK_LOCATION.getLongitude())
                    .timezone(MOCK_LOCATION.getTimezone())
                    .pickupSupported(MOCK_LOCATION.getPickupSupported())
                    .build());
        }
    };

    @Override
    public CatalogAdapter getCatalogAdapter() {
        return catalogAdapter;
    }

    @Override
    public CartAdapter getCartAdapter() {
        return cartAdapter;
    }

    @Override
    public CheckoutAdapter getCheckoutAdapter() {
        return checkoutAdapter;
    }

    @Override
    public OrderAdapter getOrderAdapter() {
        return orderAdapter;
    }

    @Override
    public CustomerAdapter getCustomerAdapter() {
        return customerAdapter;
    }

    @Override
    public AskAdapter getAskAdapter() {
        return askAdapter;
    }

    @Override
    public LocationAdapter getLocationAdapter() {
        return locationAdapter;
    }
}

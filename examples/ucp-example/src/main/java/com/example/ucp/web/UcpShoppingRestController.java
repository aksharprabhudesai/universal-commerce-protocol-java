package com.example.ucp.web;

import com.example.ucp.ap2.DemoAp2WalletService;
import com.example.ucp.security.DemoHttpSignatureService;
import dev.ucomprotocol.ap2.Ap2MandateException;
import dev.ucomprotocol.ap2.JwkKey;
import dev.ucomprotocol.model.AskRequest;
import dev.ucomprotocol.model.AskResponse;
import dev.ucomprotocol.model.BuyerConsentInfo;
import dev.ucomprotocol.model.Cart;
import dev.ucomprotocol.model.Checkout;
import dev.ucomprotocol.model.Customer;
import dev.ucomprotocol.model.DiscountInfo;
import dev.ucomprotocol.model.FulfillmentInfo;
import dev.ucomprotocol.model.LocationSearchRequest;
import dev.ucomprotocol.model.Order;
import dev.ucomprotocol.model.Product;
import dev.ucomprotocol.model.StoreLocation;
import dev.ucomprotocol.spi.CommerceAdapter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * REST transport binding ({@code /ucp/v1}) exposing all UCP 2026-08-25
 * capabilities (catalog, cart, checkout + extensions, ask, locations, orders,
 * identity linking, AP2 mandates, and RFC 9421 demo signing) backed by the
 * configured {@link CommerceAdapter}.
 */
@RestController
@RequestMapping("/ucp/v1")
public class UcpShoppingRestController {

    private final CommerceAdapter commerceAdapter;
    private final DemoAp2WalletService demoWalletService;
    private final DemoHttpSignatureService demoSignatureService;

    public UcpShoppingRestController(
            CommerceAdapter commerceAdapter,
            ObjectProvider<DemoAp2WalletService> demoWalletProvider,
            ObjectProvider<DemoHttpSignatureService> demoSignatureProvider) {
        this.commerceAdapter = commerceAdapter;
        this.demoWalletService = demoWalletProvider.getIfAvailable();
        this.demoSignatureService = demoSignatureProvider.getIfAvailable();
    }

    // --- Ask (dev.ucp.common.ask & dev.ucp.shopping.ask) ---

    @PostMapping("/ask")
    public AskResponse askMerchant(@RequestBody AskRequest request) {
        if (commerceAdapter.getAskAdapter() == null) {
            throw new IllegalStateException("Ask capability is not enabled on this adapter");
        }
        if (request == null || request.getQuery() == null || request.getQuery().isBlank()) {
            throw new IllegalArgumentException("query is required");
        }
        return commerceAdapter.getAskAdapter().ask(request);
    }

    @GetMapping("/ask")
    public AskResponse askMerchantGet(
            @RequestParam(name = "q") String query,
            @RequestParam(name = "productId", required = false) String productId,
            @RequestParam(name = "conversationId", required = false) String conversationId) {
        if (commerceAdapter.getAskAdapter() == null) {
            throw new IllegalStateException("Ask capability is not enabled on this adapter");
        }
        return commerceAdapter.getAskAdapter().ask(AskRequest.builder()
                .query(query)
                .productId(productId)
                .conversationId(conversationId)
                .build());
    }

    // --- Locations (dev.ucp.common.location.search & dev.ucp.common.location.lookup) ---

    @GetMapping("/locations")
    public Map<String, Object> searchLocationsGet(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "city", required = false) String city,
            @RequestParam(name = "region", required = false) String region,
            @RequestParam(name = "postalCode", required = false) String postalCode,
            @RequestParam(name = "country", required = false) String country,
            @RequestParam(name = "lat", required = false) Double latitude,
            @RequestParam(name = "lon", required = false) Double longitude,
            @RequestParam(name = "radiusKm", required = false) Double radiusKm,
            @RequestParam(name = "pickupOnly", required = false) Boolean pickupOnly,
            @RequestParam(name = "limit", required = false) Integer limit) {
        if (commerceAdapter.getLocationAdapter() == null) {
            throw new IllegalStateException("Location capability is not enabled on this adapter");
        }
        List<StoreLocation> matches = commerceAdapter.getLocationAdapter().searchLocations(
                LocationSearchRequest.builder()
                        .query(query)
                        .city(city)
                        .region(region)
                        .postalCode(postalCode)
                        .country(country)
                        .latitude(latitude)
                        .longitude(longitude)
                        .radiusKm(radiusKm)
                        .pickupOnly(pickupOnly)
                        .limit(limit)
                        .build());
        return Map.of("items", matches, "count", matches.size());
    }

    @PostMapping("/locations/search")
    public Map<String, Object> searchLocationsPost(@RequestBody(required = false) LocationSearchRequest request) {
        if (commerceAdapter.getLocationAdapter() == null) {
            throw new IllegalStateException("Location capability is not enabled on this adapter");
        }
        List<StoreLocation> matches = commerceAdapter.getLocationAdapter().searchLocations(request);
        return Map.of("items", matches, "count", matches.size());
    }

    @GetMapping("/locations/{id}")
    public StoreLocation getLocation(@PathVariable String id) {
        if (commerceAdapter.getLocationAdapter() == null) {
            throw new IllegalStateException("Location capability is not enabled on this adapter");
        }
        return commerceAdapter.getLocationAdapter()
                .getLocationById(id)
                .orElseThrow(() -> new NoSuchElementException("Location not found: " + id));
    }

    @PostMapping("/locations/lookup")
    public Map<String, Object> lookupLocations(@RequestBody LocationLookupRequest request) {
        if (commerceAdapter.getLocationAdapter() == null) {
            throw new IllegalStateException("Location capability is not enabled on this adapter");
        }
        List<String> ids = new ArrayList<>();
        if (request != null) {
            if (request.id() != null && !request.id().isBlank()) {
                ids.add(request.id());
            }
            if (request.ids() != null) {
                ids.addAll(request.ids());
            }
        }
        List<StoreLocation> matches = commerceAdapter.getLocationAdapter().getLocationsByIds(ids);
        return Map.of("items", matches, "count", matches.size());
    }

    // --- Catalog (dev.ucp.shopping.catalog.search & lookup) ---

    @GetMapping("/catalog/products")
    public Map<String, Object> listOrSearchProducts(
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "category", required = false) String category) {
        List<Product> results = (category != null && !category.isBlank())
                ? commerceAdapter.getCatalogAdapter().getProductsByCategory(category)
                : commerceAdapter.getCatalogAdapter().searchProducts(query);
        return Map.of("items", results, "count", results.size());
    }

    @GetMapping("/catalog/products/{id}")
    public Product getProduct(@PathVariable String id) {
        return commerceAdapter.getCatalogAdapter()
                .getProductById(id)
                .orElseThrow(() -> new NoSuchElementException("Product not found: " + id));
    }

    @PostMapping("/catalog/search")
    public Map<String, Object> searchCatalog(@RequestBody(required = false) CatalogSearchRequest request) {
        String query = request != null ? request.query() : null;
        String category = request != null ? request.category() : null;
        List<Product> results = (category != null && !category.isBlank())
                ? commerceAdapter.getCatalogAdapter().getProductsByCategory(category)
                : commerceAdapter.getCatalogAdapter().searchProducts(query);
        return Map.of("items", results, "count", results.size());
    }

    @PostMapping({ "/catalog/lookup", "/catalog/product" })
    public Map<String, Object> lookupCatalog(@RequestBody CatalogLookupRequest request) {
        List<Product> matches = new ArrayList<>();
        if (request.id() != null && !request.id().isBlank()) {
            commerceAdapter.getCatalogAdapter().getProductById(request.id()).ifPresent(matches::add);
        }
        if (request.ids() != null) {
            for (String id : request.ids()) {
                commerceAdapter.getCatalogAdapter().getProductById(id).ifPresent(matches::add);
            }
        }
        return Map.of("items", matches, "count", matches.size());
    }

    // --- Cart (dev.ucp.shopping.cart) ---

    @PostMapping("/carts")
    public ResponseEntity<Cart> createCart(@RequestBody(required = false) CreateCartRequest request) {
        String customerId = request != null ? request.customerId() : null;
        Cart cart = commerceAdapter.getCartAdapter().createCart(customerId);
        if (request != null && request.items() != null) {
            for (LineItemInput item : request.items()) {
                cart = commerceAdapter.getCartAdapter().addToCart(
                        cart.getId(), item.productId(), item.quantity() != null ? item.quantity() : 1);
            }
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(cart);
    }

    @GetMapping("/carts/{id}")
    public Cart getCart(@PathVariable String id) {
        return commerceAdapter.getCartAdapter().getCart(id);
    }

    @PutMapping("/carts/{id}")
    public Cart replaceCartItems(@PathVariable String id, @RequestBody CreateCartRequest request) {
        Cart current = commerceAdapter.getCartAdapter().getCart(id);
        for (Cart.CartItem existing : List.copyOf(current.getItems())) {
            current = commerceAdapter.getCartAdapter().removeFromCart(id, existing.getId());
        }
        if (request.items() != null) {
            for (LineItemInput item : request.items()) {
                current = commerceAdapter.getCartAdapter().addToCart(
                        id, item.productId(), item.quantity() != null ? item.quantity() : 1);
            }
        }
        return current;
    }

    @PostMapping("/carts/{id}/items")
    public Cart addCartItem(@PathVariable String id, @RequestBody LineItemInput item) {
        int qty = item.quantity() != null ? item.quantity() : 1;
        return commerceAdapter.getCartAdapter().addToCart(id, item.productId(), qty);
    }

    @PatchMapping("/carts/{id}/items/{itemId}")
    public Cart updateCartItemQuantity(
            @PathVariable String id,
            @PathVariable String itemId,
            @RequestBody QuantityInput input) {
        return commerceAdapter.getCartAdapter().updateItemQuantity(id, itemId, input.quantity());
    }

    @DeleteMapping("/carts/{id}/items/{itemId}")
    public Cart removeCartItem(@PathVariable String id, @PathVariable String itemId) {
        return commerceAdapter.getCartAdapter().removeFromCart(id, itemId);
    }

    @PostMapping("/carts/{id}/cancel")
    public Cart clearCart(@PathVariable String id) {
        Cart current = commerceAdapter.getCartAdapter().getCart(id);
        for (Cart.CartItem existing : List.copyOf(current.getItems())) {
            current = commerceAdapter.getCartAdapter().removeFromCart(id, existing.getId());
        }
        return current;
    }

    // --- Checkout (dev.ucp.shopping.checkout + extensions + ap2_mandate) ---

    @PostMapping("/checkout-sessions")
    public ResponseEntity<Checkout> createCheckout(@RequestBody CreateCheckoutRequest request) {
        Cart cart;
        if (request.cartId() != null && !request.cartId().isBlank()) {
            cart = commerceAdapter.getCartAdapter().getCart(request.cartId());
        } else {
            cart = commerceAdapter.getCartAdapter().createCart(request.customerId());
            if (request.items() != null) {
                for (LineItemInput item : request.items()) {
                    cart = commerceAdapter.getCartAdapter().addToCart(
                            cart.getId(), item.productId(), item.quantity() != null ? item.quantity() : 1);
                }
            }
        }
        Checkout created = commerceAdapter.getCheckoutAdapter().createCheckout(cart);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/checkout-sessions/{id}")
    public Checkout getCheckout(@PathVariable String id) {
        return commerceAdapter.getCheckoutAdapter()
                .getCheckout(id)
                .orElseThrow(() -> new NoSuchElementException("Checkout session not found: " + id));
    }

    @PutMapping("/checkout-sessions/{id}")
    public Checkout updateCheckout(@PathVariable String id, @RequestBody Checkout update) {
        return commerceAdapter.getCheckoutAdapter().updateCheckout(id, update);
    }

    @PatchMapping("/checkout-sessions/{id}/extensions")
    public Checkout updateCheckoutExtensions(
            @PathVariable String id,
            @RequestBody CheckoutExtensionsUpdateRequest request) {
        DiscountInfo discountInfo = request.discounts();
        if (discountInfo == null && request.promoCodes() != null) {
            discountInfo = DiscountInfo.builder().codes(request.promoCodes()).build();
        }
        Checkout patch = Checkout.builder()
                .fulfillment(request.fulfillment())
                .discounts(discountInfo)
                .buyerConsent(request.buyerConsent())
                .build();
        return commerceAdapter.getCheckoutAdapter().updateCheckout(id, patch);
    }

    @PostMapping("/checkout-sessions/{id}/complete")
    public Checkout completeCheckout(
            @PathVariable String id,
            @RequestBody(required = false) CompleteCheckoutRequest request) {
        Checkout.Ap2Data ap2 = null;
        if (request != null) {
            if (request.ap2() != null) {
                ap2 = request.ap2();
            } else if (request.checkoutMandate() != null && !request.checkoutMandate().isBlank()) {
                ap2 = Checkout.Ap2Data.builder().checkoutMandate(request.checkoutMandate()).build();
            }
        }
        return commerceAdapter.getCheckoutAdapter().completeCheckout(id, ap2);
    }

    @PostMapping("/checkout-sessions/{id}/cancel")
    public Checkout cancelCheckout(@PathVariable String id) {
        return commerceAdapter.getCheckoutAdapter().cancelCheckout(id);
    }

    // --- AP2 Demo Wallet Helper (active when ucp.ap2.enabled=true) ---

    @GetMapping("/ap2/wallet-key")
    public JwkKey getDemoWalletPublicKey() {
        if (demoWalletService == null) {
            throw new IllegalStateException("AP2 is currently disabled (ucp.ap2.enabled=false)");
        }
        return demoWalletService.getAgentPublicJwk();
    }

    @PostMapping("/ap2/mandates/sign")
    public Map<String, Object> signAp2Mandate(@RequestBody SignMandateRequest request) {
        if (demoWalletService == null) {
            throw new IllegalStateException("AP2 is currently disabled (ucp.ap2.enabled=false)");
        }
        if (request == null || request.checkoutId() == null || request.checkoutId().isBlank()) {
            throw new IllegalArgumentException("checkoutId is required");
        }
        return demoWalletService.signCheckoutMandate(request.checkoutId());
    }

    // --- RFC 9421 HTTP Message Signatures Demo Helper (active when ucp.signatures.enabled=true) ---

    @GetMapping("/signatures/demo-key")
    public JwkKey getDemoHttpSignatureKey() {
        if (demoSignatureService == null) {
            throw new IllegalStateException("HTTP signatures are currently disabled (ucp.signatures.enabled=false)");
        }
        return demoSignatureService.getPublicJwk();
    }

    @PostMapping("/signatures/demo-sign")
    public Map<String, Object> demoSignHttpRequest(@RequestBody DemoSignHttpRequest request) {
        if (demoSignatureService == null) {
            throw new IllegalStateException("HTTP signatures are currently disabled (ucp.signatures.enabled=false)");
        }
        return demoSignatureService.signHttpRequest(
                request != null ? request.method() : "POST",
                request != null ? request.targetUri() : null,
                request != null ? request.body() : null,
                request != null ? request.contentType() : null);
    }

    // --- Orders (dev.ucp.shopping.order) ---

    @PostMapping("/orders")
    public ResponseEntity<Order> createOrder(@RequestBody CreateOrderRequest request) {
        Order order = commerceAdapter.getOrderAdapter().createOrder(request.cartId());
        return ResponseEntity.status(HttpStatus.CREATED).body(order);
    }

    @GetMapping("/orders/{id}")
    public Order getOrder(@PathVariable String id) {
        return commerceAdapter.getOrderAdapter().getOrder(id);
    }

    @GetMapping("/orders")
    public Map<String, Object> listOrders(@RequestParam(name = "customerId", required = false) String customerId) {
        List<Order> orders = commerceAdapter.getOrderAdapter().getOrdersByCustomer(customerId);
        return Map.of("items", orders, "count", orders.size());
    }

    @PostMapping("/orders/{id}/cancel")
    public Order cancelOrder(@PathVariable String id) {
        return commerceAdapter.getOrderAdapter().cancelOrder(id);
    }

    // --- Customers / Identity Linking (dev.ucp.common.identity_linking) ---

    @PostMapping("/customers")
    public ResponseEntity<Customer> createCustomer(@RequestBody Customer customer) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(commerceAdapter.getCustomerAdapter().createCustomer(customer));
    }

    @GetMapping("/customers/{id}")
    public Customer getCustomer(@PathVariable String id) {
        return commerceAdapter.getCustomerAdapter()
                .getCustomer(id)
                .orElseThrow(() -> new NoSuchElementException("Customer not found: " + id));
    }

    @PutMapping("/customers/{id}")
    public Customer updateCustomer(@PathVariable String id, @RequestBody Customer customer) {
        return commerceAdapter.getCustomerAdapter().updateCustomer(id, customer);
    }

    // --- Error Handling ---

    @ExceptionHandler(Ap2MandateException.class)
    public ResponseEntity<Map<String, Object>> handleAp2MandateError(Ap2MandateException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of(
                        "error", ex.getErrorCode().getCode(),
                        "message", ex.getMessage()));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, Object>> handleNotFound(NoSuchElementException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("error", "not_found", "message", ex.getMessage()));
    }

    @ExceptionHandler({ IllegalArgumentException.class, IllegalStateException.class })
    public ResponseEntity<Map<String, Object>> handleBadRequest(RuntimeException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("error", "bad_request", "message", ex.getMessage()));
    }

    public record CatalogSearchRequest(String query, String category) {
    }

    public record CatalogLookupRequest(String id, List<String> ids) {
    }

    public record LocationLookupRequest(String id, List<String> ids) {
    }

    public record LineItemInput(String productId, Integer quantity) {
    }

    public record QuantityInput(int quantity) {
    }

    public record CreateCartRequest(String customerId, List<LineItemInput> items) {
    }

    public record CreateCheckoutRequest(String cartId, String customerId, List<LineItemInput> items) {
    }

    public record CheckoutExtensionsUpdateRequest(
            FulfillmentInfo fulfillment,
            DiscountInfo discounts,
            List<String> promoCodes,
            BuyerConsentInfo buyerConsent) {
    }

    public record CompleteCheckoutRequest(Checkout.Ap2Data ap2, String checkoutMandate) {
    }

    public record SignMandateRequest(String checkoutId) {
    }

    public record DemoSignHttpRequest(String method, String targetUri, String body, String contentType) {
    }

    public record CreateOrderRequest(String cartId) {
    }
}

package com.example.ucp.adapter;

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
import dev.ucomprotocol.spi.AskAdapter;
import dev.ucomprotocol.spi.CartAdapter;
import dev.ucomprotocol.spi.CatalogAdapter;
import dev.ucomprotocol.spi.CheckoutAdapter;
import dev.ucomprotocol.spi.CommerceAdapter;
import dev.ucomprotocol.spi.CustomerAdapter;
import dev.ucomprotocol.spi.LocationAdapter;
import dev.ucomprotocol.spi.OrderAdapter;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Stateful in-memory {@link CommerceAdapter} implementing all UCP 2026-08-25
 * shopping, Q&amp;A ({@code dev.ucp.common.ask} / {@code dev.ucp.shopping.ask}),
 * location ({@code dev.ucp.common.location.search} / {@code lookup}), checkout
 * extensions ({@code fulfillment}, {@code discount}, {@code buyer_consent}),
 * and identity capabilities for testing with AI agents and HTTP clients.
 */
@Component
public class InMemoryStoreAdapter implements CommerceAdapter {

    private static final String DEFAULT_CURRENCY = "USD";

    private static final List<FulfillmentInfo.FulfillmentOption> DEFAULT_FULFILLMENT_OPTIONS = List.of(
            FulfillmentInfo.FulfillmentOption.builder()
                    .id("ship-standard")
                    .label("Standard Ground Shipping")
                    .description("Free carbon-neutral ground delivery in 3-5 business days")
                    .amount(new BigDecimal("0.00"))
                    .carrier("UPS")
                    .estimatedWindow("P3D/P5D")
                    .build(),
            FulfillmentInfo.FulfillmentOption.builder()
                    .id("ship-express")
                    .label("Express 2-Day Air")
                    .description("Expedited 2-business-day air delivery")
                    .amount(new BigDecimal("15.00"))
                    .carrier("FedEx")
                    .estimatedWindow("P2D")
                    .build(),
            FulfillmentInfo.FulfillmentOption.builder()
                    .id("pickup-store")
                    .label("Free In-Store Roastery Pickup")
                    .description("Ready within 2 hours at San Francisco, Seattle, or New York flagship locations")
                    .amount(new BigDecimal("0.00"))
                    .estimatedWindow("PT2H")
                    .build());

    private final Map<String, Product> products = new LinkedHashMap<>();
    private final Map<String, StoreLocation> locations = new LinkedHashMap<>();
    private final Map<String, Cart> carts = new ConcurrentHashMap<>();
    private final Map<String, Checkout> checkouts = new ConcurrentHashMap<>();
    private final Map<String, Order> orders = new ConcurrentHashMap<>();
    private final Map<String, Customer> customers = new ConcurrentHashMap<>();

    private final AtomicLong cartSeq = new AtomicLong(1000);
    private final AtomicLong itemSeq = new AtomicLong(5000);
    private final AtomicLong checkoutSeq = new AtomicLong(2000);
    private final AtomicLong orderSeq = new AtomicLong(3000);
    private final AtomicLong customerSeq = new AtomicLong(4000);

    private final CatalogAdapter catalogAdapter = new StoreCatalogAdapter();
    private final CartAdapter cartAdapter = new StoreCartAdapter();
    private final CheckoutAdapter checkoutAdapter = new StoreCheckoutAdapter();
    private final OrderAdapter orderAdapter = new StoreOrderAdapter();
    private final CustomerAdapter customerAdapter = new StoreCustomerAdapter();
    private final LocationAdapter locationAdapter = new StoreLocationAdapter();
    private final AskAdapter askAdapter = new StoreAskAdapter();

    public InMemoryStoreAdapter() {
        seedCatalog();
        seedLocations();
        seedCustomers();
    }

    private void seedCatalog() {
        registerProduct(Product.builder()
                .id("prod-espresso-01")
                .sku("ESP-PRO-01")
                .name("Barista Pro Espresso Machine")
                .description("Dual-boiler stainless steel espresso machine with PID temperature control.")
                .price(new BigDecimal("499.00"))
                .currency(DEFAULT_CURRENCY)
                .imageUrl("https://example.com/images/espresso-pro.jpg")
                .attributes(Map.of("category", "coffee", "brand", "CremaCraft", "inStock", true))
                .build());

        registerProduct(Product.builder()
                .id("prod-grinder-02")
                .sku("GRD-BURR-02")
                .name("Conical Burr Coffee Grinder")
                .description("40-step precision burr grinder for espresso, pour-over, and French press.")
                .price(new BigDecimal("149.00"))
                .currency(DEFAULT_CURRENCY)
                .imageUrl("https://example.com/images/burr-grinder.jpg")
                .attributes(Map.of("category", "coffee", "brand", "CremaCraft", "inStock", true))
                .build());

        registerProduct(Product.builder()
                .id("prod-mugs-03")
                .sku("MUG-DBL-03")
                .name("Double-Wall Ceramic Espresso Cups (Set of 2)")
                .description("Hand-glazed thermal ceramic cups that keep espresso warm without burning fingers.")
                .price(new BigDecimal("34.00"))
                .currency(DEFAULT_CURRENCY)
                .imageUrl("https://example.com/images/espresso-cups.jpg")
                .attributes(Map.of("category", "accessories", "brand", "KilnWorks", "inStock", true))
                .build());

        registerProduct(Product.builder()
                .id("prod-kettle-04")
                .sku("KTL-GNK-04")
                .name("Precision Gooseneck Pour-Over Kettle")
                .description("Variable temperature electric gooseneck kettle with built-in brew stopwatch.")
                .price(new BigDecimal("89.00"))
                .currency(DEFAULT_CURRENCY)
                .imageUrl("https://example.com/images/gooseneck-kettle.jpg")
                .attributes(Map.of("category", "coffee", "brand", "CremaCraft", "inStock", true))
                .build());

        registerProduct(Product.builder()
                .id("prod-scale-05")
                .sku("SCL-DIG-05")
                .name("Smart Digital Coffee Scale")
                .description("0.1g accuracy rechargeable scale with auto-tare and flow-rate display.")
                .price(new BigDecimal("59.00"))
                .currency(DEFAULT_CURRENCY)
                .imageUrl("https://example.com/images/coffee-scale.jpg")
                .attributes(Map.of("category", "electronics", "brand", "BrewMetrics", "inStock", true))
                .build());

        registerProduct(Product.builder()
                .id("prod-keyboard-06")
                .sku("KBD-MECH-06")
                .name("Wireless Mechanical Developer Keyboard")
                .description("Hot-swappable 75% tactile mechanical keyboard with multi-device Bluetooth and USB-C.")
                .price(new BigDecimal("179.00"))
                .currency(DEFAULT_CURRENCY)
                .imageUrl("https://example.com/images/mech-keyboard.jpg")
                .attributes(Map.of("category", "electronics", "brand", "KeyForge", "inStock", true))
                .build());
    }

    private void seedLocations() {
        registerLocation(StoreLocation.builder()
                .id("loc-sf-flagship")
                .name("CremaCraft San Francisco Roastery & Flagship")
                .streetAddress("742 Market St")
                .city("San Francisco")
                .region("CA")
                .postalCode("94103")
                .country("US")
                .latitude(37.7858)
                .longitude(-122.4065)
                .timezone("America/Los_Angeles")
                .phone("+1-415-555-0142")
                .email("sf@cremacraft.example.com")
                .pickupSupported(true)
                .curbsidePickupSupported(true)
                .fulfillmentCapabilities(List.of("pickup", "curbside", "same_day"))
                .operatingHours(List.of(
                        StoreLocation.OperatingHours.builder().day("Mon-Fri").opens("07:00").closes("19:00").build(),
                        StoreLocation.OperatingHours.builder().day("Sat-Sun").opens("08:00").closes("18:00").build()))
                .amenities(Map.of("espresso_bar", "true", "wifi", "true"))
                .build());

        registerLocation(StoreLocation.builder()
                .id("loc-sea-roastery")
                .name("CremaCraft Seattle Pike Lab")
                .streetAddress("1420 1st Ave")
                .city("Seattle")
                .region("WA")
                .postalCode("98101")
                .country("US")
                .latitude(47.6085)
                .longitude(-122.3389)
                .timezone("America/Los_Angeles")
                .phone("+1-206-555-0198")
                .email("seattle@cremacraft.example.com")
                .pickupSupported(true)
                .curbsidePickupSupported(false)
                .fulfillmentCapabilities(List.of("pickup"))
                .operatingHours(List.of(
                        StoreLocation.OperatingHours.builder().day("Mon-Sun").opens("07:00").closes("18:00").build()))
                .amenities(Map.of("cupping_room", "true", "wifi", "true"))
                .build());

        registerLocation(StoreLocation.builder()
                .id("loc-nyc-soho")
                .name("CremaCraft New York SoHo Showroom")
                .streetAddress("118 Spring St")
                .city("New York")
                .region("NY")
                .postalCode("10012")
                .country("US")
                .latitude(40.7248)
                .longitude(-74.0005)
                .timezone("America/New_York")
                .phone("+1-212-555-0175")
                .email("nyc@cremacraft.example.com")
                .pickupSupported(true)
                .curbsidePickupSupported(true)
                .fulfillmentCapabilities(List.of("pickup", "curbside"))
                .operatingHours(List.of(
                        StoreLocation.OperatingHours.builder().day("Mon-Sun").opens("08:00").closes("20:00").build()))
                .amenities(Map.of("espresso_bar", "true", "demo_station", "true"))
                .build());
    }

    private void seedCustomers() {
        Customer demo = Customer.builder()
                .id("cust-demo-01")
                .externalId("ext-demo-01")
                .email("alex@example.com")
                .firstName("Alex")
                .lastName("Rivera")
                .phoneNumber("+1-555-0100")
                .build();
        customers.put(demo.getId(), demo);
    }

    private void registerProduct(Product product) {
        products.put(product.getId(), product);
    }

    private void registerLocation(StoreLocation location) {
        locations.put(location.getId(), location);
    }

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
    public LocationAdapter getLocationAdapter() {
        return locationAdapter;
    }

    @Override
    public AskAdapter getAskAdapter() {
        return askAdapter;
    }

    private static BigDecimal calculateSubtotal(List<Cart.CartItem> items) {
        if (items == null || items.isEmpty()) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return items.stream()
                .map(Cart.CartItem::getTotalPrice)
                .filter(p -> p != null)
                .reduce(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP), BigDecimal::add);
    }

    private static DiscountInfo evaluateDiscounts(BigDecimal subtotal, DiscountInfo requested) {
        if (requested == null) {
            return null;
        }
        List<String> rawCodes = requested.getCodes();
        if (rawCodes == null || rawCodes.isEmpty()) {
            if (requested.getApplied() != null || requested.getTotalDiscountAmount() != null) {
                return requested;
            }
            return DiscountInfo.builder()
                    .codes(List.of())
                    .applied(List.of())
                    .totalDiscountAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .build();
        }

        List<String> normalizedCodes = new ArrayList<>();
        List<DiscountInfo.AppliedDiscount> applied = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        BigDecimal runningDiscount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        for (String raw : rawCodes) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String code = raw.trim().toUpperCase(Locale.ROOT);
            if (!seen.add(code)) {
                continue;
            }
            normalizedCodes.add(code);

            if ("WELCOME10".equals(code)) {
                BigDecimal tenPercent = subtotal.multiply(new BigDecimal("0.10"))
                        .setScale(2, RoundingMode.HALF_UP);
                BigDecimal capped = tenPercent.min(subtotal.subtract(runningDiscount).max(BigDecimal.ZERO));
                runningDiscount = runningDiscount.add(capped);
                applied.add(DiscountInfo.AppliedDiscount.builder()
                        .code("WELCOME10")
                        .description("Welcome 10% Off Storewide")
                        .type("percentage")
                        .amount(capped)
                        .automatic(false)
                        .priority(1)
                        .build());
            } else if ("COFFEE20".equals(code)) {
                BigDecimal fixed = new BigDecimal("20.00");
                BigDecimal capped = fixed.min(subtotal.subtract(runningDiscount).max(BigDecimal.ZERO));
                runningDiscount = runningDiscount.add(capped);
                applied.add(DiscountInfo.AppliedDiscount.builder()
                        .code("COFFEE20")
                        .description("$20 Off Coffee Gear")
                        .type("fixed_amount")
                        .amount(capped)
                        .automatic(false)
                        .priority(2)
                        .build());
            } else {
                throw new IllegalArgumentException("Unsupported promotional code: " + raw.trim()
                        + " (valid demo codes: WELCOME10, COFFEE20)");
            }
        }

        return DiscountInfo.builder()
                .codes(List.copyOf(normalizedCodes))
                .applied(List.copyOf(applied))
                .totalDiscountAmount(runningDiscount)
                .build();
    }

    private FulfillmentInfo resolveFulfillment(FulfillmentInfo current, FulfillmentInfo update) {
        if (update == null) {
            return current;
        }
        String method = update.getMethod() != null
                ? update.getMethod().trim().toLowerCase(Locale.ROOT)
                : (current != null && current.getMethod() != null
                        ? current.getMethod()
                        : FulfillmentInfo.METHOD_SHIPPING);

        String locationId = update.getLocationId() != null
                ? update.getLocationId()
                : (current != null ? current.getLocationId() : null);
        if (FulfillmentInfo.METHOD_PICKUP.equals(method) && locationId != null && !locationId.isBlank()) {
            if (!locations.containsKey(locationId)) {
                throw new NoSuchElementException("Pickup store location not found: " + locationId);
            }
        }

        List<FulfillmentInfo.FulfillmentOption> options = (update.getOptions() != null && !update.getOptions().isEmpty())
                ? update.getOptions()
                : (current != null && current.getOptions() != null && !current.getOptions().isEmpty()
                        ? current.getOptions()
                        : DEFAULT_FULFILLMENT_OPTIONS);

        String selectedOptionId = update.getSelectedOptionId() != null
                ? update.getSelectedOptionId()
                : (current != null && current.getSelectedOptionId() != null
                        ? current.getSelectedOptionId()
                        : (FulfillmentInfo.METHOD_PICKUP.equals(method) ? "pickup-store" : "ship-standard"));

        return FulfillmentInfo.builder()
                .method(method)
                .destination(update.getDestination() != null
                        ? update.getDestination()
                        : (current != null ? current.getDestination() : null))
                .locationId(locationId)
                .options(options)
                .selectedOptionId(selectedOptionId)
                .instructions(update.getInstructions() != null
                        ? update.getInstructions()
                        : (current != null ? current.getInstructions() : null))
                .trackingNumber(update.getTrackingNumber() != null
                        ? update.getTrackingNumber()
                        : (current != null ? current.getTrackingNumber() : null))
                .trackingUrl(update.getTrackingUrl() != null
                        ? update.getTrackingUrl()
                        : (current != null ? current.getTrackingUrl() : null))
                .build();
    }

    private static BigDecimal resolveFulfillmentFee(FulfillmentInfo fulfillment) {
        if (fulfillment == null || fulfillment.getSelectedOptionId() == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        List<FulfillmentInfo.FulfillmentOption> options = fulfillment.getOptions() != null
                ? fulfillment.getOptions()
                : DEFAULT_FULFILLMENT_OPTIONS;
        return options.stream()
                .filter(opt -> fulfillment.getSelectedOptionId().equals(opt.getId()) && opt.getAmount() != null)
                .map(opt -> opt.getAmount().setScale(2, RoundingMode.HALF_UP))
                .findFirst()
                .orElse(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
    }

    private static BuyerConsentInfo resolveBuyerConsent(BuyerConsentInfo current, BuyerConsentInfo update) {
        if (update == null) {
            return current;
        }
        return BuyerConsentInfo.builder()
                .termsAccepted(update.getTermsAccepted() != null
                        ? update.getTermsAccepted()
                        : (current != null ? current.getTermsAccepted() : null))
                .privacyAccepted(update.getPrivacyAccepted() != null
                        ? update.getPrivacyAccepted()
                        : (current != null ? current.getPrivacyAccepted() : null))
                .marketingOptIn(update.getMarketingOptIn() != null
                        ? update.getMarketingOptIn()
                        : (current != null ? current.getMarketingOptIn() : Boolean.FALSE))
                .smsOptIn(update.getSmsOptIn() != null
                        ? update.getSmsOptIn()
                        : (current != null ? current.getSmsOptIn() : Boolean.FALSE))
                .consentedAt(update.getConsentedAt() != null ? update.getConsentedAt() : Instant.now())
                .policyVersion(update.getPolicyVersion() != null ? update.getPolicyVersion() : "2026-08")
                .purposes(update.getPurposes() != null
                        ? update.getPurposes()
                        : (current != null ? current.getPurposes() : null))
                .build();
    }

    private static BigDecimal calculateGrandTotal(
            List<Cart.CartItem> items,
            DiscountInfo discounts,
            FulfillmentInfo fulfillment) {
        BigDecimal subtotal = calculateSubtotal(items);
        BigDecimal discount = (discounts != null && discounts.getTotalDiscountAmount() != null)
                ? discounts.getTotalDiscountAmount()
                : BigDecimal.ZERO;
        BigDecimal shipping = resolveFulfillmentFee(fulfillment);
        return subtotal.subtract(discount).max(BigDecimal.ZERO).add(shipping).setScale(2, RoundingMode.HALF_UP);
    }

    private static Cart copyCart(Cart source) {
        List<Cart.CartItem> copiedItems = new ArrayList<>();
        if (source.getItems() != null) {
            for (Cart.CartItem item : source.getItems()) {
                copiedItems.add(Cart.CartItem.builder()
                        .id(item.getId())
                        .productId(item.getProductId())
                        .name(item.getName())
                        .sku(item.getSku())
                        .quantity(item.getQuantity())
                        .unitPrice(item.getUnitPrice())
                        .totalPrice(item.getTotalPrice())
                        .imageUrl(item.getImageUrl())
                        .build());
            }
        }
        BigDecimal subtotal = calculateSubtotal(copiedItems);
        DiscountInfo evaluatedDiscounts = source.getDiscounts() != null
                ? evaluateDiscounts(subtotal, source.getDiscounts())
                : null;
        BigDecimal discountAmount = evaluatedDiscounts != null && evaluatedDiscounts.getTotalDiscountAmount() != null
                ? evaluatedDiscounts.getTotalDiscountAmount()
                : BigDecimal.ZERO;
        return Cart.builder()
                .id(source.getId())
                .customerId(source.getCustomerId())
                .currency(source.getCurrency())
                .items(copiedItems)
                .discounts(evaluatedDiscounts)
                .totalAmount(subtotal.subtract(discountAmount).max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP))
                .build();
    }

    private class StoreCatalogAdapter implements CatalogAdapter {
        @Override
        public Optional<Product> getProductById(String id) {
            if (id == null) {
                return Optional.empty();
            }
            Product direct = products.get(id);
            if (direct != null) {
                return Optional.of(direct);
            }
            return products.values().stream()
                    .filter(p -> id.equalsIgnoreCase(p.getSku()))
                    .findFirst();
        }

        @Override
        public List<Product> searchProducts(String query) {
            if (query == null || query.isBlank()) {
                return List.copyOf(products.values());
            }
            String[] terms = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
            return products.values().stream()
                    .filter(p -> matchesAllTerms(p, terms))
                    .toList();
        }

        @Override
        public List<Product> getProductsByCategory(String categoryId) {
            if (categoryId == null || categoryId.isBlank()) {
                return List.of();
            }
            return products.values().stream()
                    .filter(p -> p.getAttributes() != null
                            && categoryId.equalsIgnoreCase(String.valueOf(p.getAttributes().get("category"))))
                    .toList();
        }

        private boolean matchesAllTerms(Product p, String[] terms) {
            String haystack = String.join(" ",
                    p.getId() != null ? p.getId() : "",
                    p.getSku() != null ? p.getSku() : "",
                    p.getName() != null ? p.getName() : "",
                    p.getDescription() != null ? p.getDescription() : "",
                    p.getAttributes() != null ? p.getAttributes().values().toString() : "")
                    .toLowerCase(Locale.ROOT);
            for (String term : terms) {
                if (!haystack.contains(term)) {
                    return false;
                }
            }
            return true;
        }
    }

    private class StoreCartAdapter implements CartAdapter {
        @Override
        public Cart getCart(String cartId) {
            Cart cart = carts.get(cartId);
            if (cart == null) {
                throw new NoSuchElementException("Cart not found: " + cartId);
            }
            return copyCart(cart);
        }

        @Override
        public Cart createCart(String customerId) {
            String id = "cart-" + cartSeq.incrementAndGet();
            Cart cart = Cart.builder()
                    .id(id)
                    .customerId(customerId)
                    .currency(DEFAULT_CURRENCY)
                    .items(new ArrayList<>())
                    .totalAmount(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP))
                    .build();
            carts.put(id, cart);
            return copyCart(cart);
        }

        @Override
        public synchronized Cart addToCart(String cartId, String productId, int quantity) {
            if (quantity <= 0) {
                throw new IllegalArgumentException("Quantity must be greater than 0");
            }
            Cart cart = carts.get(cartId);
            if (cart == null) {
                throw new NoSuchElementException("Cart not found: " + cartId);
            }
            Product product = catalogAdapter.getProductById(productId)
                    .orElseThrow(() -> new NoSuchElementException("Product not found: " + productId));

            Optional<Cart.CartItem> existing = cart.getItems().stream()
                    .filter(i -> product.getId().equals(i.getProductId()))
                    .findFirst();

            if (existing.isPresent()) {
                Cart.CartItem item = existing.get();
                int newQty = item.getQuantity() + quantity;
                item.setQuantity(newQty);
                item.setTotalPrice(product.getPrice().multiply(BigDecimal.valueOf(newQty)));
            } else {
                Cart.CartItem item = Cart.CartItem.builder()
                        .id("item-" + itemSeq.incrementAndGet())
                        .productId(product.getId())
                        .name(product.getName())
                        .sku(product.getSku())
                        .quantity(quantity)
                        .unitPrice(product.getPrice())
                        .totalPrice(product.getPrice().multiply(BigDecimal.valueOf(quantity)))
                        .imageUrl(product.getImageUrl())
                        .build();
                cart.getItems().add(item);
            }
            cart.setTotalAmount(calculateSubtotal(cart.getItems()));
            return copyCart(cart);
        }

        @Override
        public synchronized Cart removeFromCart(String cartId, String itemId) {
            Cart cart = carts.get(cartId);
            if (cart == null) {
                throw new NoSuchElementException("Cart not found: " + cartId);
            }
            boolean removed = cart.getItems().removeIf(
                    i -> itemId.equals(i.getId()) || itemId.equals(i.getProductId()));
            if (!removed) {
                throw new NoSuchElementException("Cart item not found: " + itemId);
            }
            cart.setTotalAmount(calculateSubtotal(cart.getItems()));
            return copyCart(cart);
        }

        @Override
        public synchronized Cart updateItemQuantity(String cartId, String itemId, int quantity) {
            if (quantity <= 0) {
                return removeFromCart(cartId, itemId);
            }
            Cart cart = carts.get(cartId);
            if (cart == null) {
                throw new NoSuchElementException("Cart not found: " + cartId);
            }
            Cart.CartItem item = cart.getItems().stream()
                    .filter(i -> itemId.equals(i.getId()) || itemId.equals(i.getProductId()))
                    .findFirst()
                    .orElseThrow(() -> new NoSuchElementException("Cart item not found: " + itemId));

            item.setQuantity(quantity);
            item.setTotalPrice(item.getUnitPrice().multiply(BigDecimal.valueOf(quantity)));
            cart.setTotalAmount(calculateSubtotal(cart.getItems()));
            return copyCart(cart);
        }
    }

    private class StoreCheckoutAdapter implements CheckoutAdapter {
        @Override
        public Checkout createCheckout(Cart cart) {
            if (cart == null) {
                throw new IllegalArgumentException("Cart must not be null");
            }
            Cart resolved = cart.getId() != null && carts.containsKey(cart.getId())
                    ? cartAdapter.getCart(cart.getId())
                    : copyCart(cart);

            String id = "chk-" + checkoutSeq.incrementAndGet();
            Checkout.CheckoutStatus initialStatus = resolved.getItems() == null || resolved.getItems().isEmpty()
                    ? Checkout.CheckoutStatus.INCOMPLETE
                    : Checkout.CheckoutStatus.READY_FOR_COMPLETE;

            BigDecimal subtotal = calculateSubtotal(resolved.getItems());
            DiscountInfo discounts = resolved.getDiscounts() != null
                    ? evaluateDiscounts(subtotal, resolved.getDiscounts())
                    : null;
            FulfillmentInfo defaultFulfillment = FulfillmentInfo.builder()
                    .options(DEFAULT_FULFILLMENT_OPTIONS)
                    .build();

            Checkout checkout = Checkout.builder()
                    .id(id)
                    .customerId(resolved.getCustomerId())
                    .currency(resolved.getCurrency() != null ? resolved.getCurrency() : DEFAULT_CURRENCY)
                    .items(resolved.getItems())
                    .fulfillment(defaultFulfillment)
                    .discounts(discounts)
                    .totalAmount(calculateGrandTotal(resolved.getItems(), discounts, defaultFulfillment))
                    .status(initialStatus)
                    .continueUrl("http://localhost:8082/ucp/v1/checkout-sessions/" + id)
                    .expiresAt(Instant.now().plus(Duration.ofHours(6)))
                    .build();
            checkouts.put(id, checkout);
            return checkout;
        }

        @Override
        public Optional<Checkout> getCheckout(String checkoutId) {
            return Optional.ofNullable(checkouts.get(checkoutId));
        }

        @Override
        public synchronized Checkout updateCheckout(String checkoutId, Checkout update) {
            Checkout existing = checkouts.get(checkoutId);
            if (existing == null) {
                throw new NoSuchElementException("Checkout session not found: " + checkoutId);
            }
            if (existing.getStatus() == Checkout.CheckoutStatus.COMPLETED
                    || existing.getStatus() == Checkout.CheckoutStatus.CANCELED) {
                throw new IllegalStateException("Cannot modify checkout in status " + existing.getStatus());
            }
            if (update != null) {
                if (update.getCustomerId() != null) {
                    existing.setCustomerId(update.getCustomerId());
                }
                if (update.getCurrency() != null) {
                    existing.setCurrency(update.getCurrency());
                }
                if (update.getItems() != null && !update.getItems().isEmpty()) {
                    existing.setItems(new ArrayList<>(update.getItems()));
                    existing.setStatus(Checkout.CheckoutStatus.READY_FOR_COMPLETE);
                }
                BigDecimal subtotal = calculateSubtotal(existing.getItems());
                if (update.getDiscounts() != null) {
                    existing.setDiscounts(evaluateDiscounts(subtotal, update.getDiscounts()));
                } else if (existing.getDiscounts() != null) {
                    existing.setDiscounts(evaluateDiscounts(subtotal, existing.getDiscounts()));
                }
                if (update.getFulfillment() != null) {
                    existing.setFulfillment(resolveFulfillment(existing.getFulfillment(), update.getFulfillment()));
                }
                if (update.getBuyerConsent() != null) {
                    existing.setBuyerConsent(resolveBuyerConsent(existing.getBuyerConsent(), update.getBuyerConsent()));
                }
                existing.setTotalAmount(calculateGrandTotal(
                        existing.getItems(), existing.getDiscounts(), existing.getFulfillment()));
            }
            return existing;
        }

        @Override
        public synchronized Checkout completeCheckout(String checkoutId) {
            Checkout existing = checkouts.get(checkoutId);
            if (existing == null) {
                throw new NoSuchElementException("Checkout session not found: " + checkoutId);
            }
            if (existing.getStatus() == Checkout.CheckoutStatus.COMPLETED) {
                return existing;
            }
            if (existing.getStatus() == Checkout.CheckoutStatus.CANCELED) {
                throw new IllegalStateException("Cannot complete a canceled checkout session");
            }
            if (existing.getItems() == null || existing.getItems().isEmpty()) {
                throw new IllegalStateException("Cannot complete an empty checkout session");
            }

            Order createdOrder = createOrderFromItems(
                    existing.getCustomerId(),
                    existing.getCurrency(),
                    existing.getItems(),
                    existing.getTotalAmount());
            existing.setStatus(Checkout.CheckoutStatus.COMPLETED);
            existing.setOrderId(createdOrder.getId());
            return existing;
        }

        @Override
        public synchronized Checkout cancelCheckout(String checkoutId) {
            Checkout existing = checkouts.get(checkoutId);
            if (existing == null) {
                throw new NoSuchElementException("Checkout session not found: " + checkoutId);
            }
            if (existing.getStatus() == Checkout.CheckoutStatus.COMPLETED) {
                throw new IllegalStateException("Cannot cancel an already completed checkout session");
            }
            existing.setStatus(Checkout.CheckoutStatus.CANCELED);
            return existing;
        }
    }

    private Order createOrderFromItems(
            String customerId,
            String currency,
            List<Cart.CartItem> cartItems,
            BigDecimal overrideTotal) {
        String id = "ord-" + orderSeq.incrementAndGet();
        List<Order.OrderItem> orderItems = cartItems.stream()
                .map(ci -> Order.OrderItem.builder()
                        .id(ci.getId())
                        .productId(ci.getProductId())
                        .name(ci.getName())
                        .sku(ci.getSku())
                        .quantity(ci.getQuantity())
                        .unitPrice(ci.getUnitPrice())
                        .totalPrice(ci.getTotalPrice())
                        .build())
                .toList();

        String email = customerId != null && customers.containsKey(customerId)
                ? customers.get(customerId).getEmail()
                : null;

        BigDecimal finalTotal = overrideTotal != null ? overrideTotal : calculateSubtotal(cartItems);

        Order order = Order.builder()
                .id(id)
                .externalId("ext-" + id)
                .customerId(customerId)
                .customerEmail(email)
                .currency(currency != null ? currency : DEFAULT_CURRENCY)
                .status(Order.OrderStatus.CONFIRMED)
                .createdAt(Instant.now())
                .items(new ArrayList<>(orderItems))
                .totalAmount(finalTotal)
                .build();
        orders.put(id, order);
        return order;
    }

    private class StoreOrderAdapter implements OrderAdapter {
        @Override
        public Order createOrder(String cartId) {
            Cart cart = cartAdapter.getCart(cartId);
            if (cart.getItems() == null || cart.getItems().isEmpty()) {
                throw new IllegalStateException("Cannot create an order from an empty cart: " + cartId);
            }
            return createOrderFromItems(cart.getCustomerId(), cart.getCurrency(), cart.getItems(), cart.getTotalAmount());
        }

        @Override
        public Order getOrder(String orderId) {
            Order order = orders.get(orderId);
            if (order == null) {
                throw new NoSuchElementException("Order not found: " + orderId);
            }
            return order;
        }

        @Override
        public List<Order> getOrdersByCustomer(String customerId) {
            if (customerId == null || customerId.isBlank()) {
                return List.copyOf(orders.values());
            }
            return orders.values().stream()
                    .filter(o -> customerId.equals(o.getCustomerId()))
                    .toList();
        }

        @Override
        public synchronized Order cancelOrder(String orderId) {
            Order order = getOrder(orderId);
            order.setStatus(Order.OrderStatus.CANCELLED);
            return order;
        }
    }

    private class StoreCustomerAdapter implements CustomerAdapter {
        @Override
        public Optional<Customer> getCustomer(String id) {
            if (id == null) {
                return Optional.empty();
            }
            Customer direct = customers.get(id);
            if (direct != null) {
                return Optional.of(direct);
            }
            return customers.values().stream()
                    .filter(c -> id.equalsIgnoreCase(c.getEmail()))
                    .findFirst();
        }

        @Override
        public Customer createCustomer(Customer customer) {
            String id = (customer.getId() != null && !customer.getId().isBlank())
                    ? customer.getId()
                    : "cust-" + customerSeq.incrementAndGet();
            Customer created = Customer.builder()
                    .id(id)
                    .externalId(customer.getExternalId() != null ? customer.getExternalId() : "ext-" + id)
                    .email(customer.getEmail())
                    .firstName(customer.getFirstName())
                    .lastName(customer.getLastName())
                    .phoneNumber(customer.getPhoneNumber())
                    .build();
            customers.put(id, created);
            return created;
        }

        @Override
        public Customer updateCustomer(String id, Customer update) {
            Customer existing = customers.get(id);
            if (existing == null) {
                throw new NoSuchElementException("Customer not found: " + id);
            }
            if (update.getEmail() != null) {
                existing.setEmail(update.getEmail());
            }
            if (update.getFirstName() != null) {
                existing.setFirstName(update.getFirstName());
            }
            if (update.getLastName() != null) {
                existing.setLastName(update.getLastName());
            }
            if (update.getPhoneNumber() != null) {
                existing.setPhoneNumber(update.getPhoneNumber());
            }
            return existing;
        }
    }

    private class StoreLocationAdapter implements LocationAdapter {
        @Override
        public List<StoreLocation> searchLocations(LocationSearchRequest request) {
            if (request == null) {
                return List.copyOf(locations.values());
            }
            List<StoreLocation> results = new ArrayList<>();
            for (StoreLocation loc : locations.values()) {
                if (Boolean.TRUE.equals(request.getPickupOnly()) && !Boolean.TRUE.equals(loc.getPickupSupported())) {
                    continue;
                }
                if (request.getCity() != null && !request.getCity().isBlank()
                        && !request.getCity().trim().equalsIgnoreCase(loc.getCity())) {
                    continue;
                }
                if (request.getRegion() != null && !request.getRegion().isBlank()
                        && !request.getRegion().trim().equalsIgnoreCase(loc.getRegion())) {
                    continue;
                }
                if (request.getPostalCode() != null && !request.getPostalCode().isBlank()
                        && !request.getPostalCode().trim().equalsIgnoreCase(loc.getPostalCode())) {
                    continue;
                }
                if (request.getCountry() != null && !request.getCountry().isBlank()
                        && !request.getCountry().trim().equalsIgnoreCase(loc.getCountry())) {
                    continue;
                }
                if (request.getLatitude() != null && request.getLongitude() != null
                        && request.getRadiusKm() != null && loc.getLatitude() != null && loc.getLongitude() != null) {
                    double distKm = haversineKm(
                            request.getLatitude(), request.getLongitude(),
                            loc.getLatitude(), loc.getLongitude());
                    if (distKm > request.getRadiusKm()) {
                        continue;
                    }
                }
                if (request.getQuery() != null && !request.getQuery().isBlank()) {
                    String q = request.getQuery().toLowerCase(Locale.ROOT).trim();
                    String haystack = String.join(" ",
                            loc.getId() != null ? loc.getId() : "",
                            loc.getName() != null ? loc.getName() : "",
                            loc.getStreetAddress() != null ? loc.getStreetAddress() : "",
                            loc.getCity() != null ? loc.getCity() : "",
                            loc.getRegion() != null ? loc.getRegion() : "",
                            loc.getPostalCode() != null ? loc.getPostalCode() : "")
                            .toLowerCase(Locale.ROOT);
                    if (!haystack.contains(q)) {
                        continue;
                    }
                }
                results.add(loc);
            }
            if (request.getLimit() != null && request.getLimit() > 0 && results.size() > request.getLimit()) {
                return List.copyOf(results.subList(0, request.getLimit()));
            }
            return List.copyOf(results);
        }

        @Override
        public Optional<StoreLocation> getLocationById(String locationId) {
            if (locationId == null || locationId.isBlank()) {
                return Optional.empty();
            }
            return Optional.ofNullable(locations.get(locationId.trim()));
        }

        private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
            double r = 6371.0;
            double dLat = Math.toRadians(lat2 - lat1);
            double dLon = Math.toRadians(lon2 - lon1);
            double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                    + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                            * Math.sin(dLon / 2) * Math.sin(dLon / 2);
            return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        }
    }

    private class StoreAskAdapter implements AskAdapter {
        @Override
        public AskResponse ask(AskRequest request) {
            String rawQuery = request != null && request.getQuery() != null ? request.getQuery().trim() : "";
            String q = rawQuery.toLowerCase(Locale.ROOT);
            String conversationId = request != null && request.getConversationId() != null
                    ? request.getConversationId()
                    : (request != null && request.getConversation() != null && request.getConversation().getId() != null
                            ? request.getConversation().getId()
                            : "conv-storefront-1");

            // Scoped product context if productId is provided
            if (request != null && request.getProductId() != null && !request.getProductId().isBlank()) {
                Optional<Product> scoped = catalogAdapter.getProductById(request.getProductId());
                if (scoped.isPresent()) {
                    Product p = scoped.get();
                    return AskResponse.builder()
                            .answer(p.getName() + " (" + p.getSku() + ") is priced at $" + p.getPrice() + " "
                                    + p.getCurrency() + " and is currently in stock. " + p.getDescription())
                            .conversationId(conversationId)
                            .matchedProductIds(List.of(p.getId()))
                            .citations(List.of(AskResponse.Citation.builder()
                                    .id(p.getId())
                                    .type("product")
                                    .title(p.getName())
                                    .url("http://localhost:8082/ucp/v1/catalog/products/" + p.getId())
                                    .build()))
                            .suggestedFollowUps(List.of(
                                    "What shipping or pickup options are available?",
                                    "Are there any active promo codes?"))
                            .confidence(0.98)
                            .build();
                }
            }

            // Store hours / physical locations / pickup
            if (q.contains("hour") || q.contains("open") || q.contains("store") || q.contains("location")
                    || q.contains("pickup") || q.contains("san francisco") || q.contains("seattle")
                    || q.contains("new york") || q.contains("soho")) {
                List<AskResponse.Citation> locCitations = locations.values().stream()
                        .map(loc -> AskResponse.Citation.builder()
                                .id(loc.getId())
                                .type("location")
                                .title(loc.getName())
                                .url("http://localhost:8082/ucp/v1/locations/" + loc.getId())
                                .build())
                        .toList();
                return AskResponse.builder()
                        .answer("We operate 3 flagship stores with free 2-hour in-store pickup: "
                                + "San Francisco Roastery (742 Market St, Mon-Fri 07:00-19:00, Sat-Sun 08:00-18:00, curbside supported), "
                                + "Seattle Pike Lab (1420 1st Ave, daily 07:00-18:00), and "
                                + "New York SoHo Showroom (118 Spring St, daily 08:00-20:00, curbside supported).")
                        .conversationId(conversationId)
                        .citations(locCitations)
                        .suggestedFollowUps(List.of(
                                "Search pickup locations near San Francisco",
                                "What espresso machines are in stock?"))
                        .confidence(0.96)
                        .build();
            }

            // Shipping, fulfillment, discounts, or promo codes
            if (q.contains("ship") || q.contains("delivery") || q.contains("promo") || q.contains("discount")
                    || q.contains("coupon") || q.contains("code") || q.contains("welcome10")
                    || q.contains("coffee20")) {
                return AskResponse.builder()
                        .answer("We offer free Standard Ground Shipping (3-5 business days via UPS), $15.00 Express 2-Day Air (FedEx), "
                                + "and free 2-hour In-Store Pickup at our SF, Seattle, and NYC flagships. "
                                + "Active promo codes: WELCOME10 (10% off storewide) and COFFEE20 ($20.00 off coffee gear).")
                        .conversationId(conversationId)
                        .suggestedFollowUps(List.of(
                                "Which coffee grinders do you carry?",
                                "Where are your pickup stores located?"))
                        .confidence(0.95)
                        .build();
            }

            // AP2 Mandates & RFC 9421 HTTP Message Signatures
            if (q.contains("ap2") || q.contains("mandate") || q.contains("signature") || q.contains("rfc 9421")) {
                return AskResponse.builder()
                        .answer("This storefront implements UCP 2026-08-25 AP2 Mandates (detached JWS ap2.merchant_authorization "
                                + "over RFC 8785 JCS checkout payloads and SD-JWT+kb ap2.checkout_mandate verification) as well as "
                                + "RFC 9421 HTTP Message Signatures with RFC 9530 Content-Digest verification.")
                        .conversationId(conversationId)
                        .citations(List.of(AskResponse.Citation.builder()
                                .id("ucp-discovery")
                                .type("policy")
                                .title("UCP Discovery Profile")
                                .url("http://localhost:8082/.well-known/ucp")
                                .build()))
                        .confidence(0.97)
                        .build();
            }

            // Product / catalog matching
            List<Product> matched = products.values().stream()
                    .filter(p -> q.contains(p.getName().toLowerCase(Locale.ROOT))
                            || (q.contains("espresso") && p.getName().toLowerCase(Locale.ROOT).contains("espresso"))
                            || (q.contains("grinder") && p.getName().toLowerCase(Locale.ROOT).contains("grinder"))
                            || (q.contains("kettle") && p.getName().toLowerCase(Locale.ROOT).contains("kettle"))
                            || (q.contains("scale") && p.getName().toLowerCase(Locale.ROOT).contains("scale"))
                            || (q.contains("keyboard") && p.getName().toLowerCase(Locale.ROOT).contains("keyboard"))
                            || (q.contains("cup") && p.getName().toLowerCase(Locale.ROOT).contains("cup"))
                            || (q.contains("coffee") && "coffee".equals(p.getAttributes().get("category"))))
                    .toList();

            if (!matched.isEmpty()) {
                String summary = matched.stream()
                        .map(p -> p.getName() + " ($" + p.getPrice() + ", ID: " + p.getId() + ")")
                        .reduce((a, b) -> a + "; " + b)
                        .orElse("");
                return AskResponse.builder()
                        .answer("Matching products in stock: " + summary + ".")
                        .conversationId(conversationId)
                        .matchedProductIds(matched.stream().map(Product::getId).toList())
                        .citations(matched.stream()
                                .map(p -> AskResponse.Citation.builder()
                                        .id(p.getId())
                                        .type("product")
                                        .title(p.getName())
                                        .url("http://localhost:8082/ucp/v1/catalog/products/" + p.getId())
                                        .build())
                                .toList())
                        .suggestedFollowUps(List.of(
                                "Can I apply promo code WELCOME10 at checkout?",
                                "Is free in-store pickup available in San Francisco?"))
                        .confidence(0.94)
                        .build();
            }

            return AskResponse.builder()
                    .answer("Welcome to the CremaCraft UCP 2026-08-25 Storefront! We carry specialty espresso machines, "
                            + "burr grinders, gooseneck kettles, digital scales, ceramic cups, and mechanical keyboards, "
                            + "with flagship pickup locations in San Francisco, Seattle, and New York.")
                    .conversationId(conversationId)
                    .matchedProductIds(products.keySet().stream().limit(3).toList())
                    .suggestedFollowUps(List.of(
                            "What espresso equipment do you have in stock?",
                            "What are your store hours and pickup locations?",
                            "What shipping options and promo codes do you offer?"))
                    .confidence(0.85)
                    .build();
        }
    }
}

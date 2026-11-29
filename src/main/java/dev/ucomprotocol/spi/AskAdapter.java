package dev.ucomprotocol.spi;

import dev.ucomprotocol.model.AskRequest;
import dev.ucomprotocol.model.AskResponse;

/**
 * Service Provider Interface (SPI) for answering natural-language buyer questions
 * in the Universal Commerce Protocol ({@code dev.ucp.common.ask} and shopping
 * vertical Q&amp;A {@code dev.ucp.shopping.ask}) for UCP {@code 2026-08-25}.
 * <p>
 * Implementations MUST treat {@link #ask(AskRequest)} as strictly read-only with
 * respect to structured commerce resources: an {@code ask} invocation must never
 * create or mutate a cart, checkout, order, or inventory reservation.
 *
 * @see <a href="https://ucp.dev/2026-08-25/specification/common/ask/">UCP 2026-08-25 Common Ask Specification</a>
 * @see <a href="https://ucp.dev/2026-08-25/specification/shopping/ask/">UCP 2026-08-25 Shopping Ask Specification</a>
 */
@FunctionalInterface
public interface AskAdapter {

    /** Canonical UCP capability identifier for Common Ask. */
    String COMMON_ASK_CAPABILITY = "dev.ucp.common.ask";

    /** Shopping vertical Ask capability identifier. */
    String SHOPPING_ASK_CAPABILITY = "dev.ucp.shopping.ask";

    /**
     * Answers a natural-language question about the business's products, policies,
     * locations, or commerce resources.
     *
     * @param request the structured ask request containing the query and optional grounding context
     * @return the natural-language {@link AskResponse}
     */
    AskResponse ask(AskRequest request);

    /**
     * Convenience overload that answers a standalone natural-language query without
     * additional resource scoping.
     *
     * @param query the natural-language question
     * @return the natural-language {@link AskResponse}
     */
    default AskResponse ask(String query) {
        return ask(AskRequest.builder().query(query).build());
    }

    /**
     * Indicates whether this adapter supports shopping-domain Q&amp;A (such as catalog
     * product, fulfillment, discount, cart, checkout, and order policy questions) so
     * UCP discovery knows whether to advertise {@code dev.ucp.shopping.ask} alongside
     * {@code dev.ucp.common.ask}.
     *
     * @return {@code true} by default when shopping Q&amp;A is supported; {@code false}
     *         if limited to general non-shopping business inquiries
     */
    default boolean supportsShoppingAsk() {
        return true;
    }
}

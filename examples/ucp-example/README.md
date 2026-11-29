# UCP Java Sample Storefront Application

A stateful, agent-ready Spring Boot storefront built on `ucp-spring-boot-starter:0.5.0` (`UCP 2026-08-25`). It implements **all UCP 2026-08-25 shopping, Ask Q&A, physical store location, checkout extension (`fulfillment`, `discount`, `buyer_consent`), AP2 Mandate, and RFC 9421 HTTP Message Signature capabilities** across **REST, MCP Streamable HTTP, and A2A** so you can test end-to-end cryptographic agentic commerce locally with any AI agent or HTTP client.

---

## Capabilities & Transports Included

### Capabilities (`/.well-known/ucp`)
| Capability | Source | What It Does |
|---|---|---|
| `dev.ucp.common.ask` & `dev.ucp.shopping.ask` | `AskAdapter` | Grounded natural-language Q&A over products, store hours, shipping, promo codes, & AP2 |
| `dev.ucp.common.location.search` & `lookup` | `LocationAdapter` | Spatial/city/pickup search & ID lookup across 3 flagship stores (SF, Seattle, NYC) |
| `dev.ucp.shopping.catalog.search` & `lookup` | `CatalogAdapter` | Keyword & category search and SKU/ID lookup across 6 seeded products |
| `dev.ucp.shopping.cart` | `CartAdapter` | Stateful cart creation, line-item add/update/remove, live totals |
| `dev.ucp.shopping.checkout` | `CheckoutAdapter` | UCP checkout lifecycle (`READY_FOR_COMPLETE` -> `COMPLETED` / `CANCELED`) |
| `dev.ucp.shopping.fulfillment` | `ucp.extensions.fulfillment-enabled=true` | Standard Ground ($0), Express 2-Day Air ($15), and Free 2-Hour Store Pickup ($0) |
| `dev.ucp.shopping.discount` | `ucp.extensions.discount-enabled=true` | Multi-parent (`checkout` + `cart`) promo codes: `WELCOME10` (10% off) & `COFFEE20` ($20 off) |
| `dev.ucp.shopping.buyer_consent` | `ucp.extensions.buyer-consent-enabled=true` | Captures terms, privacy, and marketing consent timestamps on checkout |
| `dev.ucp.common.payment.ap2_mandate` | `ucp.ap2.enabled=true` | Detached JWS (`ap2.merchant_authorization`) over JCS checkout + `SD-JWT+kb` (`ap2.checkout_mandate`) |
| `dev.ucp.shopping.order` | `OrderAdapter` | Confirmed order creation, customer order history, order cancellation |
| `dev.ucp.common.identity_linking` | `CustomerAdapter` | Customer lookup by ID/email, creation, and profile updates |

### RFC 9421 HTTP Signatures & AP2 Toggles (`src/main/resources/application.properties`)
```properties
ucp.extensions.fulfillment-enabled=true
ucp.extensions.discount-enabled=true
ucp.extensions.buyer-consent-enabled=true

ucp.signatures.enabled=true
ucp.signatures.require-signature=false

ucp.ap2.enabled=true
ucp.ap2.key-id=storefront-ap2-2026
ucp.ap2.algorithm=ES256
ucp.ap2.require-checkout-mandate=true
```
With `ucp.signatures.require-signature=false`, unsigned agent requests work seamlessly out of the box while any request carrying `Signature` and `Signature-Input` headers is verified against RFC 9421 and RFC 9530 `Content-Digest`. Set `ucp.signatures.require-signature=true` to enforce strict HTTP message signatures on all `/ucp/*` endpoints.

### Transports Advertised
| Transport | Endpoint | Purpose |
|---|---|---|
| **UCP Discovery** | `GET http://localhost:8082/.well-known/ucp` | Canonical UCP `2026-08-25` profile, 14 capabilities/extensions, `payment_handlers`, & `keys[]` |
| **MCP (Streamable HTTP)** | `POST http://localhost:8082/ucp/mcp` | JSON-RPC 2.0 MCP server exposing 21 commerce, Ask, Location, Extension, & AP2 tools |
| **REST** | `http://localhost:8082/ucp/v1/*` | RESTful Ask, Locations, Shopping, Extensions, AP2 wallet, & RFC 9421 demo signing endpoints |
| **A2A Agent Card** | `GET http://localhost:8082/.well-known/agent-card.json` | Agent-to-Agent discovery metadata & 10 skills |

---

## Seeded Store Data

* **Demo Customer**: `cust-demo-01` (`Alex Rivera`, `alex@example.com`)
* **Flagship Pickup Locations**:
  * `loc-sf-flagship` — CremaCraft San Francisco Roastery & Flagship (`742 Market St, San Francisco, CA 94103`, pickup + curbside)
  * `loc-sea-roastery` — CremaCraft Seattle Pike Lab (`1420 1st Ave, Seattle, WA 98101`, pickup)
  * `loc-nyc-soho` — CremaCraft New York SoHo Showroom (`118 Spring St, New York, NY 10012`, pickup + curbside)
* **Promo Codes**: `WELCOME10` (10% off storewide), `COFFEE20` (\$20.00 off)
* **Products**:
  * `prod-espresso-01` (`ESP-PRO-01`) — Barista Pro Espresso Machine (\$499.00, `coffee`)
  * `prod-grinder-02` (`GRD-BURR-02`) — Conical Burr Coffee Grinder (\$149.00, `coffee`)
  * `prod-mugs-03` (`MUG-DBL-03`) — Double-Wall Ceramic Espresso Cups (\$34.00, `accessories`)
  * `prod-kettle-04` (`KTL-GNK-04`) — Precision Gooseneck Pour-Over Kettle (\$89.00, `coffee`)
  * `prod-scale-05` (`SCL-DIG-05`) — Smart Digital Coffee Scale (\$59.00, `electronics`)
  * `prod-keyboard-06` (`KBD-MECH-06`) — Wireless Mechanical Developer Keyboard (\$179.00, `electronics`)

---

## Quick Start

```bash
./gradlew -p examples/ucp-example bootRun
```

Run the automated end-to-end test suite (covers Discovery, Ask, Locations, Checkout Extensions + AP2 Mandate over updated totals, MCP 21-tool flow, and RFC 9421 permissive & strict HTTP signature verification):

```bash
./gradlew -p examples/ucp-example test
```

---

## Testing with Any AI Agent (MCP)

```bash
claude mcp add --transport http ucp-store http://localhost:8082/ucp/mcp
```

**Try these natural-language prompts:**
1. *"Ask the UCP store what promo codes and flagship pickup locations are available."*
2. *"Create a cart for `cust-demo-01` with a Barista Pro Espresso Machine, create a checkout, apply promo code `COFFEE20` with San Francisco store pickup (`loc-sf-flagship`) and accept terms, then sign an AP2 mandate and complete the order."*

---

## Manual `curl` Walkthrough (Ask, Locations, Extensions, AP2 & RFC 9421)

```bash
# 1. Ask a natural-language question
curl -s -X POST http://localhost:8082/ucp/v1/ask \
  -H "Content-Type: application/json" \
  -d '{"query":"What are your store hours and active promo codes?"}' | python3 -m json.tool

# 2. Search physical pickup locations
curl -s "http://localhost:8082/ucp/v1/locations?city=San%20Francisco" | python3 -m json.tool

# 3. Demo-sign an RFC 9421 Ed25519 HTTP request and send it with Content-Digest
SIGNED=$(curl -s -X POST http://localhost:8082/ucp/v1/signatures/demo-sign \
  -H "Content-Type: application/json" \
  -d '{"method":"POST","targetUri":"http://localhost:8082/ucp/v1/ask","body":"{\"query\":\"espresso\"}"}')
echo "$SIGNED" | python3 -m json.tool
```

# UCP Java - Spring Boot Starter

[![Maven Central](https://img.shields.io/maven-central/v/dev.ucomprotocol/ucp-spring-boot-starter.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/dev.ucomprotocol/ucp-spring-boot-starter)
[![License](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)

The **Universal Commerce Protocol (UCP)** library is a standardized, protocol-agnostic framework designed for Spring Boot. It abstracts the complexities of integrating with multiple commerce platforms (Shopify, Magento, Commercetools, etc.) into a single, unified interface.

* **Website**: [ucomprotocol.dev](https://ucomprotocol.dev)
* **Official Specification**: [ucp.dev](https://ucp.dev) (Version `2026-08-25`)
* **Javadoc Reference**: [ucomprotocol.dev/javadocs](https://ucomprotocol.dev/javadocs/)
* **Agentic Protocols Portal**: [agenticprotocols.dev/ucp.html](https://agenticprotocols.dev/ucp.html)

---

## Features

* **Unified Domain Models:** Standardized POJOs for `Product`, `Cart`, `Checkout`, `Order`, `Customer`, `AskRequest` / `AskResponse`, `StoreLocation` / `LocationSearchRequest`, `FulfillmentInfo`, `DiscountInfo`, and `BuyerConsentInfo`.
* **Natural-Language Ask & Physical Locations:** First-class `AskAdapter` (`dev.ucp.common.ask`, `dev.ucp.shopping.ask`) and `LocationAdapter` (`dev.ucp.common.location.search`, `dev.ucp.common.location.lookup`) SPIs.
* **Shopping Checkout & Cart Extensions:** Opt-in `ucp.extensions.*` support for `dev.ucp.shopping.fulfillment`, multi-parent `dev.ucp.shopping.discount`, and `dev.ucp.shopping.buyer_consent`.
* **RFC 9421 HTTP Message Signatures & RFC 9530 Content-Digest:** Built-in `HttpMessageSignatureService` and Servlet `UcpSignatureVerificationFilter` (`ucp.signatures.enabled=true`) supporting `ES256`, `ES384`, `ES512` (P1363), and `EdDSA` (`Ed25519`).
* **Configuration-Driven AP2 Mandates:** Turn on cryptographic checkout signing (`ap2.merchant_authorization`) and verifiable `SD-JWT+kb` mandate enforcement (`ap2.checkout_mandate`) with `ucp.ap2.enabled=true`.
* **Discovery Endpoint:** Exposes protocol metadata, capabilities, extensions, payment handlers, and public `EC` / `OKP` signing keys (`keys[]`) at `/.well-known/ucp` conforming to UCP specification `2026-08-25`.
* **Multi-Transport Support:** Advertise REST, MCP (Model Context Protocol), A2A (Agent-to-Agent), and Embedded OpenRPC endpoints.
* **Resilience Built-in:** Automatic circuit breaking and retries around all `CommerceAdapter` operations via `ResilientCommerceAdapter` and Resilience4j.

---

## Getting Started

### Prerequisites
* **Java 17+**
* **Spring Boot 4.x** (use version `0.0.1` for Spring Boot 3.x)

### Installation

#### Gradle (Groovy)
```groovy
dependencies {
    implementation 'dev.ucomprotocol:ucp-spring-boot-starter:0.5.0'
}
```

#### Gradle (Kotlin DSL)
```kotlin
dependencies {
    implementation("dev.ucomprotocol:ucp-spring-boot-starter:0.5.0")
}
```

#### Maven
```xml
<dependency>
    <groupId>dev.ucomprotocol</groupId>
    <artifactId>ucp-spring-boot-starter</artifactId>
    <version>0.5.0</version>
</dependency>
```

---

## Usage

Inject the `CommerceAdapter` bean into your Spring services:

```java
@Service
public class StoreService {

    private final CommerceAdapter commerceAdapter;

    public StoreService(CommerceAdapter commerceAdapter) {
        this.commerceAdapter = commerceAdapter;
    }

    public Product findProduct(String id) {
        return commerceAdapter.getCatalogAdapter()
                .getProductById(id)
                .orElseThrow(() -> new NoSuchElementException("Product not found"));
    }

    public AskResponse answerBuyerQuestion(String query) {
        return commerceAdapter.getAskAdapter().ask(query);
    }

    public List<StoreLocation> findPickupStores(String city) {
        return commerceAdapter.getLocationAdapter().searchLocations(
                LocationSearchRequest.builder().city(city).pickupOnly(true).build());
    }

    public Checkout startCheckout(Cart cart) {
        return commerceAdapter.getCheckoutAdapter()
                .createCheckout(cart);
    }
}
```

---

## Shopping Extensions & RFC 9421 HTTP Signatures (`v0.5.0`)

Enable UCP `2026-08-25` checkout/cart extensions and RFC 9421 HTTP Message Signature verification via `application.properties`:

```properties
# Opt-in UCP 2026-08-25 shopping extensions advertised at /.well-known/ucp
ucp.extensions.fulfillment-enabled=true
ucp.extensions.discount-enabled=true
ucp.extensions.buyer-consent-enabled=true

# RFC 9421 HTTP Message Signatures + RFC 9530 Content-Digest verification
ucp.signatures.enabled=true
ucp.signatures.require-signature=false
ucp.signatures.max-age-seconds=300
ucp.signatures.protected-paths[0]=/ucp/
# ucp.signatures.trusted-keys[0].kid=agent-ed25519-1
# ucp.signatures.trusted-keys[0].kty=OKP
# ucp.signatures.trusted-keys[0].crv=Ed25519
# ucp.signatures.trusted-keys[0].x=...
# ucp.signatures.trusted-keys[0].alg=EdDSA
```

* When `ucp.signatures.require-signature=false` (permissive mode), unsigned requests pass through while any request carrying `Signature` and `Signature-Input` headers is cryptographically verified (including `Content-Digest` body integrity without consuming downstream `@RequestBody` streams).
* Set `ucp.signatures.require-signature=true` (strict mode) to reject unsigned requests on `protected-paths` with HTTP `401` JSON `{"error":"signature_missing","message":"..."}`.

---

## Configuration-Driven AP2 Mandates (`dev.ucp.common.payment.ap2_mandate`)

Enable cryptographic **AP2 Mandates** directly via `application.properties`—zero adapter code changes required:

```properties
ucp.ap2.enabled=true
ucp.ap2.key-id=merchant-ap2-2026
ucp.ap2.algorithm=ES256
ucp.ap2.require-checkout-mandate=true

# Optional for production (ephemeral EC/Ed25519 key pair is generated if omitted):
# ucp.ap2.auto-generate-ephemeral-key=false
# ucp.ap2.signing-private-key=-----BEGIN PRIVATE KEY-----...
# ucp.ap2.signing-public-key=-----BEGIN PUBLIC KEY-----...
```

When `ucp.ap2.enabled=true`, UCP Java automatically:
1. Publishes `dev.ucp.common.payment.ap2_mandate` (`extends: dev.ucp.shopping.checkout`) and your merchant public JWK in top-level `keys[]` at `/.well-known/ucp`.
2. Wraps `CommerceAdapter` in `Ap2CommerceAdapter`, computing RFC 8785 JCS canonicalization (including `fulfillment`, `discounts`, and `buyerConsent` extensions) and attaching a detached JWS (`ap2.merchant_authorization`) to every `Checkout`.
3. Verifies incoming `SD-JWT+kb` (`dc+sd-jwt`) `ap2.checkout_mandate` credentials on `completeCheckout(checkoutId, ap2)`.

---

## Discovery Endpoint Configuration

Include `spring-boot-starter-webmvc` alongside UCP Java to expose `/.well-known/ucp`:

```groovy
dependencies {
    implementation 'dev.ucomprotocol:ucp-spring-boot-starter:0.5.0'
    implementation 'org.springframework.boot:spring-boot-starter-webmvc'
}
```

```properties
ucp.services.rest-endpoint=https://shop.example.com/ucp/v1
ucp.services.mcp-endpoint=https://shop.example.com/ucp/mcp
ucp.services.a2a-endpoint=https://shop.example.com/.well-known/agent-card.json
ucp.services.embedded-enabled=true
```

---

## Configuration Properties Reference

| Property | Default | Description |
|---|---|---|
| `ucp.provider` | `mock` | Active commerce provider implementation (`mock`, `shopify`, custom). |
| `ucp.endpoint` | - | Backend API endpoint URL for the provider. |
| `ucp.api-key` | - | API key for authenticating with the commerce provider. |
| `ucp.api-secret` | - | API secret or password for the commerce provider. |
| `ucp.supported-versions` | `{}` | Map of older supported UCP protocol versions to profile URIs (`ucp.supported_versions`). |
| `ucp.payment-handlers` | `{}` | Payment handler declarations keyed by reverse-domain name (`ucp.payment_handlers`). |
| `ucp.keys` | `[]` | Public signing JWKs (`EC` or `OKP`/`Ed25519`) published in top-level `keys[]` at `/.well-known/ucp`. |
| `ucp.services.rest-endpoint` | - | Advertised REST transport endpoint for `dev.ucp.shopping`. |
| `ucp.services.mcp-endpoint` | - | Advertised Model Context Protocol (MCP) endpoint. |
| `ucp.services.a2a-endpoint` | - | Advertised Agent-to-Agent (A2A) agent card URL. |
| `ucp.services.embedded-enabled` | `false` | Advertise the embedded OpenRPC shopping transport binding. |
| `ucp.extensions.fulfillment-enabled` | `false` | Advertise `dev.ucp.shopping.fulfillment` (`extends: dev.ucp.shopping.checkout`). |
| `ucp.extensions.discount-enabled` | `false` | Advertise `dev.ucp.shopping.discount` (`extends` checkout and/or cart). |
| `ucp.extensions.buyer-consent-enabled` | `false` | Advertise `dev.ucp.shopping.buyer_consent` (`extends: dev.ucp.shopping.checkout`). |
| `ucp.signatures.enabled` | `false` | Register `HttpMessageSignatureService` and Servlet `UcpSignatureVerificationFilter`. |
| `ucp.signatures.require-signature` | `false` | Reject unsigned requests on `protected-paths` with HTTP `401` (`signature_missing`). |
| `ucp.signatures.max-age-seconds` | `300` | Maximum accepted age (seconds) of RFC 9421 `created` timestamps. |
| `ucp.signatures.protected-paths` | `["/ucp/"]` | Request path prefixes guarded by `UcpSignatureVerificationFilter`. |
| `ucp.signatures.trusted-keys` | `[]` | Trusted client/platform public JWKs (`EC` or `OKP`/`Ed25519`) for RFC 9421 verification. |
| `ucp.resilience.enabled` | `true` | Automatically decorate `CommerceAdapter` beans with Resilience4j circuit breaker and retry. |
| `ucp.resilience.instance-name` | `ucp` | Resilience4j `CircuitBreaker` and `Retry` instance name. |
| `ucp.ap2.enabled` | `false` | Enable AP2 Mandates checkout signing, verification, and `/.well-known/ucp` `keys[]`. |
| `ucp.ap2.key-id` | `merchant-ap2-key-1` | Merchant signing JWK `kid`. |
| `ucp.ap2.algorithm` | `ES256` | JWA signature algorithm (`ES256`, `ES384`, `ES512`, `EdDSA`). |
| `ucp.ap2.signing-private-key` | - | PKCS#8 PEM or Base64 private key. |
| `ucp.ap2.signing-public-key` | - | X.509 PEM or Base64 public key. |
| `ucp.ap2.auto-generate-ephemeral-key` | `true` | Auto-generate an in-memory key pair when explicit keys are omitted. |
| `ucp.ap2.require-checkout-mandate` | `true` | Reject `completeCheckout` without `ap2.checkout_mandate` (`mandate_required`). |
| `ucp.ap2.verify-mandate-signature` | `true` | Cryptographically verify `SD-JWT+kb` signatures on `ap2.checkout_mandate`. |
| `ucp.ap2.allow-embedded-agent-jwk` | `false` | Accept self-contained agent JWKs in mandate headers/`cnf.jwk` for sandboxes. |
| `ucp.ap2.vp-formats` | `["dc+sd-jwt"]` | Verifiable Presentation formats advertised in `vp_formats_supported`. |
| `ucp.ap2.trusted-platform-keys` | `[]` | Pre-trusted platform/agent public JWKs (`kid`, `kty`, `crv`, `x`, `y`, `alg`). |

---

## Example Storefront & Testing with Any AI Agent

A stateful, agent-ready storefront implementing **all UCP 2026-08-25 capabilities** (`ask`, `location.search`, `location.lookup`, `catalog.search`, `catalog.lookup`, `cart`, `checkout`, `fulfillment`, `discount`, `buyer_consent`, `payment.ap2_mandate`, `order`, `identity_linking`) plus **RFC 9421 HTTP Message Signatures** across REST (`/ucp/v1`), MCP Streamable HTTP (`/ucp/mcp` with 21 tools), and A2A (`/.well-known/agent-card.json`) is located in [`examples/ucp-example`](examples/ucp-example).

```bash
./gradlew -p examples/ucp-example bootRun
claude mcp add --transport http ucp-store http://localhost:8082/ucp/mcp
```

See [`examples/ucp-example/README.md`](examples/ucp-example/README.md) for seeded flagship store locations, promo codes (`WELCOME10`, `COFFEE20`), RFC 9421 signing helpers, and `curl` walkthroughs.

---

## Changelog

### 0.5.0
* **UCP `2026-08-25` Ask Capability (`dev.ucp.common.ask` & `dev.ucp.shopping.ask`)**:
  * Added `AskRequest`, `AskResponse`, and `AskAdapter` SPI (`getAskAdapter()` on `CommerceAdapter`) with automatic discovery, Resilience4j decoration, and AP2 delegation.
* **UCP `2026-08-25` Location Search & Lookup (`dev.ucp.common.location.search` & `dev.ucp.common.location.lookup`)**:
  * Added `StoreLocation`, `LocationSearchRequest`, and `LocationAdapter` SPI (`getLocationAdapter()` on `CommerceAdapter`).
* **Shopping Checkout & Cart Extensions (`dev.ucp.shopping.fulfillment`, `dev.ucp.shopping.discount`, `dev.ucp.shopping.buyer_consent`)**:
  * Added `FulfillmentInfo`, `DiscountInfo`, and `BuyerConsentInfo` wired onto `Cart` and `Checkout` (preserved through RFC 8785 JCS canonicalization and AP2 mandates) with opt-in `ucp.extensions.*` discovery flags and multi-parent `extends` support on `discount`.
* **RFC 9421 HTTP Message Signatures & RFC 9530 `Content-Digest` (`dev.ucomprotocol.security`)**:
  * Added `HttpMessageSignatureService`, `UcpSignatureVerificationFilter` (repeatable cached-body Servlet filter supporting permissive and strict modes), `HttpSignatureException`, and `ucp.signatures.*` auto-configuration for `ES256`, `ES384`, `ES512` (P1363), and `EdDSA` (`Ed25519`).
* **Sample Storefront (`examples/ucp-example`)**:
  * Added natural-language `AskAdapter`, 3 flagship roastery `StoreLocation`s (SF, Seattle, NYC), `WELCOME10` / `COFFEE20` promo codes, shipping/pickup fulfillment options, buyer consent, RFC 9421 `/ucp/v1/signatures/demo-sign`, and 21 MCP tools.

### 0.4.0
* **Strict UCP `2026-08-25` Business Profile Schema Compliance (`ucp.json#/$defs/business_schema`)**:
  * Always emits required `ucp.payment_handlers` (alongside `ucp.services`) at `/.well-known/ucp`, configurable via `ucp.payment-handlers.*`.
  * Added `ucp.supported-versions` (`ucp.supported_versions`) and multi-parent `extends` support on `Capability`.
* **`Ed25519` (`OKP` / `EdDSA`) & Open-Vocabulary Key Support**:
  * Added RFC 8037 `OKP` (`Ed25519` / `EdDSA`) key generation, JWK serialization, mandate verification, and `ucp.keys.*`.

### 0.3.0
* Added configuration-driven **AP2 Mandates** (`dev.ucp.common.payment.ap2_mandate`), `Ap2MandateService`, `Ap2CommerceAdapter`, and RFC 8785 `JcsCanonicalizer`.

### 0.2.0
* Added `Checkout`, `CheckoutAdapter`, `ResilientCommerceAdapter`, optional WebMVC, and Gradle 9.9.1.

### 0.1.0
* Upgraded to **Spring Boot 4.1.2** and **Resilience4j 2.4.0**; aligned discovery with **UCP Specification 2026-08-25**.

### 0.0.1
* Initial release (Spring Boot 3.2, UCP 2026-01-23).

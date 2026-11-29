package dev.ucomprotocol.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Represents a natural-language Q&amp;A response in the Universal Commerce Protocol
 * ({@code dev.ucp.common.ask} and {@code dev.ucp.shopping.ask}) for UCP
 * specification version {@code 2026-08-25}.
 * <p>
 * Answers are indicative rather than authoritative over structured UCP capabilities
 * (such as Catalog, Cart, Checkout, or Order). When a query asks to mutate commerce
 * state, the response states that no state change occurred and may include an
 * informational message with code {@link #OPERATION_NOT_PERFORMED_CODE}.
 *
 * @see <a href="https://ucp.dev/2026-08-25/specification/common/ask/">UCP 2026-08-25 Common Ask Specification</a>
 * @see <a href="https://ucp.dev/2026-08-25/specification/shopping/ask/">UCP 2026-08-25 Shopping Ask Specification</a>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AskResponse {

    /**
     * Well-known informational message code defined by {@code dev.ucp.common.ask}
     * when a query requests a state-changing operation outside the read-only Ask boundary.
     */
    public static final String OPERATION_NOT_PERFORMED_CODE = "operation_not_performed";

    /** Plain-text answer authored by the business. */
    private String answer;

    /**
     * Optional multi-format UCP answer representation ({@code plain}, {@code markdown},
     * {@code html}) conforming to {@code schemas/common/types/description.json}.
     */
    private AnswerContent formattedAnswer;

    /** Optional business-issued conversation token for multi-turn continuation. */
    private AskRequest.Conversation conversation;

    /** Optional shorthand conversation identifier for multi-turn continuation. */
    private String conversationId;

    /** Optional citations or source references backing the answer. */
    private List<Citation> citations;

    /**
     * Optional UCP related links ({@code schemas/common/types/link.json}) pointing to
     * referenced products, locations, or policy pages.
     */
    private List<Link> links;

    /**
     * Optional UCP informational, warning, or error messages
     * ({@code schemas/common/types/message.json}) accompanying the answer.
     */
    private List<Message> messages;

    /** Optional suggested follow-up questions for the buyer or agent. */
    private List<String> suggestedFollowUps;

    /** Optional identifiers of catalog products matched or referenced in the answer. */
    private List<String> matchedProductIds;

    /** Optional confidence score in the range {@code [0.0, 1.0]} for the generated answer. */
    private Double confidence;

    /** Optional extensible metadata map associated with the answer. */
    private Map<String, Object> metadata;

    /**
     * Resolves a UCP-compliant {@link AnswerContent} object, preferring
     * {@link #formattedAnswer} when populated and falling back to wrapping
     * {@link #answer} as {@code plain} text.
     *
     * @return the resolved {@link AnswerContent}, or {@code null} if neither is set
     */
    public AnswerContent toAnswerContent() {
        if (formattedAnswer != null) {
            if (formattedAnswer.getPlain() == null && answer != null) {
                return AnswerContent.builder()
                        .plain(answer)
                        .markdown(formattedAnswer.getMarkdown())
                        .html(formattedAnswer.getHtml())
                        .build();
            }
            return formattedAnswer;
        }
        if (answer != null) {
            return AnswerContent.builder().plain(answer).build();
        }
        return null;
    }

    /**
     * Multi-format text content conforming to {@code schemas/common/types/description.json},
     * where {@code plain} is required on the UCP wire format and {@code markdown}/{@code html}
     * are optional alternative encodings.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AnswerContent {

        /** Required plain-text fallback encoding of the answer. */
        private String plain;

        /** Optional Markdown-formatted encoding of the answer. */
        private String markdown;

        /** Optional HTML-formatted encoding of the answer (must be sanitized by consumers). */
        private String html;
    }

    /**
     * Source citation or reference grounding an {@link AskResponse}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Citation {

        /** Display title of the cited source or resource. */
        private String title;

        /** Canonical URL pointing to the cited source or policy page. */
        private String url;

        /**
         * Classifier for the citation (e.g., {@code product}, {@code refund_policy},
         * {@code shipping_policy}, {@code faq}).
         */
        private String type;

        /** Optional UCP resource identifier or Global ID (GID) when the source is addressable. */
        private String id;

        /** Optional excerpt or passage supporting the answer. */
        private String snippet;
    }

    /**
     * UCP related resource or policy link conforming to {@code schemas/common/types/link.json}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Link {

        /**
         * Required link classifier (well-known values include {@code privacy_policy},
         * {@code terms_of_service}, {@code refund_policy}, {@code shipping_policy},
         * {@code faq}, or domain types such as {@code product}).
         */
        private String type;

        /** Required target URI for the linked content. */
        private String url;

        /** Optional human-readable display title for the link. */
        private String title;

        /** Optional UCP Global ID (GID) or resource identifier when linking an addressable resource. */
        private String id;
    }

    /**
     * UCP diagnostic, warning, or informational message conforming to
     * {@code schemas/common/types/message.json}.
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Message {

        /** Required discriminator: {@code info}, {@code warning}, or {@code error}. */
        private String type;

        /** Machine-readable message code (e.g., {@code operation_not_performed}, {@code not_found}). */
        private String code;

        /** Human-readable message text. */
        private String content;

        /** Optional content encoding ({@code plain} or {@code markdown}). */
        @JsonProperty("content_type")
        private String contentType;

        /** Optional RFC 9535 JSONPath identifying the related request component. */
        private String path;

        /**
         * Error severity when {@code type} is {@code error} (e.g., {@code recoverable},
         * {@code requires_buyer_input}, {@code requires_buyer_review}, {@code unrecoverable}).
         */
        private String severity;

        /**
         * Warning presentation hint when {@code type} is {@code warning} (e.g.,
         * {@code disclosure} for mandatory regulatory or safety notices).
         */
        private String presentation;
    }
}

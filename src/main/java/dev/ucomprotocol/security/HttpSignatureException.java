package dev.ucomprotocol.security;

import java.util.Objects;

/**
 * Exception raised when RFC 9421 HTTP Message Signature or RFC 9530
 * {@code Content-Digest} verification fails on a UCP HTTP message.
 * <p>
 * Carries a canonical UCP {@code 2026-08-25} error code (such as
 * {@link #SIGNATURE_MISSING}, {@link #SIGNATURE_INVALID},
 * {@link #DIGEST_MISMATCH}, {@link #SIGNATURE_EXPIRED},
 * {@link #KEY_NOT_FOUND}, or {@link #ALGORITHM_UNSUPPORTED}) together with the
 * corresponding HTTP response status code.
 */
public class HttpSignatureException extends RuntimeException {

    /** Required {@code Signature} or {@code Signature-Input} header is absent. */
    public static final String SIGNATURE_MISSING = "signature_missing";

    /** Cryptographic signature verification, syntax parsing, or component coverage failed. */
    public static final String SIGNATURE_INVALID = "signature_invalid";

    /** Request or response body bytes do not match the {@code Content-Digest} header. */
    public static final String DIGEST_MISMATCH = "digest_mismatch";

    /** Signature {@code expires} timestamp has passed. */
    public static final String SIGNATURE_EXPIRED = "signature_expired";

    /** Referenced {@code keyid} was not found in the trusted JWK registry. */
    public static final String KEY_NOT_FOUND = "key_not_found";

    /** Signature or key uses an unsupported cryptographic algorithm or curve. */
    public static final String ALGORITHM_UNSUPPORTED = "algorithm_unsupported";

    private final String errorCode;
    private final int httpStatus;

    /**
     * Creates a new {@link HttpSignatureException} with the default HTTP status
     * mapped from the given UCP error code.
     *
     * @param errorCode canonical UCP signature error code
     * @param message   descriptive detail message
     */
    public HttpSignatureException(String errorCode, String message) {
        this(errorCode, defaultHttpStatus(errorCode), message);
    }

    /**
     * Creates a new {@link HttpSignatureException} with a root cause and the
     * default HTTP status mapped from the given UCP error code.
     *
     * @param errorCode canonical UCP signature error code
     * @param message   descriptive detail message
     * @param cause     underlying cause
     */
    public HttpSignatureException(String errorCode, String message, Throwable cause) {
        this(errorCode, defaultHttpStatus(errorCode), message, cause);
    }

    /**
     * Creates a new {@link HttpSignatureException} with an explicit HTTP status code.
     *
     * @param errorCode  canonical UCP signature error code
     * @param httpStatus HTTP status code to return (e.g., {@code 400} or {@code 401})
     * @param message    descriptive detail message
     */
    public HttpSignatureException(String errorCode, int httpStatus, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.httpStatus = httpStatus;
    }

    /**
     * Creates a new {@link HttpSignatureException} with an explicit HTTP status
     * code and underlying cause.
     *
     * @param errorCode  canonical UCP signature error code
     * @param httpStatus HTTP status code to return (e.g., {@code 400} or {@code 401})
     * @param message    descriptive detail message
     * @param cause      underlying cause
     */
    public HttpSignatureException(String errorCode, int httpStatus, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode must not be null");
        this.httpStatus = httpStatus;
    }

    /**
     * Returns the canonical UCP snake_case error code for this failure.
     *
     * @return structured error code (e.g., {@code signature_invalid})
     */
    public String getErrorCode() {
        return errorCode;
    }

    /**
     * Returns the HTTP response status code associated with this error.
     *
     * @return HTTP status code ({@code 400} for digest/algorithm errors, {@code 401} for auth/signature errors)
     */
    public int getHttpStatus() {
        return httpStatus;
    }

    private static int defaultHttpStatus(String code) {
        if (DIGEST_MISMATCH.equals(code) || ALGORITHM_UNSUPPORTED.equals(code)) {
            return 400;
        }
        return 401;
    }
}

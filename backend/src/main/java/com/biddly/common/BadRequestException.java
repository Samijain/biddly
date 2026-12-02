package com.biddly.common;

/** Mapped to HTTP 400: the request itself asks for something the API doesn't offer, such as a private status filter. */
public class BadRequestException extends RuntimeException {

    private final String code;

    public BadRequestException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}

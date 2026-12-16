package com.uniservice.auth.service;

/** Sign-in refused because of a temporary lockout or too many requests; mapped to HTTP 429 with this message. */
public class AccountLockedException extends RuntimeException {
    public AccountLockedException(String message) {
        super(message);
    }
}

package com.example.demo.exception;

public class RefreshRejectedException extends RuntimeException {

    public RefreshRejectedException() {
        super("Refresh token is invalid, expired, used or revoked");
    }
}

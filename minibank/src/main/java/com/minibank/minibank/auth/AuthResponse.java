package com.minibank.minibank.auth;

public record AuthResponse(
        String token,
        String tokenType,
        long expiresInMinutes
) {
    public AuthResponse(String token, long expiresInMinutes) {
        this(token, "Bearer", expiresInMinutes);
    }
}
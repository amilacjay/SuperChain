package com.superchain.shared.security;

import java.time.Instant;
import java.util.List;

public record JwtClaims(
        String subject,
        String email,
        List<String> roles,
        String issuer,
        Instant issuedAt,
        Instant expiresAt
) {}

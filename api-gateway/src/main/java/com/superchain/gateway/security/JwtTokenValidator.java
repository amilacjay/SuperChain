package com.superchain.gateway.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jwt.SignedJWT;
import com.superchain.shared.security.JwtClaims;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;

@Component
public class JwtTokenValidator {

    private static final Logger log = LoggerFactory.getLogger(JwtTokenValidator.class);

    private static final String EXPECTED_ISSUER   = "superchain";
    private static final String EXPECTED_AUDIENCE = "superchain-api";

    private final RSAPublicKey publicKey;

    public JwtTokenValidator(@Value("${jwt.public-key}") String publicKeyPem) {
        try {
            // Support both real newlines and literal \n (from .env single-line format)
            // Strip PEM headers then remove all whitespace to get raw base64
            String stripped = publicKeyPem
                    .replace("\\n", "\n")
                    .replace("-----BEGIN PUBLIC KEY-----", "")
                    .replace("-----END PUBLIC KEY-----", "")
                    .replaceAll("\\s+", "");
            byte[] keyBytes = Base64.getDecoder().decode(stripped);
            this.publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(keyBytes));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load JWT public key", e);
        }
    }

    public JwtClaims validate(String token) {
        try {
            var signedJwt = SignedJWT.parse(token);

            // Verify algorithm is RS256
            if (!JWSAlgorithm.RS256.equals(signedJwt.getHeader().getAlgorithm())) {
                throw new JwtValidationException("Unsupported JWT algorithm: " + signedJwt.getHeader().getAlgorithm());
            }

            // Verify signature
            var verifier = new RSASSAVerifier(publicKey);
            if (!signedJwt.verify(verifier)) {
                throw new JwtValidationException("Invalid JWT signature");
            }

            var claims = signedJwt.getJWTClaimsSet();

            // Verify expiry
            if (claims.getExpirationTime() == null || claims.getExpirationTime().before(new Date())) {
                throw new JwtValidationException("JWT token has expired");
            }

            // Verify issuer
            if (!EXPECTED_ISSUER.equals(claims.getIssuer())) {
                throw new JwtValidationException("Invalid JWT issuer: " + claims.getIssuer());
            }

            // Verify audience
            if (claims.getAudience() == null || !claims.getAudience().contains(EXPECTED_AUDIENCE)) {
                throw new JwtValidationException("Invalid JWT audience");
            }

            List<?> rawRoles = claims.getListClaim("roles");
            List<String> roles = rawRoles != null
                    ? rawRoles.stream().map(Object::toString).toList()
                    : List.of();

            return new JwtClaims(
                    claims.getSubject(),
                    claims.getStringClaim("email"),
                    roles,
                    EXPECTED_ISSUER,
                    claims.getIssueTime() != null ? claims.getIssueTime().toInstant() : Instant.now(),
                    claims.getExpirationTime().toInstant()
            );

        } catch (ParseException e) {
            throw new JwtValidationException("Malformed JWT token", e);
        } catch (JwtValidationException e) {
            throw e;
        } catch (Exception e) {
            log.warn("JWT validation error: {}", e.getMessage());
            throw new JwtValidationException("JWT validation failed: " + e.getMessage(), e);
        }
    }
}

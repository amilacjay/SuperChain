package com.superchain.gateway.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtTokenValidatorTest {

    static RSAPrivateKey privateKey;
    static String publicKeyPem;

    @BeforeAll
    static void setUp() throws Exception {
        var keyPairGen = KeyPairGenerator.getInstance("RSA");
        keyPairGen.initialize(2048);
        var keyPair = keyPairGen.generateKeyPair();
        privateKey = (RSAPrivateKey) keyPair.getPrivate();
        var pubKey = (RSAPublicKey) keyPair.getPublic();

        // Convert public key to PEM for JwtTokenValidator constructor
        var encoded = java.util.Base64.getEncoder().encodeToString(pubKey.getEncoded());
        publicKeyPem = "-----BEGIN PUBLIC KEY-----\n" + encoded + "\n-----END PUBLIC KEY-----";
    }

    private String createToken(String subject, String issuer, String audience,
                               Date issuedAt, Date expiration) throws Exception {
        var signer  = new RSASSASigner(privateKey);
        var claims  = new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer(issuer)
                .audience(audience)
                .issueTime(issuedAt)
                .expirationTime(expiration)
                .claim("email", "user@superchain.com")
                .claim("roles", List.of("ROLE_USER"))
                .build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(signer);
        return jwt.serialize();
    }

    @Test
    void validToken_returnsClaims() throws Exception {
        var validator = new JwtTokenValidator(publicKeyPem);
        var now    = new Date();
        var expiry = new Date(now.getTime() + 3600_000);
        var token  = createToken("user-123", "superchain", "superchain-api", now, expiry);

        var claims = validator.validate(token);

        assertThat(claims.subject()).isEqualTo("user-123");
        assertThat(claims.email()).isEqualTo("user@superchain.com");
        assertThat(claims.roles()).contains("ROLE_USER");
    }

    @Test
    void expiredToken_throwsJwtValidationException() throws Exception {
        var validator = new JwtTokenValidator(publicKeyPem);
        var past   = new Date(System.currentTimeMillis() - 3600_000);
        var pastEx = new Date(System.currentTimeMillis() - 1800_000);
        var token  = createToken("user-123", "superchain", "superchain-api", past, pastEx);

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(JwtValidationException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void wrongIssuer_throwsJwtValidationException() throws Exception {
        var validator = new JwtTokenValidator(publicKeyPem);
        var now    = new Date();
        var expiry = new Date(now.getTime() + 3600_000);
        var token  = createToken("user-123", "wrong-issuer", "superchain-api", now, expiry);

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(JwtValidationException.class)
                .hasMessageContaining("issuer");
    }

    @Test
    void tokenSignedWithWrongKey_throwsJwtValidationException() throws Exception {
        var validator = new JwtTokenValidator(publicKeyPem);

        // Sign with a different private key
        var keyPairGen = KeyPairGenerator.getInstance("RSA");
        keyPairGen.initialize(2048);
        var otherKeyPair = keyPairGen.generateKeyPair();
        var otherSigner  = new RSASSASigner((RSAPrivateKey) otherKeyPair.getPrivate());

        var now    = new Date();
        var expiry = new Date(now.getTime() + 3600_000);
        var claims = new JWTClaimsSet.Builder()
                .subject("user-123").issuer("superchain").audience("superchain-api")
                .issueTime(now).expirationTime(expiry).build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(otherSigner);
        var token = jwt.serialize();

        assertThatThrownBy(() -> validator.validate(token))
                .isInstanceOf(JwtValidationException.class)
                .hasMessageContaining("signature");
    }

    @Test
    void malformedToken_throwsJwtValidationException() {
        var validator = new JwtTokenValidator(publicKeyPem);

        assertThatThrownBy(() -> validator.validate("not.a.valid.jwt"))
                .isInstanceOf(JwtValidationException.class);
    }
}

package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.web.reactive.server.WebTestClient;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.OrganizationsClientPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Validación real del JWT (SEC-004, SEC-023): a diferencia de las pruebas con
 * {@code mockJwt()}, aquí el token viaja firmado en la cabecera y pasa por un
 * decoder Nimbus con firma RSA, issuer y expiración, igual que con Keycloak.
 * Solo cambia de dónde sale la clave pública: un par generado para la prueba
 * en vez del JWKS del realm.
 */
@SpringBootTest(properties = {
        "notifications.poll-initial-delay-ms=3600000",
        "management.health.r2dbc.enabled=false"
})
@AutoConfigureWebTestClient
class JwtValidationSecurityTest {

    static final String ISSUER = "https://idp.example.test/realms/PRS04";
    static final String PLATFORM_CLIENT = "sigrc-backend";
    static final KeyPair TRUSTED_KEYS = rsaKeyPair();
    static final KeyPair FOREIGN_KEYS = rsaKeyPair();

    @TestConfiguration
    static class TrustedIssuerConfig {

        @Bean
        @Primary
        ReactiveJwtDecoder testJwtDecoder() {
            NimbusReactiveJwtDecoder decoder = NimbusReactiveJwtDecoder
                    .withPublicKey((RSAPublicKey) TRUSTED_KEYS.getPublic())
                    .build();
            // El mismo validador que producción: vencimiento, issuer y audiencia.
            decoder.setJwtValidator(SecurityConfig.tokenValidator(ISSUER, List.of(PLATFORM_CLIENT)));
            return decoder;
        }
    }

    @Autowired
    private WebTestClient webTestClient;

    @MockBean
    private NotificationRepositoryPort notificationRepository;

    @MockBean
    private SweepSourcesUseCase sweepSources;

    @MockBean
    private OrganizationsClientPort organizationsClient;

    @BeforeEach
    void setUp() {
        when(sweepSources.sweepForReaderIfDue(any())).thenReturn(Mono.empty());
        when(organizationsClient.fetchAll()).thenReturn(Flux.empty());
        when(notificationRepository.findActiveForRole(anyString(), any(), anyString(), anyInt()))
                .thenReturn(Flux.empty());
    }

    @Test
    @DisplayName("un token vigente, del issuer configurado y firmado por el realm entra (200)")
    void validTokenIsAccepted() {
        String token = token(TRUSTED_KEYS, ISSUER, Instant.now().plus(5, ChronoUnit.MINUTES));

        get(token).expectStatus().isOk();
    }

    @Test
    @DisplayName("un token vencido responde 401")
    void expiredTokenIsRejected() {
        String token = token(TRUSTED_KEYS, ISSUER, Instant.now().minus(10, ChronoUnit.MINUTES));

        get(token).expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("un token de otro issuer (p. ej. el realm de desarrollo) responde 401")
    void wrongIssuerIsRejected() {
        String token = token(TRUSTED_KEYS, "http://localhost:8080/realms/PRS04",
                Instant.now().plus(5, ChronoUnit.MINUTES));

        get(token).expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("un token firmado con otra clave responde 401")
    void foreignSignatureIsRejected() {
        String token = token(FOREIGN_KEYS, ISSUER, Instant.now().plus(5, ChronoUnit.MINUTES));

        get(token).expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("un token malformado responde 401 y la respuesta no lo repite")
    void malformedTokenIsRejectedWithoutEcho() {
        String token = "no-es-un-jwt.abc.def";

        byte[] body = get(token).expectStatus().isUnauthorized()
                .expectBody().returnResult().getResponseBodyContent();

        assertThat(body == null ? "" : new String(body)).doesNotContain(token);
    }

    // ── Audiencia (SEC-004-D) ───────────────────────────────────────────────

    @Test
    @DisplayName("un token válido del realm emitido para otro cliente responde 401")
    void tokenForAnotherClientIsRejected() {
        String token = token(TRUSTED_KEYS, ISSUER, Instant.now().plus(5, ChronoUnit.MINUTES),
                "otra-aplicacion", List.of("account"));

        get(token).expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("un token sin azp ni aud no demuestra para quién fue emitido: 401")
    void tokenWithoutAudienceIsRejected() {
        String token = token(TRUSTED_KEYS, ISSUER, Instant.now().plus(5, ChronoUnit.MINUTES), null, null);

        get(token).expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("un token con el cliente de la plataforma en aud entra aunque azp sea otro")
    void tokenWithPlatformAudienceIsAccepted() {
        String token = token(TRUSTED_KEYS, ISSUER, Instant.now().plus(5, ChronoUnit.MINUTES),
                "otra-aplicacion", List.of("account", PLATFORM_CLIENT));

        get(token).expectStatus().isOk();
    }

    @Test
    @DisplayName("la cuenta de servicio del propio microservicio no puede llamarlo: 401")
    void ownServiceAccountIsRejected() {
        String token = token(TRUSTED_KEYS, ISSUER, Instant.now().plus(5, ChronoUnit.MINUTES),
                "vg-ms-notifications", null);

        get(token).expectStatus().isUnauthorized();
    }

    private WebTestClient.ResponseSpec get(String token) {
        return webTestClient.get().uri("/api/v1/notifications/mine")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange();
    }

    private static String token(KeyPair keys, String issuer, Instant expiresAt) {
        return token(keys, issuer, expiresAt, PLATFORM_CLIENT, null);
    }

    private static String token(KeyPair keys, String issuer, Instant expiresAt, String azp, List<String> audience) {
        try {
            JWTClaimsSet.Builder builder = new JWTClaimsSet.Builder();
            if (azp != null) {
                builder.claim("azp", azp);
            }
            if (audience != null) {
                builder.audience(audience);
            }
            JWTClaimsSet claims = builder
                    .issuer(issuer)
                    .subject("sub-doctor")
                    .issueTime(Date.from(expiresAt.minus(30, ChronoUnit.MINUTES)))
                    .expirationTime(Date.from(expiresAt))
                    .claim("organizationId", "org-1")
                    .claim("realm_access", Map.of("roles", List.of("DOCTOR")))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner(keys.getPrivate()));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static KeyPair rsaKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}

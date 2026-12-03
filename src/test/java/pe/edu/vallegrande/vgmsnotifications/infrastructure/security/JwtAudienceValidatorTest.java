package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtAudienceValidatorTest {

    private final JwtAudienceValidator validator = new JwtAudienceValidator(List.of(" sigrc-backend ", ""));

    @Test
    @DisplayName("acepta por azp o por aud, y rechaza cualquier otro cliente")
    void acceptsOnlyPlatformClients() {
        assertThat(validator.validate(jwt("sigrc-backend")).hasErrors()).isFalse();
        assertThat(validator.validate(jwt(null, "account", "sigrc-backend")).hasErrors()).isFalse();
        assertThat(validator.validate(jwt("otra-aplicacion", "account")).hasErrors()).isTrue();
        assertThat(validator.validate(jwt(null)).hasErrors()).isTrue();
    }

    @Test
    @DisplayName("el error no revela qué clientes acepta el servicio")
    void errorDoesNotLeakConfiguration() {
        assertThat(validator.validate(jwt("otra-aplicacion")).getErrors())
                .allSatisfy(error -> assertThat(error.getDescription()).doesNotContain("sigrc-backend"));
    }

    @Test
    @DisplayName("sin clientes configurados no arranca: la audiencia no puede quedar abierta")
    void requiresAtLeastOneClient() {
        assertThatThrownBy(() -> new JwtAudienceValidator(Arrays.asList(" ", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new JwtAudienceValidator(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Jwt jwt(String azp, String... audience) {
        Jwt.Builder builder = Jwt.withTokenValue("t").header("alg", "RS256").subject("u-1")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if (azp != null) {
            builder.claim("azp", azp);
        }
        if (audience.length > 0) {
            builder.audience(List.of(audience));
        }
        return builder.build();
    }
}

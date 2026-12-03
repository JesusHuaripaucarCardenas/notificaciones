package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Audiencia del JWT (SEC-004-D): el token tiene que haber sido emitido para uno
 * de los clientes de la plataforma que llaman a este servicio.
 *
 * <p>Se acepta si {@code aud} incluye alguno de esos clientes o si {@code azp}
 * (el cliente al que Keycloak le entregó el token, OIDC Core §2) es uno de
 * ellos. Las dos formas son necesarias porque Keycloak solo pone en {@code aud}
 * los clientes con un audience mapper o con roles de cliente del usuario, pero
 * siempre informa {@code azp}. Un token del mismo realm emitido para otro
 * cliente (otra aplicación, una cuenta de servicio) se rechaza con 401 aunque
 * su firma, issuer y vencimiento sean válidos.</p>
 */
public final class JwtAudienceValidator implements OAuth2TokenValidator<Jwt> {

    static final String AUTHORIZED_PARTY = "azp";

    private static final OAuth2Error INVALID_AUDIENCE = new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN,
            "El token no fue emitido para este servicio", null);

    private final Set<String> allowedClients;

    public JwtAudienceValidator(Collection<String> allowedClients) {
        this.allowedClients = allowedClients == null ? Set.of() : allowedClients.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(client -> !client.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        if (this.allowedClients.isEmpty()) {
            throw new IllegalArgumentException("Se requiere al menos un cliente permitido para validar la audiencia");
        }
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        List<String> audience = jwt.getAudience();
        boolean inAudience = audience != null && audience.stream().anyMatch(allowedClients::contains);
        String authorizedParty = jwt.getClaimAsString(AUTHORIZED_PARTY);
        boolean issuedForPlatform = authorizedParty != null && allowedClients.contains(authorizedParty);
        return inAudience || issuedForPlatform
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(INVALID_AUDIENCE);
    }
}

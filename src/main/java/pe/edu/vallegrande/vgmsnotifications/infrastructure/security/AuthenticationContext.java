package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import reactor.core.publisher.Mono;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resuelve quién hace la petición a partir de su JWT: usuario, roles por los que
 * recibe notificaciones y organización (tenant) a la que queda acotado.
 *
 * <p>Vive en infraestructura porque depende de Spring Security y del formato de
 * claims de Keycloak; los controllers solo delegan en él.</p>
 */
@Component
public class AuthenticationContext {

    /** Ids de usuario válidos: ObjectId de vg-ms-users o UUID de Keycloak. */
    private static final Pattern USER_ID_FORMAT = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

    /**
     * @param requestedOrganizationId organización pedida por header; solo se respeta
     *                                para SUPER_ADMIN, el resto queda atado a la de su token
     */
    public Mono<RequestIdentity> resolve(String requestedOrganizationId) {
        return currentJwt().map(jwt -> new RequestIdentity(
                jwt.getSubject(),
                targetUserIds(jwt),
                notificationRoles(jwt),
                organizationScope(jwt, requestedOrganizationId),
                displayName(jwt),
                mainRole(jwt)));
    }

    /**
     * Nombre con el que se le atribuye una acción a esta persona: nombre de
     * pila y apellidos, "Geovani Sandoval Rosales".
     *
     * <p>Keycloak guarda los dos apellidos juntos en {@code lastName}, así que
     * {@code given_name} + {@code family_name} ya da la forma que se quiere
     * mostrar. Si el realm no tiene ese dato completo se cae a {@code name} y,
     * en último término, al usuario: una notificación firmada con el usuario se
     * entiende; una sin firmar, no.</p>
     */
    public String displayName(Jwt jwt) {
        String givenName = claimAsText(jwt, Constants.CLAIM_GIVEN_NAME);
        String familyName = claimAsText(jwt, Constants.CLAIM_FAMILY_NAME);
        if (!givenName.isBlank() && !familyName.isBlank()) {
            return givenName + " " + familyName;
        }
        String fullName = claimAsText(jwt, Constants.CLAIM_NAME);
        if (!fullName.isBlank()) {
            return fullName;
        }
        String partial = !givenName.isBlank() ? givenName : familyName;
        return !partial.isBlank() ? partial : claimAsText(jwt, Constants.CLAIM_PREFERRED_USERNAME);
    }

    /**
     * Rol con el que se muestra a quien actúa. Si tiene varios se queda con el
     * de mayor alcance (ver {@code Constants.APP_ROLES}), y devuelve vacío si
     * solo trae los roles internos de Keycloak.
     */
    public String mainRole(Jwt jwt) {
        List<String> roles = realmRoles(jwt);
        return Constants.APP_ROLES.stream()
                .filter(roles::contains)
                .findFirst()
                .orElse("");
    }

    private String claimAsText(Jwt jwt, String claim) {
        Object value = jwt.getClaims().get(claim);
        if (value instanceof Collection<?> values && !values.isEmpty()) {
            value = values.iterator().next();
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    public Mono<Jwt> currentJwt() {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(JwtAuthenticationToken::getToken);
    }

    /**
     * Tenant de la petición. SUPER_ADMIN puede elegir organización con el header
     * {@code X-Organization-Id} (o no enviarlo para ver todas); el resto queda atado a
     * la organización de su token y no puede cambiarla.
     */
    public String organizationScope(Jwt jwt, String requestedOrganizationId) {
        if (realmRoles(jwt).contains(Constants.ROLE_SUPER_ADMIN)) {
            return requestedOrganizationId;
        }
        Object claim = jwt.getClaims().get(Constants.CLAIM_ORGANIZATION_ID);
        if (claim instanceof Collection<?> values && !values.isEmpty()) {
            claim = values.iterator().next();
        }
        if (claim == null) {
            Object organization = jwt.getClaims().get("org");
            if (organization instanceof Map<?, ?> organizationClaim) {
                claim = organizationClaim.get("id");
            }
        }
        if (claim == null || String.valueOf(claim).isBlank()) {
            throw ForbiddenOperationException.withoutOrganization();
        }
        return String.valueOf(claim);
    }

    /**
     * Identificadores con los que una notificación puede estar dirigida a esta
     * persona (SEC-004). El principal es siempre el {@code sub} del token.
     *
     * <p>ms-appointments guarda en {@code doctorId} el {@code userId} de
     * vg-ms-users, que no es el {@code sub}. Ese id llega como claim
     * {@code userId} dentro del mismo JWT firmado por Keycloak (lo pone un
     * mapper del realm a partir de un atributo que solo administra
     * vg-ms-users); nunca se toma de un header, query o cuerpo. Aun así se
     * valida antes de aceptarlo como alias del usuario autenticado
     * ({@link #linkedUserId(Jwt)}): si el claim es ambiguo o malformado se
     * descarta y la identidad queda reducida al {@code sub}.</p>
     */
    public List<String> targetUserIds(Jwt jwt) {
        Set<String> ids = new LinkedHashSet<>();
        if (jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
            ids.add(jwt.getSubject());
        }
        linkedUserId(jwt).ifPresent(ids::add);
        return List.copyOf(ids);
    }

    /**
     * Alias de vg-ms-users del usuario autenticado, solo si el token lo trae
     * de forma inequívoca: un único valor de texto con formato de id, y un
     * {@code sub} presente al que queda ligado. Una lista con varios valores
     * (contradictoria) o un valor con otro formato no se acepta.
     */
    public Optional<String> linkedUserId(Jwt jwt) {
        if (jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            return Optional.empty();
        }
        Object claim = jwt.getClaims().get(Constants.CLAIM_USER_ID);
        if (claim instanceof Collection<?> values) {
            if (values.size() != 1) {
                return Optional.empty();
            }
            claim = values.iterator().next();
        }
        if (!(claim instanceof String value) || !USER_ID_FORMAT.matcher(value).matches()) {
            return Optional.empty();
        }
        return Optional.of(value);
    }

    /**
     * Roles por los que esta persona recibe notificaciones: las notificaciones se
     * dirigen a ADMIN y DOCTOR, y MANAGER (jefatura de Cáritas) ve además todo lo
     * dirigido a ADMIN.
     *
     * <p>SUPER_ADMIN queda fuera: administra la plataforma —organizaciones y
     * usuarios— y no la operación de ninguna sede, así que no recibe ninguna
     * notificación. Devolver la lista vacía significa justamente eso, y es lo que
     * consulta {@code RequestIdentity#receivesNotifications()}.</p>
     */
    public List<String> notificationRoles(Jwt jwt) {
        Set<String> roles = new LinkedHashSet<>(realmRoles(jwt));
        if (roles.contains(Constants.ROLE_SUPER_ADMIN)) {
            return List.of();
        }
        if (roles.contains(Constants.ROLE_MANAGER)) {
            roles.add(Constants.ROLE_ADMIN);
        }
        return List.copyOf(roles);
    }

    @SuppressWarnings("unchecked")
    public List<String> realmRoles(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaim(Constants.CLAIM_REALM_ACCESS);
        if (realmAccess == null || realmAccess.get(Constants.CLAIM_ROLES) == null) {
            return List.of();
        }
        return ((Collection<String>) realmAccess.get(Constants.CLAIM_ROLES)).stream()
                .map(String::toUpperCase)
                .toList();
    }
}

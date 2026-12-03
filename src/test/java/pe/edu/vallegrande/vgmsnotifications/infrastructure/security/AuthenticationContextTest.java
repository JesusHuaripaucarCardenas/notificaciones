package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthenticationContextTest {

    private final AuthenticationContext context = new AuthenticationContext();

    private Jwt jwt(Map<String, Object> claims) {
        Jwt.Builder builder = Jwt.withTokenValue("token").header("alg", "none").subject("u-1");
        claims.forEach(builder::claim);
        return builder.build();
    }

    private Jwt jwtWithRoles(String... roles) {
        return jwt(Map.of(
                "realm_access", Map.of("roles", List.of(roles)),
                "organizationId", "org-del-token"));
    }

    @Test
    @DisplayName("los roles del realm se normalizan a mayúsculas")
    void realmRolesAreUpperCased() {
        assertThat(context.realmRoles(jwtWithRoles("admin", "doctor")))
                .containsExactly("ADMIN", "DOCTOR");
    }

    @Test
    @DisplayName("sin claim realm_access la lista de roles queda vacía")
    void missingRealmAccess() {
        assertThat(context.realmRoles(jwt(Map.of("organizationId", "org-1")))).isEmpty();
        assertThat(context.realmRoles(jwt(Map.of("realm_access", Map.of("otro", "x"))))).isEmpty();
    }

    @Test
    @DisplayName("MANAGER recibe además lo dirigido a ADMIN")
    void managerAlsoSeesAdminNotifications() {
        assertThat(context.notificationRoles(jwtWithRoles("MANAGER"))).contains("MANAGER", "ADMIN");
        assertThat(context.notificationRoles(jwtWithRoles("DOCTOR"))).containsExactly("DOCTOR");
    }

    @Test
    @DisplayName("SUPER_ADMIN no recibe notificaciones: se queda sin roles de notificación")
    void superAdminReceivesNothing() {
        assertThat(context.notificationRoles(jwtWithRoles("SUPER_ADMIN"))).isEmpty();
        // Aunque el mismo token traiga roles de operación, administrar la plataforma manda.
        assertThat(context.notificationRoles(jwtWithRoles("SUPER_ADMIN", "ADMIN", "DOCTOR"))).isEmpty();
    }

    @Test
    @DisplayName("un usuario normal queda atado a la organización de su token, ignorando el header")
    void organizationComesFromTokenForRegularUsers() {
        assertThat(context.organizationScope(jwtWithRoles("ADMIN"), "org-ajena"))
                .isEqualTo("org-del-token");
    }

    @Test
    @DisplayName("SUPER_ADMIN puede elegir organización por header, o ver todas si no lo envía")
    void superAdminCanChooseOrganization() {
        assertThat(context.organizationScope(jwtWithRoles("SUPER_ADMIN"), "org-ajena")).isEqualTo("org-ajena");
        assertThat(context.organizationScope(jwtWithRoles("SUPER_ADMIN"), null)).isNull();
    }

    @Test
    @DisplayName("la organización también se acepta como lista de claims o dentro del claim org")
    void organizationFromCollectionOrNestedClaim() {
        Jwt conLista = jwt(Map.of(
                "realm_access", Map.of("roles", List.of("ADMIN")),
                "organizationId", List.of("org-lista")));
        Jwt conOrgAnidada = jwt(Map.of(
                "realm_access", Map.of("roles", List.of("ADMIN")),
                "org", Map.of("id", "org-anidada")));

        assertThat(context.organizationScope(conLista, null)).isEqualTo("org-lista");
        assertThat(context.organizationScope(conOrgAnidada, null)).isEqualTo("org-anidada");
    }

    @Test
    @DisplayName("el nombre con el que se firma una acción sale de nombre y apellidos")
    void displayNameJoinsGivenAndFamilyName() {
        Jwt token = jwt(Map.of(
                "realm_access", Map.of("roles", List.of("DOCTOR")),
                "given_name", "Geovani",
                "family_name", "Sandoval Rosales",
                "name", "Geovani S. R.",
                "preferred_username", "geovani"));

        assertThat(context.displayName(token)).isEqualTo("Geovani Sandoval Rosales");
    }

    @Test
    @DisplayName("si al realm le falta el nombre completo se cae a lo que haya, nunca a vacío")
    void displayNameFallsBackWhenIncomplete() {
        Jwt soloName = jwt(Map.of("name", "Ana Pérez Loayza", "preferred_username", "ana"));
        Jwt soloApellidos = jwt(Map.of("family_name", "Pérez Loayza", "preferred_username", "ana"));
        Jwt soloUsuario = jwt(Map.of("preferred_username", "ana"));

        assertThat(context.displayName(soloName)).isEqualTo("Ana Pérez Loayza");
        assertThat(context.displayName(soloApellidos)).isEqualTo("Pérez Loayza");
        assertThat(context.displayName(soloUsuario)).isEqualTo("ana");
    }

    @Test
    @DisplayName("se muestra un solo rol: el de mayor alcance de los que tenga")
    void mainRoleIsTheWidestOne() {
        assertThat(context.mainRole(jwtWithRoles("DOCTOR", "ADMIN"))).isEqualTo("ADMIN");
        assertThat(context.mainRole(jwtWithRoles("CASHIER"))).isEqualTo("CASHIER");
        assertThat(context.mainRole(jwtWithRoles("MANAGER", "ADMIN"))).isEqualTo("MANAGER");
    }

    @Test
    @DisplayName("los roles internos de Keycloak no se muestran como rol de nadie")
    void internalKeycloakRolesAreNotShown() {
        assertThat(context.mainRole(jwtWithRoles("default-roles-prs04", "offline_access", "uma_authorization")))
                .isEmpty();
    }

    @Test
    @DisplayName("un token sin organización es rechazado con 403")
    void tokenWithoutOrganizationIsRejected() {
        Jwt sinOrganizacion = jwt(Map.of("realm_access", Map.of("roles", List.of("DOCTOR"))));

        assertThatThrownBy(() -> context.organizationScope(sinOrganizacion, null))
                .isInstanceOfSatisfying(ForbiddenOperationException.class, ex -> assertThat(ex.getReason())
                        .isEqualTo(ForbiddenOperationException.Reason.WITHOUT_ORGANIZATION));
    }
}

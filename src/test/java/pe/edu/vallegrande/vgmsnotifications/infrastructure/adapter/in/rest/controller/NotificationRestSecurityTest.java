package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;

import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/**
 * Contrato de seguridad de los endpoints: sin token no se entra, y con un token
 * sin el rol necesario tampoco. No toca la base de datos, así que corre en el
 * pipeline sin depender de la red.
 */
@SpringBootTest(properties = {
        "notifications.poll-initial-delay-ms=3600000",
        // El health de la base abriría una conexión real: aquí solo importa que
        // /actuator/health sea público, no el estado de Supabase.
        "management.health.r2dbc.enabled=false"
})
@AutoConfigureWebTestClient
class NotificationRestSecurityTest {

    @Autowired
    private WebTestClient webTestClient;

    /**
     * Simulado para que estas pruebas no salgan a la red: leer la bandeja
     * dispara una revisión de las fuentes con el token de quien lee, y aquí los
     * tokens son de mentira.
     */
    @MockBean
    private SweepSourcesUseCase sweepSources;

    @Test
    @DisplayName("sin token, /mine responde 401")
    void mineRequiresAuthentication() {
        webTestClient.get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("sin token, el detalle de una notificación responde 401")
    void findByIdRequiresAuthentication() {
        webTestClient.get().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("sin token, la creación manual responde 401")
    void createRequiresAuthentication() {
        webTestClient.post().uri("/api/v1/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("sin token, reportar una actividad responde 401")
    void reportActivityRequiresAuthentication() {
        webTestClient.post().uri("/api/v1/notifications/activities")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"action\":\"CREATED\",\"entity\":\"MEDICATION\",\"entityLabel\":\"Paracetamol\"}")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("sin token, el correo de bienvenida responde 401")
    void welcomeEmailRequiresAuthentication() {
        webTestClient.post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"ana@correo.com\",\"fullName\":\"Ana\",\"username\":\"aquispe\"}")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    // ── Autenticado pero sin el rol (SEC-023-C) ─────────────────────────────

    @Test
    @DisplayName("un DOCTOR autenticado no puede crear notificaciones manuales: 403")
    void createIsForbiddenForDoctor() {
        as("DOCTOR").post().uri("/api/v1/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .header("Idempotency-Key", "retry-key-0001")
                .bodyValue("{\"type\":\"MANUAL\",\"title\":\"Prueba\",\"message\":\"Prueba\","
                        + "\"sourceService\":\"ms-notifications\",\"targetRoles\":[\"ADMIN\"]}")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("un CASHIER autenticado no puede desactivar notificaciones: 403")
    void deactivateIsForbiddenForCashier() {
        as("CASHIER").patch().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111/status")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("status", "INACTIVE"))
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("un DOCTOR autenticado no puede mandar el correo de bienvenida: 403")
    void welcomeEmailIsForbiddenForDoctor() {
        as("DOCTOR").post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"email\":\"ana@correo.com\",\"fullName\":\"Ana\",\"username\":\"aquispe\"}")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("un token válido sin ningún rol de la aplicación no lee la bandeja: 403")
    void inboxIsForbiddenWithoutApplicationRole() {
        as("INVITADO").get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("un token válido sin ningún rol de la aplicación no reporta actividad: 403")
    void reportActivityIsForbiddenWithoutApplicationRole() {
        as("INVITADO").post().uri("/api/v1/notifications/activities")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"action\":\"CREATED\",\"entity\":\"MEDICATION\",\"entityLabel\":\"Paracetamol\"}")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("contar no leídas y marcar todas exigen sesión y un rol de la aplicación")
    void readStatusRoutesRequireAnApplicationRole() {
        webTestClient.get().uri("/api/v1/notifications/mine/unread-count").exchange()
                .expectStatus().isUnauthorized();
        webTestClient.patch().uri("/api/v1/notifications/mine/read").exchange()
                .expectStatus().isUnauthorized();
        as("INVITADO").get().uri("/api/v1/notifications/mine/unread-count").exchange()
                .expectStatus().isForbidden();
        as("INVITADO").patch().uri("/api/v1/notifications/mine/read").exchange()
                .expectStatus().isForbidden();
    }

    private WebTestClient as(String role) {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> jwt.subject("user-1")
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .claim("organizationId", "org-1"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    // ── Denegación por defecto (SEC-025): lo que no tiene regla se rechaza ──

    @Test
    @DisplayName("una ruta que no existe se deniega aunque el token tenga el rol más alto: 403")
    void unknownRouteIsDeniedByDefault() {
        as("SUPER_ADMIN").get().uri("/api/v1/notifications/internal/export")
                .exchange()
                .expectStatus().isForbidden();
        as("SUPER_ADMIN").get().uri("/api/v1/otro-recurso")
                .exchange()
                .expectStatus().isForbidden();
        as("ADMIN").get().uri("/actuator/env")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("un método HTTP no declarado sobre una ruta existente se deniega: 403")
    void undeclaredMethodIsDeniedByDefault() {
        as("SUPER_ADMIN").delete().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isForbidden();
        as("SUPER_ADMIN").put().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isForbidden();
        as("ADMIN").delete().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("sin token, una ruta o un método no declarado responde 401 antes de llegar a la regla")
    void undeclaredWithoutTokenIsUnauthorized() {
        webTestClient.get().uri("/api/v1/notifications/internal/export")
                .exchange()
                .expectStatus().isUnauthorized();
        webTestClient.delete().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("el health del actuator queda abierto para el healthcheck del contenedor")
    void actuatorHealthIsPublic() {
        webTestClient.get().uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();
    }
}

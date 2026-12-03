package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.NotificationResponse;

import java.util.List;
import java.util.Map;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/**
 * Prueba de integración de extremo a extremo contra la base real (solo lecturas):
 * controller -> servicio -> repositorio -> PostgreSQL. Verifica que el refactor a
 * la estructura del estándar siga hablando con el esquema compartido.
 *
 * <p>Desactivada por defecto — necesita credenciales y salida a la base, que el
 * runner del pipeline no tiene garantizadas. Para correrla:
 * {@code RUN_DB_TESTS=true mvn test -Dtest=NotificationRestIT}.</p>
 */
@Tag("integration")
@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
@SpringBootTest(properties = {
        "notifications.poll-initial-delay-ms=3600000"
})
@AutoConfigureWebTestClient
class NotificationRestIT {

    private static final String ORGANIZATION_ID = "f6a2e8ba-0b3b-4b2a-9f9e-6a0a1a4b9c01";

    @Autowired
    private WebTestClient webTestClient;

    private WebTestClient asDoctor() {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> jwt
                        .subject("doctor-de-prueba")
                        .claim("realm_access", Map.of("roles", List.of("DOCTOR")))
                        .claim("organizationId", ORGANIZATION_ID))
                .authorities(new SimpleGrantedAuthority("ROLE_DOCTOR")));
    }

    private WebTestClient asSuperAdmin() {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> jwt
                        .subject("super-admin-de-prueba")
                        .claim("realm_access", Map.of("roles", List.of("SUPER_ADMIN"))))
                .authorities(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
    }

    @Test
    @DisplayName("/mine devuelve el arreglo plano que consume el front")
    void mineReturnsFlatArray() {
        asDoctor().get().uri("/api/v1/notifications/mine?limit=5")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBodyList(NotificationResponse.class);
    }

    @Test
    @DisplayName("SUPER_ADMIN no recibe notificaciones: su bandeja llega vacía")
    void superAdminGetsAnEmptyInbox() {
        asSuperAdmin().get().uri("/api/v1/notifications/mine?limit=5")
                .exchange()
                .expectStatus().isOk()
                .expectBodyList(NotificationResponse.class)
                .hasSize(0);
    }

    @Test
    @DisplayName("un id inexistente responde 404 con el formato ApiResponse/ErrorResponse")
    void unknownIdReturns404() {
        asDoctor().get().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.success").isEqualTo(false)
                .jsonPath("$.data.code").isEqualTo("NOT_FOUND");
    }

    @Test
    @DisplayName("un limit fuera de rango responde 422 con el detalle del parámetro")
    void invalidLimitReturns422() {
        asDoctor().get().uri("/api/v1/notifications/mine?limit=0")
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.success").isEqualTo(false);
    }

    @Test
    @DisplayName("un id que no es UUID se rechaza en la entrada con 422, sin consultar la base")
    void malformedIdIsRejected() {
        asDoctor().get().uri("/api/v1/notifications/no-es-uuid")
                .exchange()
                .expectStatus().isEqualTo(422);
    }

    @Test
    @DisplayName("un DOCTOR no puede crear notificaciones manuales")
    void doctorCannotCreate() {
        asDoctor().post().uri("/api/v1/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "type", "MANUAL",
                        "title", "Prueba",
                        "message", "Prueba",
                        "sourceService", "ms-notifications",
                        "targetRoles", List.of("ADMIN")))
                .exchange()
                .expectStatus().isForbidden();
    }
}

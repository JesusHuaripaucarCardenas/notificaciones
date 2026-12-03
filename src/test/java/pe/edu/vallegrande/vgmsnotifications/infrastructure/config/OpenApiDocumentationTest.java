package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Contrato OpenAPI (criterio 29 del estándar backend): la documentación se
 * publica sin token fuera de producción, describe los endpoints de negocio y
 * declara el esquema Bearer que exige la API.
 */
@SpringBootTest(properties = {
        "notifications.poll-initial-delay-ms=3600000",
        "management.health.r2dbc.enabled=false"
})
@AutoConfigureWebTestClient
@DisplayName("Documentación OpenAPI")
class OpenApiDocumentationTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    @DisplayName("/v3/api-docs responde sin token y describe las rutas de notificaciones")
    void apiDocsArePublicAndListTheEndpoints() {
        webTestClient.get().uri("/v3/api-docs").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.info.title").isEqualTo("vg-ms-notifications API")
                .jsonPath("$.paths['/api/v1/notifications/mine'].get.summary").exists()
                .jsonPath("$.paths['/api/v1/notifications'].post.summary").exists()
                .jsonPath("$.paths['/api/v1/notifications/{id}/read'].patch").exists();
    }

    @Test
    @DisplayName("declara el esquema bearerAuth (JWT) que piden los endpoints")
    void declaresTheBearerScheme() {
        webTestClient.get().uri("/v3/api-docs").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.components.securitySchemes." + OpenApiConfig.SECURITY_SCHEME + ".scheme").isEqualTo("bearer")
                .jsonPath("$.paths['/api/v1/notifications/mine'].get.security[0]." + OpenApiConfig.SECURITY_SCHEME).exists();
    }

    @Test
    @DisplayName("la documentación pública no abre la API: sin token sigue siendo 401")
    void documentationDoesNotOpenTheApi() {
        webTestClient.get().uri("/api/v1/notifications/mine").exchange()
                .expectStatus().isUnauthorized();
    }
}

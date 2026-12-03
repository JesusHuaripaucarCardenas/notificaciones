package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Como en producción: con springdoc apagado la documentación no existe y
 * SecurityConfig tampoco la abre, así que sin token responde 401.
 */
@SpringBootTest(properties = {
        "springdoc.api-docs.enabled=false",
        "springdoc.swagger-ui.enabled=false",
        "notifications.poll-initial-delay-ms=3600000",
        "management.health.r2dbc.enabled=false"
})
@AutoConfigureWebTestClient
@DisplayName("Documentación OpenAPI apagada")
class ApiDocsDisabledTest {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    @DisplayName("sin springdoc, /v3/api-docs y Swagger UI no son públicos")
    void docsAreNotPublic() {
        webTestClient.get().uri("/v3/api-docs").exchange().expectStatus().isUnauthorized();
        webTestClient.get().uri("/swagger-ui.html").exchange().expectStatus().isUnauthorized();
    }

    @Test
    @DisplayName("el health sigue público")
    void healthStaysPublic() {
        webTestClient.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }
}

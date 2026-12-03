package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** El perfil prod no arranca con configuración incompleta o de desarrollo (SEC-001, SEC-014). */
class ProductionConfigGuardTest {

    private static MockEnvironment complete() {
        return new MockEnvironment()
                .withProperty("spring.r2dbc.url", "r2dbcs:postgresql://db.example.test:6543/postgres")
                .withProperty("spring.r2dbc.username", "app")
                .withProperty("spring.r2dbc.password", "valor-de-prueba")
                .withProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri",
                        "https://idp.example.test/realms/PRS04")
                .withProperty("keycloak.base-url", "https://idp.example.test")
                .withProperty("keycloak.realm", "PRS04")
                .withProperty("spring.security.oauth2.client.provider.keycloak.token-uri",
                        "https://idp.example.test/realms/PRS04/protocol/openid-connect/token")
                .withProperty("spring.security.oauth2.client.registration.notifications-poller.client-id",
                        "vg-ms-notifications")
                .withProperty("spring.security.oauth2.client.registration.notifications-poller.client-secret",
                        "valor-de-prueba")
                .withProperty("services.gateway-url", "https://gateway.example.test")
                .withProperty("app.base-url", "https://app.example.test");
    }

    @Test
    @DisplayName("sin realm o con la URL de Keycloak local, producción no arranca (SEC-001)")
    void realmAndKeycloakAreExplicit() {
        MockEnvironment environment = complete();
        environment.setProperty("keycloak.realm", " ");
        environment.setProperty("keycloak.base-url", "http://localhost:8080");

        assertThat(new ProductionConfigGuard(environment).invalidProperties())
                .containsExactlyInAnyOrder("keycloak.realm", "keycloak.base-url");
    }

    @Test
    @DisplayName("con toda la configuración del despliegue, arranca")
    void completeConfigurationStarts() {
        assertThatCode(() -> new ProductionConfigGuard(complete()).afterPropertiesSet()).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("sin el secreto de la base, se niega a arrancar y nombra solo la propiedad")
    void missingSecretStopsStartup() {
        MockEnvironment environment = complete();
        environment.setProperty("spring.r2dbc.password", "");

        assertThatThrownBy(() -> new ProductionConfigGuard(environment).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.r2dbc.password")
                .hasMessageNotContaining("valor-de-prueba");
    }

    @Test
    @DisplayName("un placeholder sin resolver cuenta como configuración faltante")
    void unresolvedPlaceholderIsMissing() {
        MockEnvironment environment = complete();
        environment.setProperty("spring.security.oauth2.client.registration.notifications-poller.client-secret",
                "${KEYCLOAK_CLIENT_SECRET}");

        assertThat(new ProductionConfigGuard(environment).invalidProperties())
                .containsExactly("spring.security.oauth2.client.registration.notifications-poller.client-secret");
    }

    @Test
    @DisplayName("el issuer o el gateway de desarrollo (localhost) no se aceptan en producción")
    void localhostIsRejected() {
        MockEnvironment environment = complete();
        environment.setProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri",
                "http://localhost:8080/realms/PRS04");
        environment.setProperty("services.gateway-url", "http://127.0.0.1:8083");

        assertThat(new ProductionConfigGuard(environment).invalidProperties())
                .containsExactlyInAnyOrder("spring.security.oauth2.resourceserver.jwt.issuer-uri",
                        "services.gateway-url");
    }

    @Test
    @DisplayName("una propiedad cuyo placeholder no se puede resolver cuenta como faltante")
    void unresolvableNestedPlaceholderIsMissing() {
        MockEnvironment environment = complete();
        environment.setProperty("app.base-url", "${NO_EXISTE}");

        assertThat(new ProductionConfigGuard(environment).invalidProperties()).contains("app.base-url");
    }
}

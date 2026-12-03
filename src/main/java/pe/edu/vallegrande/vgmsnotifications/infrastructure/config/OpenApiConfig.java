package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Contrato OpenAPI del servicio (/v3/api-docs y Swagger UI). Todos los endpoints
 * de negocio piden el JWT de Keycloak como Bearer; la documentación no se publica
 * en producción (ver application-prod.yml).
 */
@Configuration
public class OpenApiConfig {

    static final String SECURITY_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI notificationsOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("vg-ms-notifications API")
                        .version("v1")
                        .description("Notificaciones de SIGRC (Cáritas Cañete-Yauyos)."))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")));
    }
}

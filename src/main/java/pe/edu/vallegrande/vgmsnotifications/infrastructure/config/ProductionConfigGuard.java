package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Impide arrancar en producción con configuración de desarrollo (SEC-001,
 * SEC-014).
 *
 * <p>Spring deja literal un {@code ${VARIABLE}} sin valor al enlazar
 * propiedades, así que un despliegue al que le falte una variable arrancaría
 * apuntando a un issuer inexistente o sin secreto. Este guardia revisa al
 * inicio que cada valor obligatorio exista, no sea un placeholder sin resolver
 * ni apunte a localhost, y si no, detiene el arranque indicando solo el nombre
 * de la propiedad (nunca su valor).</p>
 */
@Component
@Profile("prod")
public class ProductionConfigGuard implements InitializingBean {

    /** Propiedades que el despliegue debe definir explícitamente. */
    static final List<String> REQUIRED = List.of(
            "spring.r2dbc.url",
            "spring.r2dbc.username",
            "spring.r2dbc.password",
            "keycloak.base-url",
            "keycloak.realm",
            "spring.security.oauth2.resourceserver.jwt.issuer-uri",
            "spring.security.oauth2.client.provider.keycloak.token-uri",
            "spring.security.oauth2.client.registration.notifications-poller.client-id",
            "spring.security.oauth2.client.registration.notifications-poller.client-secret",
            "services.gateway-url",
            "app.base-url");

    /** Propiedades que no pueden apuntar a la máquina local en producción. */
    private static final List<String> REMOTE_ONLY = List.of(
            "spring.r2dbc.url",
            "keycloak.base-url",
            "spring.security.oauth2.resourceserver.jwt.issuer-uri",
            "spring.security.oauth2.client.provider.keycloak.token-uri",
            "services.gateway-url",
            "app.base-url");

    private final Environment environment;

    public ProductionConfigGuard(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> invalid = invalidProperties();
        if (!invalid.isEmpty()) {
            throw new IllegalStateException(
                    "Configuración de producción incompleta o de desarrollo en: " + String.join(", ", invalid));
        }
    }

    List<String> invalidProperties() {
        List<String> invalid = new ArrayList<>();
        for (String property : REQUIRED) {
            String value = valueOf(property);
            boolean missing = value == null || value.isBlank() || value.contains("${");
            boolean local = !missing && REMOTE_ONLY.contains(property) && pointsToLocalhost(value);
            if (missing || local) {
                invalid.add(property);
            }
        }
        return invalid;
    }

    private String valueOf(String property) {
        try {
            return environment.getProperty(property);
        } catch (IllegalArgumentException unresolved) {
            // Placeholder sin valor: equivale a no estar configurada.
            return null;
        }
    }

    private static boolean pointsToLocalhost(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("localhost") || lower.contains("127.0.0.1");
    }
}

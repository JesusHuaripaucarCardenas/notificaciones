package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;
import java.util.Map;

/**
 * Organización tal como la devuelve la API de administración de Keycloak
 * ({@code GET /admin/realms/{realm}/organizations?briefRepresentation=false}).
 * Los atributos son listas aunque guarden un solo valor.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record KeycloakOrganizationPayload(
        String alias,
        String name,
        Map<String, List<String>> attributes
) {
}

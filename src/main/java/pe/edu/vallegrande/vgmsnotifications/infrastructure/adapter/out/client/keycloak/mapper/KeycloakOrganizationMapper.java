package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.mapper;

import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.model.OrganizationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.dto.KeycloakOrganizationPayload;

import java.util.List;

/**
 * Traduce una organización de Keycloak al dominio.
 *
 * <p>El id que importa no es el de Keycloak sino el de la aplicación, que
 * ms-organization guarda en el atributo {@code internalId}: es el mismo valor
 * que viaja en el claim {@code organizationId} de cada usuario.</p>
 */
@Component
public class KeycloakOrganizationMapper {

    /** Atributo con el que ms-organization guarda el id de la aplicación. */
    static final String INTERNAL_ID = "internalId";

    public OrganizationSnapshot toSnapshot(KeycloakOrganizationPayload payload) {
        if (payload == null) {
            return null;
        }
        return OrganizationSnapshot.builder()
                .id(firstAttribute(payload, INTERNAL_ID))
                .alias(payload.alias())
                .name(payload.name())
                .build();
    }

    private static String firstAttribute(KeycloakOrganizationPayload payload, String name) {
        if (payload.attributes() == null) {
            return null;
        }
        List<String> values = payload.attributes().get(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }
}

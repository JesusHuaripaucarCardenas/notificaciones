package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.mapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.model.OrganizationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.dto.KeycloakOrganizationPayload;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class KeycloakOrganizationMapperTest {

    private final KeycloakOrganizationMapper mapper = new KeycloakOrganizationMapper();

    @Test
    @DisplayName("el id de la organización es el atributo internalId, no el id de Keycloak")
    void idComesFromInternalId() {
        OrganizationSnapshot organization = mapper.toSnapshot(new KeycloakOrganizationPayload(
                "caritas-lima", "Caritas Lima", Map.of("internalId", List.of("org-1"))));

        assertThat(organization.getId()).isEqualTo("org-1");
        assertThat(organization.getName()).isEqualTo("Caritas Lima");
        assertThat(organization.isIdentifiable()).isTrue();
    }

    @Test
    @DisplayName("sin internalId la organización no es identificable")
    void withoutInternalIdItIsNotIdentifiable() {
        assertThat(mapper.toSnapshot(new KeycloakOrganizationPayload("x", "X", null)).isIdentifiable()).isFalse();
        assertThat(mapper.toSnapshot(new KeycloakOrganizationPayload("x", "X", Map.of("internalId", List.of())))
                .isIdentifiable()).isFalse();
        assertThat(mapper.toSnapshot(null)).isNull();
    }
}

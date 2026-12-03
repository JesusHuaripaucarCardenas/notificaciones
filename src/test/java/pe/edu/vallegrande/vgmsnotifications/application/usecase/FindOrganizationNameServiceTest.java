package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.edu.vallegrande.vgmsnotifications.domain.model.OrganizationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.OrganizationsClientPort;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FindOrganizationNameServiceTest {

    @Mock
    private OrganizationsClientPort organizations;

    @InjectMocks
    private FindOrganizationNameService service;

    private static OrganizationSnapshot organization(String id, String alias, String name) {
        return OrganizationSnapshot.builder().id(id).alias(alias).name(name).build();
    }

    @Test
    @DisplayName("devuelve el nombre legible de la organización")
    void resolvesName() {
        when(organizations.fetchAll()).thenReturn(Flux.just(organization("org-1", "caritas-lima", "Caritas Lima")));

        StepVerifier.create(service.findName("org-1"))
                .expectNext("Caritas Lima")
                .verifyComplete();
    }

    @Test
    @DisplayName("el catálogo se cachea: varias consultas no repiten la llamada")
    void catalogIsCached() {
        when(organizations.fetchAll()).thenReturn(Flux.just(organization("org-1", "caritas-lima", "Caritas Lima")));

        service.findName("org-1").block();
        service.findName("org-1").block();
        service.findName("org-1").block();

        verify(organizations, times(1)).fetchAll();
    }

    @Test
    @DisplayName("sin nombre se usa el alias")
    void fallsBackToAlias() {
        when(organizations.fetchAll()).thenReturn(Flux.just(organization("org-1", "caritas-lima", null)));

        StepVerifier.create(service.findName("org-1"))
                .expectNext("caritas-lima")
                .verifyComplete();
    }

    @Test
    @DisplayName("una organización desconocida no devuelve nada, pero tampoco falla")
    void unknownOrganizationIsEmpty() {
        when(organizations.fetchAll()).thenReturn(Flux.just(organization("org-1", "caritas-lima", "Caritas Lima")));

        StepVerifier.create(service.findName("org-ajena")).verifyComplete();
    }

    @Test
    @DisplayName("un id nulo o vacío no provoca ninguna consulta")
    void blankIdDoesNotQuery() {
        StepVerifier.create(service.findName(null)).verifyComplete();
        StepVerifier.create(service.findName("  ")).verifyComplete();

        verify(organizations, times(0)).fetchAll();
    }

    @Test
    @DisplayName("si Keycloak falla, el error llega a quien pidió el nombre: no se oculta como vacío")
    void keycloakFailureIsPropagated() {
        when(organizations.fetchAll()).thenReturn(Flux.error(new IllegalStateException("keycloak caído")));

        StepVerifier.create(service.findName("org-1")).expectError(IllegalStateException.class).verify();
    }
}

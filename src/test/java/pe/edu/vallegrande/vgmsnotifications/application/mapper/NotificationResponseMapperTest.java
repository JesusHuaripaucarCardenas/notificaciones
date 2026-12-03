package pe.edu.vallegrande.vgmsnotifications.application.mapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindOrganizationNameUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.NotificationResponse;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationResponseMapperTest {

    private final FindOrganizationNameUseCase findOrganizationName = mock(FindOrganizationNameUseCase.class);
    private final NotificationResponseMapper mapper = new NotificationResponseMapper(findOrganizationName);

    @Test
    @DisplayName("toResponse expone severity y status como texto, igual que antes del refactor")
    void toResponseKeepsContract() {
        Notification domain = Notification.rehydrate()
                .id("id-1")
                .organizationId("org-1")
                .type("LOW_STOCK")
                .title("Stock bajo")
                .message("Quedan 2")
                .severity(Severity.WARNING)
                .sourceService("ms-medications")
                .referenceId("med-1")
                .targetRoles(List.of("ADMIN", "DOCTOR"))
                .targetUserId("u-1")
                .readBy(Map.of("u-1", "2026-01-01T10:00:00"))
                .status(Status.ACTIVE)
                .createdAt(LocalDateTime.of(2026, 1, 1, 8, 0))
                .updatedAt(LocalDateTime.of(2026, 1, 2, 8, 0))
                .build();

        NotificationResponse response = mapper.toResponse(domain);

        assertThat(response.severity()).isEqualTo("WARNING");
        assertThat(response.status()).isEqualTo("ACTIVE");
        assertThat(response.targetRoles()).containsExactly("ADMIN", "DOCTOR");
        assertThat(response.readBy()).containsKey("u-1");
        assertThat(response.id()).isEqualTo("id-1");
    }

    @Test
    @DisplayName("enums nulos no revientan la respuesta")
    void nullEnumsInResponse() {
        NotificationResponse response = mapper.toResponse(Notification.rehydrate().id("x").build());

        assertThat(response.severity()).isNull();
        assertThat(response.status()).isNull();
    }

    @Test
    @DisplayName("nulos de entrada no revientan los mapeos")
    void nullInputs() {
        assertThat(mapper.toResponse(null)).isNull();
    }

    @Test
    @DisplayName("la organización viaja en su propio campo, sin tocar el título ni el mensaje")
    void organizationTravelsInItsOwnField() {
        Notification domain = Notification.rehydrate()
                .id("id-1")
                .title("Nueva especialidad")
                .message("Se creó la especialidad \"Dermatología\".")
                .build();

        NotificationResponse response = mapper.toResponse(domain, "Caritas Lima");

        assertThat(response.organizationName()).isEqualTo("Caritas Lima");
        // Ni el título ni el mensaje se tocan: el front compone la frase con el
        // nombre suelto, y un título ya armado no se podría descomponer.
        assertThat(response.title()).isEqualTo("Nueva especialidad");
        assertThat(response.message()).isEqualTo("Se creó la especialidad \"Dermatología\".");
    }

    @Test
    @DisplayName("sin nombre de organización el campo llega nulo, no vacío")
    void organizationNullWhenUnknown() {
        Notification domain = Notification.rehydrate().id("id-1").title("Stock bajo de medicamento").build();

        assertThat(mapper.toResponse(domain, null).organizationName()).isNull();
        assertThat(mapper.toResponse(domain, "   ").organizationName()).isNull();
        assertThat(mapper.toResponse(domain).organizationName()).isNull();
        assertThat(mapper.toResponse(domain).title()).isEqualTo("Stock bajo de medicamento");
    }

    @Test
    @DisplayName("quien hizo la acción viaja con su nombre y su rol")
    void actorTravelsWithNameAndRole() {
        Notification domain = Notification.rehydrate()
                .id("id-1")
                .title("Nuevo medicamento")
                .actorUserId("sub-1")
                .actorName("Geovani Sandoval Rosales")
                .actorRole("DOCTOR")
                .build();

        NotificationResponse response = mapper.toResponse(domain);

        assertThat(response.actorName()).isEqualTo("Geovani Sandoval Rosales");
        assertThat(response.actorRole()).isEqualTo("DOCTOR");
    }

    @Test
    @DisplayName("lo que detecta el barrido llega sin autor")
    void sweptNotificationsHaveNoActor() {
        Notification domain = Notification.rehydrate().id("id-1").title("Stock bajo de medicamento").build();

        NotificationResponse response = mapper.toResponse(domain);

        assertThat(response.actorName()).isNull();
        assertThat(response.actorRole()).isNull();
    }

    @Test
    @DisplayName("un título nulo no se convierte en el nombre de la organización")
    void nullTitleStaysNull() {
        Notification domain = Notification.rehydrate().id("id-1").build();

        assertThat(mapper.toResponse(domain, "Caritas Lima").title()).isNull();
    }

    private static RequestIdentity reader(String organizationId) {
        return new RequestIdentity("u-1", List.of("u-1"), List.of("ADMIN"), organizationId, "Lucía", "ADMIN");
    }

    @Test
    @DisplayName("quien lee una sola organización no recibe su nombre y no se consulta el catálogo")
    void readerOfOneOrganizationGetsNoName() {
        Notification domain = Notification.rehydrate().id("x").organizationId("org-1").build();

        StepVerifier.create(mapper.toReaderResponse(domain, reader("org-1")))
                .assertNext(response -> assertThat(response.organizationName()).isNull())
                .verifyComplete();

        verifyNoInteractions(findOrganizationName);
    }

    @Test
    @DisplayName("quien lee todas las organizaciones recibe el nombre de cada una")
    void readerOfAllOrganizationsGetsTheName() {
        when(findOrganizationName.findName("org-1")).thenReturn(Mono.just("Caritas Lima"));
        Notification domain = Notification.rehydrate().id("x").organizationId("org-1").build();

        StepVerifier.create(mapper.toReaderResponse(domain, reader(null)))
                .assertNext(response -> assertThat(response.organizationName()).isEqualTo("Caritas Lima"))
                .verifyComplete();
    }

    @Test
    @DisplayName("si el catálogo no conoce la organización, la notificación llega igual, sin nombre")
    void unknownOrganizationStillDelivers() {
        when(findOrganizationName.findName("org-x")).thenReturn(Mono.empty());
        Notification domain = Notification.rehydrate().id("x").organizationId("org-x").build();

        StepVerifier.create(mapper.toReaderResponse(domain, reader(null)))
                .assertNext(response -> assertThat(response.id()).isEqualTo("x"))
                .verifyComplete();
    }
}

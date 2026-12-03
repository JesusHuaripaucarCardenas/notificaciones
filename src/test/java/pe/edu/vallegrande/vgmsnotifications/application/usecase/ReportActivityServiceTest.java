package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.CreateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityAction;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityEntity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Lo que el front reporta se convierte en una notificación firmada con quien
 * la hizo, y los datos de identidad salen siempre del token.
 */
@ExtendWith(MockitoExtension.class)
class ReportActivityServiceTest {

    @Mock
    private CreateNotificationUseCase createNotification;

    @Captor
    private ArgumentCaptor<Notification> guardada;

    private ReportActivityService useCase;

    @BeforeEach
    void setUp() {
        useCase = new ReportActivityService(createNotification);
    }

    private RequestIdentity doctor() {
        return new RequestIdentity("sub-1", List.of("sub-1"), List.of("DOCTOR"),
                "org-caritas", "Geovani Sandoval Rosales", "DOCTOR");
    }

    private void reportar(ActivityAction accion, ActivityEntity entidad, String etiqueta, RequestIdentity actor) {
        when(createNotification.createOnBehalfOf(any(), any(), any())).thenAnswer(i -> Mono.just(i.getArgument(0)));
        useCase.report(accion, entidad, "ref-1", etiqueta, actor).block();
        verify(createNotification).createOnBehalfOf(guardada.capture(), eq(actor), eq(AuditEvent.Action.ACTIVITY_REPORT));
    }

    @Test
    @DisplayName("la notificación queda firmada con el nombre y el rol de quien actuó")
    void theNotificationIsSignedWithTheActor() {
        reportar(ActivityAction.CREATED, ActivityEntity.MEDICATION, "Paracetamol 500mg", doctor());

        Notification resultado = guardada.getValue();
        assertThat(resultado.getActorName()).isEqualTo("Geovani Sandoval Rosales");
        assertThat(resultado.getActorRole()).isEqualTo("DOCTOR");
        assertThat(resultado.getActorUserId()).isEqualTo("sub-1");
        assertThat(resultado.getOrganizationId()).isEqualTo("org-caritas");
    }

    @Test
    @DisplayName("el aviso de historia médica llega al instante a médicos, administración y gerencia")
    void medicalHistoryEventIsAnnouncedToClinicalStaff() {
        reportar(ActivityAction.CREATED, ActivityEntity.MEDICAL_HISTORY, "HC-00000012", doctor());

        Notification resultado = guardada.getValue();
        assertThat(resultado.getTitle()).isEqualTo("Nueva historia médica");
        assertThat(resultado.getMessage())
                .isEqualTo("Geovani Sandoval Rosales registró la historia médica «HC-00000012».");
        assertThat(resultado.getType()).isEqualTo("ACTIVITY_MEDICAL_HISTORY_CREATED");
        assertThat(resultado.getSourceService()).isEqualTo("ms-medical-history");
        assertThat(resultado.getTargetRoles()).containsExactlyInAnyOrder("MANAGER", "ADMIN", "DOCTOR");
        assertThat(resultado.getReferenceId()).isEqualTo("ref-1");
    }

    @Test
    @DisplayName("los títulos de historia médica concuerdan en femenino")
    void medicalHistoryTitlesAreFeminine() {
        assertThat(ActivityAction.UPDATED.title(ActivityEntity.MEDICAL_HISTORY)).isEqualTo("Historia médica actualizada");
        assertThat(ActivityAction.DEACTIVATED.title(ActivityEntity.MEDICAL_HISTORY)).isEqualTo("Historia médica dada de baja");
        assertThat(ActivityAction.RESTORED.title(ActivityEntity.MEDICAL_HISTORY)).isEqualTo("Historia médica reactivada");
        assertThat(ActivityEntity.MEDICAL_HISTORY.typeFor(ActivityAction.DEACTIVATED).length()).isLessThanOrEqualTo(50);
    }

    @Test
    @DisplayName("el mensaje se entiende solo, con sujeto y verbo")
    void theMessageReadsOnItsOwn() {
        reportar(ActivityAction.CREATED, ActivityEntity.MEDICATION, "Paracetamol 500mg", doctor());

        assertThat(guardada.getValue().getMessage())
                .isEqualTo("Geovani Sandoval Rosales registró el medicamento «Paracetamol 500mg».");
        assertThat(guardada.getValue().getTitle()).isEqualTo("Nuevo medicamento");
    }

    @Test
    @DisplayName("los textos concuerdan en género con el tipo de registro")
    void textsAgreeInGender() {
        reportar(ActivityAction.UPDATED, ActivityEntity.SPECIALTY, "Cardiología", doctor());

        assertThat(guardada.getValue().getTitle()).isEqualTo("Especialidad actualizada");
        assertThat(guardada.getValue().getMessage())
                .isEqualTo("Geovani Sandoval Rosales actualizó la especialidad «Cardiología».");
    }

    @Test
    @DisplayName("el aviso va a quien puede entrar al módulo donde se actuó")
    void audienceMatchesTheModule() {
        reportar(ActivityAction.CREATED, ActivityEntity.MEDICATION, "Paracetamol", doctor());

        // Inventario: ADMIN, CASHIER y BUYER. DOCTOR no entra a Medicamentos.
        assertThat(guardada.getValue().getTargetRoles()).containsExactly("ADMIN", "BUYER");
        assertThat(guardada.getValue().getSourceService()).isEqualTo("ms-medications");
        assertThat(guardada.getValue().getType()).isEqualTo("ACTIVITY_MEDICATION_CREATED");
    }

    @Test
    @DisplayName("sin organización no se registra nada: no habría a quién mostrárselo")
    void withoutAnOrganizationNothingIsRecorded() {
        RequestIdentity superAdminSinOrganizacion = new RequestIdentity(
                "sub-9", List.of("sub-9"), List.of(), null, "Ana Pérez Loayza", "SUPER_ADMIN");

        assertThatThrownBy(() -> useCase.report(ActivityAction.CREATED, ActivityEntity.SPECIALTY,
                        "ref-1", "Cardiología", superAdminSinOrganizacion).block())
                .isInstanceOfSatisfying(BusinessValidationException.class, ex -> assertThat(ex.getRule())
                        .isEqualTo(BusinessValidationException.Rule.ACTIVITY_WITHOUT_ORGANIZATION));

        verifyNoInteractions(createNotification);
    }

    @Test
    @DisplayName("si el realm no sabe cómo se llama, la acción igual queda registrada")
    void anonymousActorStillGetsRecorded() {
        RequestIdentity sinNombre = new RequestIdentity(
                "sub-2", List.of("sub-2"), List.of("CASHIER"), "org-caritas", "", "CASHIER");

        reportar(ActivityAction.DEACTIVATED, ActivityEntity.THERAPY, "Fisioterapia", sinNombre);

        assertThat(guardada.getValue().getMessage())
                .isEqualTo("Alguien dio de baja la terapia «Fisioterapia».");
        assertThat(guardada.getValue().getTitle()).isEqualTo("Terapia dada de baja");
    }

    @Test
    @DisplayName("el nombre del registro se normaliza antes de entrar al mensaje (SEC-016)")
    void labelIsNormalized() {
        reportar(ActivityAction.CREATED, ActivityEntity.PRODUCT, "  Alcohol\n<b>en gel</b>\u202E  1L ", doctor());

        assertThat(guardada.getValue().getMessage())
                .isEqualTo("Geovani Sandoval Rosales registró el producto «Alcohol b en gel /b 1L».")
                .doesNotContain("<").doesNotContain("\n");
    }

    @Test
    @DisplayName("un nombre sin texto legible tras normalizarlo se rechaza y no se crea nada")
    void unreadableLabelIsRejected() {
        assertThatThrownBy(() -> useCase.report(ActivityAction.CREATED, ActivityEntity.PRODUCT, "ref-1",
                "\u0000\u200B<>", doctor()).block())
                .isInstanceOf(pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException.class);
        verifyNoInteractions(createNotification);
    }
}

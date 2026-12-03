package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.mapper;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.CreateNotificationRequest;
import pe.edu.vallegrande.vgmsnotifications.application.dto.request.ReportActivityRequest;
import pe.edu.vallegrande.vgmsnotifications.application.dto.request.SendWelcomeEmailRequest;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityAction;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityEntity;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.ReportActivityRestRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.SendWelcomeEmailRestRequest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationDtoMapperTest {

    private final NotificationDtoMapper mapper = new NotificationDtoMapper();

    @Test
    @DisplayName("toDomain crea la notificación: organización del token, activa y sin lecturas")
    void toDomainFromRequest() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "MANUAL", "Aviso", "Mensaje", "CRITICAL", "ms-notifications",
                "ref-1", List.of("ADMIN"), "u-1");

        Notification domain = mapper.toDomain(request, "org-1");

        assertThat(domain.getType()).isEqualTo("MANUAL");
        assertThat(domain.getOrganizationId()).isEqualTo("org-1");
        assertThat(domain.getSeverity()).isEqualTo(Severity.CRITICAL);
        assertThat(domain.getTargetRoles()).containsExactly("ADMIN");
        assertThat(domain.getReadBy()).isEmpty();
        assertThat(domain.getStatus()).isEqualTo(Status.ACTIVE);
    }

    @Test
    @DisplayName("una severity vacía en el request toma la severidad por defecto al crear")
    void blankSeverityTakesDefault() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "MANUAL", "Aviso", "Mensaje", null, "ms-notifications", null, List.of("ADMIN"), null);

        assertThat(mapper.toDomain(request, "org-1").getSeverity()).isEqualTo(Severity.DEFAULT);
    }

    @Test
    @DisplayName("un request sin rol ni usuario destino se rechaza al crear la notificación")
    void requestWithoutAudienceIsRejected() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "MANUAL", "Aviso", "Mensaje", null, "ms-notifications", "ref-1", List.of(), " ");

        assertThatThrownBy(() -> mapper.toDomain(request, "org-1"))
                .isInstanceOf(BusinessValidationException.class);
    }

    @Test
    @DisplayName("los roles se guardan como los nombra el realm, aunque lleguen en minúscula o con espacios")
    void rolesAreNormalized() {
        CreateNotificationRequest request = new CreateNotificationRequest(
                "MANUAL", "Aviso", "Mensaje", null, "ms-notifications", null, List.of(" admin ", "Doctor"), null);

        assertThat(mapper.toDomain(request, "org-1").getTargetRoles()).containsExactly("ADMIN", "DOCTOR");
    }

    @Test
    @DisplayName("un request nulo no revienta el mapeo")
    void nullRequest() {
        assertThat(mapper.toDomain(null, "org-1")).isNull();
    }

    @Test
    @DisplayName("el alta de usuario se traduce a la invitación del dominio")
    void toInvitation() {
        UserInvitation invitation = mapper.toInvitation(
                new SendWelcomeEmailRequest("ana@correo.com", "Ana Quispe", "aquispe"));

        assertThat(invitation.email().value()).isEqualTo("ana@correo.com");
        assertThat(invitation.username()).isEqualTo("aquispe");
        assertThat(invitation.firstName()).isEqualTo("Ana");
    }

    @Test
    @DisplayName("la actividad validada en REST llega a la aplicación sin espacios y sin referencia vacía")
    void reportActivityToApplication() {
        ReportActivityRequest request = mapper.toApplication(new ReportActivityRestRequest(
                ActivityAction.values()[0], ActivityEntity.values()[0], "  ", "  Paracetamol 500 mg "));

        assertThat(request.action()).isEqualTo(ActivityAction.values()[0]);
        assertThat(request.entity()).isEqualTo(ActivityEntity.values()[0]);
        assertThat(request.entityId()).isNull();
        assertThat(request.entityLabel()).isEqualTo("Paracetamol 500 mg");
    }

    @Test
    @DisplayName("la referencia de la actividad se conserva sin espacios")
    void reportActivityKeepsReference() {
        ReportActivityRequest request = mapper.toApplication(new ReportActivityRestRequest(
                ActivityAction.values()[0], ActivityEntity.values()[0], " ref-1 ", "Registro"));

        assertThat(request.entityId()).isEqualTo("ref-1");
    }

    @Test
    @DisplayName("el alta de usuario validada en REST llega a la aplicación sin espacios")
    void welcomeEmailToApplication() {
        SendWelcomeEmailRequest request = mapper.toApplication(
                new SendWelcomeEmailRestRequest(" ana@correo.com ", " Ana Quispe ", " aquispe "));

        assertThat(request).isEqualTo(new SendWelcomeEmailRequest("ana@correo.com", "Ana Quispe", "aquispe"));
    }
}

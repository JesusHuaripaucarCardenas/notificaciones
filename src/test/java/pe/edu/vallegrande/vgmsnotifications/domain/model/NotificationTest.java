package pe.edu.vallegrande.vgmsnotifications.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationTest {

    @Test
    @DisplayName("una notificación nueva queda ACTIVE, con INFO y sin lecturas")
    void creationDefaults() {
        Notification notification = Notification.create().targetRoles(List.of("ADMIN")).build();

        assertThat(notification.getStatus()).isEqualTo(Status.ACTIVE);
        assertThat(notification.getSeverity()).isEqualTo(Severity.INFO);
        assertThat(notification.getReadBy()).isEmpty();
    }

    @Test
    @DisplayName("una notificación nueva sin rol ni usuario destino no llega a existir")
    void creationRequiresAudience() {
        assertThatThrownBy(() -> Notification.create().build())
                .isInstanceOf(BusinessValidationException.class);
        assertThatThrownBy(() -> Notification.create().targetRoles(List.of()).targetUserId(" ").build())
                .isInstanceOf(BusinessValidationException.class);
        assertThat(Notification.create().targetUserId("u-1").build().hasAudience()).isTrue();
    }

    @Test
    @DisplayName("la severidad indicada al crear se respeta")
    void creationKeepsSeverity() {
        Notification notification = Notification.create().targetRoles(List.of("ADMIN"))
                .severity(Severity.CRITICAL).build();

        assertThat(notification.getSeverity()).isEqualTo(Severity.CRITICAL);
    }

    @Test
    @DisplayName("rehidratar reconstruye lo guardado tal cual, sin aplicar las reglas del alta")
    void rehydrationKeepsStoredState() {
        Notification stored = Notification.rehydrate().id("n-1").status(Status.INACTIVE).build();

        assertThat(stored.getStatus()).isEqualTo(Status.INACTIVE);
        assertThat(stored.hasAudience()).isFalse();
    }

    @Test
    @DisplayName("sin rol ni usuario destino no la puede ver nadie")
    void audience() {
        assertThat(Notification.rehydrate().build().hasAudience()).isFalse();
        assertThat(Notification.rehydrate().targetRoles(List.of()).targetUserId(" ").build().hasAudience()).isFalse();
        assertThat(Notification.rehydrate().targetUserId("u-1").build().hasAudience()).isTrue();
        assertThat(Notification.rehydrate().targetRoles(List.of("ADMIN")).build().hasAudience()).isTrue();
    }

    @Test
    @DisplayName("marcar como leída conserva las lecturas anteriores")
    void markReadKeepsPreviousReaders() {
        Notification notification = Notification.rehydrate().readBy(Map.of("u-1", "2026-01-01T10:00")).build();

        notification.markReadBy("u-2", LocalDateTime.of(2026, 1, 2, 9, 0));

        assertThat(notification.getReadBy()).containsOnlyKeys("u-1", "u-2");
    }

    @Test
    @DisplayName("el stock bajo usa el mínimo de la fuente o, si no hay, 10 unidades")
    void lowStock() {
        assertThat(MedicationSnapshot.builder().stock(5).minStock(5).build().isLowStock()).isTrue();
        assertThat(MedicationSnapshot.builder().stock(6).minStock(5).build().isLowStock()).isFalse();
        assertThat(MedicationSnapshot.builder().stock(10).build().isLowStock()).isTrue();
        assertThat(MedicationSnapshot.builder().build().isLowStock()).isFalse();
    }

    @Test
    @DisplayName("la etiqueta de una atención completa el paciente o el médico que falte")
    void attentionLabel() {
        assertThat(ExternalItem.attentionLabel("Ana", "Dr. Ruiz", "Nueva consulta"))
                .isEqualTo("Ana · Dr. Ruiz");
        assertThat(ExternalItem.attentionLabel(null, "Dr. Ruiz", "Nueva consulta"))
                .isEqualTo(ExternalItem.UNKNOWN_PATIENT + " · Dr. Ruiz");
        assertThat(ExternalItem.attentionLabel("Ana", " ", "Nueva consulta"))
                .isEqualTo("Ana · " + ExternalItem.NO_DOCTOR_ASSIGNED);
        assertThat(ExternalItem.attentionLabel(null, null, "Nueva consulta")).isEqualTo("Nueva consulta");
    }

    @Test
    @DisplayName("una cita sin datos se describe con una frase genérica")
    void appointmentDescription() {
        assertThat(AppointmentSnapshot.builder().build().describeForNotification())
                .isEqualTo("Se registró una nueva cita.");
    }
}

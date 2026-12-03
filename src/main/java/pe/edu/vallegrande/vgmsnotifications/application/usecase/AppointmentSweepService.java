package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.AppointmentSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.AppointmentSweepUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AppointmentsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.NotificationType;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import reactor.core.publisher.Flux;

/**
 * Citas nuevas: al doctor asignado, no a todos los doctores.
 *
 * <p>Una cita nace ya asignada a un doctor de la especialidad y franja
 * elegidas, así que el aviso se dirige a esa persona con
 * {@code targetUserId} y se acompaña de la audiencia de agenda (ADMIN y
 * CASHIER). Si llegara sin doctor, se cae a la audiencia clínica para no
 * perder el aviso.</p>
 */
@Service
@RequiredArgsConstructor
public class AppointmentSweepService implements AppointmentSweepUseCase {

    private final AppointmentsClientPort appointmentsClient;
    private final SweepSettings settings;

    @Override
    public Flux<Notification> detect() {
        return appointmentsClient.fetchAll()
                .filter(appointment -> settings.isRecent(appointment.getCreatedAt()))
                .map(this::toNotification);
    }

    private Notification toNotification(AppointmentSnapshot appointment) {
        Notification.NewNotificationBuilder builder = Notification.create()
                .type(NotificationType.NEW_APPOINTMENT.getCode())
                .title("Nueva cita agendada")
                .message(appointment.describeForNotification())
                .severity(Severity.INFO)
                .sourceService(SourceService.APPOINTMENTS.getCode())
                .organizationId(Notification.organizationOf(appointment.getOrganizationId(), null))
                .referenceId(appointment.getId());
        if (appointment.hasAssignedDoctor()) {
            builder.targetUserId(appointment.getDoctorId())
                    .targetRoles(Constants.SCHEDULE_AUDIENCE);
        } else {
            builder.targetRoles(Constants.CLINICAL_AUDIENCE);
        }
        return builder.build();
    }
}

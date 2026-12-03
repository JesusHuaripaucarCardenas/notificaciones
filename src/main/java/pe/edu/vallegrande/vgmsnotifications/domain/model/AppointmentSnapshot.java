package pe.edu.vallegrande.vgmsnotifications.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Cita traída de ms-appointments.
 *
 * <p>A diferencia del resto de fuentes, una cita **ya nace asignada**: el
 * formulario obliga a elegir especialidad y doctor, y las franjas horarias
 * salen de los turnos disponibles de ese doctor. Por eso {@code doctorId} y
 * {@code specialtyId} no son opcionales en el origen, y la notificación puede
 * dirigirse a la persona exacta en vez de difundirse a todos los doctores.</p>
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class AppointmentSnapshot {

    /** Hora de la cita como se muestra en el aviso: 09:30. */
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final String id;

    /** Código público de la cita (CIT-XXXXXXXX), para el mensaje. */
    private final String appointmentCode;

    private final String organizationId;

    /** Doctor asignado. Es el destinatario puntual de la notificación. */
    private final String doctorId;

    private final String doctorName;

    /** Área/especialidad de la cita; el doctor asignado pertenece a ella. */
    private final String specialtyId;

    private final String specialtyName;

    private final String patientName;

    /** Fecha en formato yyyy-MM-dd, tal como la publica ms-appointments. */
    private final LocalDate appointmentDate;

    /** Hora en formato HH:mm. */
    private final LocalTime appointmentTime;

    private final String status;

    private final LocalDateTime createdAt;

    /** true si la cita trae un doctor concreto al que dirigir el aviso. */
    public boolean hasAssignedDoctor() {
        return doctorId != null && !doctorId.isBlank();
    }

    /** "Odontología · 16-10-2026 16:00" para el cuerpo del mensaje. */
    public String describeSchedule() {
        StringBuilder sb = new StringBuilder();
        if (specialtyName != null && !specialtyName.isBlank()) {
            sb.append(specialtyName).append(" · ");
        }
        if (appointmentDate != null) {
            sb.append(appointmentDate);
        }
        if (appointmentTime != null) {
            sb.append(' ').append(appointmentTime.format(TIME_FORMAT));
        }
        return sb.toString().trim();
    }

    /**
     * Cuerpo de la notificación: "Paciente Ana Ruiz. Odontología · 16-10-2026 16:00. CIT-0001".
     * Si la cita no trae ninguno de esos datos, una frase genérica.
     */
    public String describeForNotification() {
        StringBuilder sb = new StringBuilder();
        if (patientName != null && !patientName.isBlank()) {
            sb.append("Paciente ").append(patientName).append(". ");
        }
        String schedule = describeSchedule();
        if (!schedule.isBlank()) {
            sb.append(schedule).append(". ");
        }
        if (appointmentCode != null && !appointmentCode.isBlank()) {
            sb.append(appointmentCode);
        }
        String message = sb.toString().trim();
        return message.isEmpty() ? "Se registró una nueva cita." : message;
    }
}

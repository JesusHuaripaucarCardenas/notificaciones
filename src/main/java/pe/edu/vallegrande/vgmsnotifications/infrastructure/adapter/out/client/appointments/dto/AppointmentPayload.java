package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.appointments.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Cita publicada por ms-appointments. Los nombres siguen el contrato de su
 * {@code AppointmentResponse}; {@code createdAt} se recibe como texto para
 * tolerar diferencias de formato entre servicios.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AppointmentPayload(
        String id,
        String appointmentCode,
        String organizationId,
        String doctorId,
        String doctorName,
        String specialtyId,
        String specialtyName,
        String patientName,
        String appointmentDate,
        String appointmentTime,
        String status,
        String createdAt
) {
}

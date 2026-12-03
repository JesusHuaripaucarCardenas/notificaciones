package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.consultations.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Registro tal como lo publica el servicio de consultas (solo los campos que se
 * usan aquí). {@code createdAt} se recibe como texto para tolerar los distintos
 * formatos de fecha entre servicios.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ConsultationPayload(
        String id,
        String organizationId,
        String patientName,
        String medicName,
        String createdAt
) {
}

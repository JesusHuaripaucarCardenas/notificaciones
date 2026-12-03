package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Medicamento tal como lo publica ms-medications (solo los campos que se usan aquí). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MedicationPayload(
        String id,
        String organizationId,
        String commercialName,
        String genericName,
        Integer stock,
        Integer minStock,
        String expirationDate,
        String batchNumber,
        String status
) {

    /** Nombre comercial si existe; si no, el genérico. */
    public String resolvedName() {
        if (commercialName != null && !commercialName.isBlank()) {
            return commercialName;
        }
        return genericName != null && !genericName.isBlank() ? genericName : null;
    }
}

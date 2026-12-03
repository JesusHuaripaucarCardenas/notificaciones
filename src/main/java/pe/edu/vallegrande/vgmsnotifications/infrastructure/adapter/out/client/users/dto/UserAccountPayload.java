package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Cuenta tal como la publica vg-ms-users (solo los campos que se usan aquí). */
@JsonIgnoreProperties(ignoreUnknown = true)
public record UserAccountPayload(String username, String email, String organizationId) {
}

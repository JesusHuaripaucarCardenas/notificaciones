package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response;

/**
 * Un campo rechazado por Bean Validation. No devuelve el valor recibido: puede
 * ser un dato personal (un correo, una contraseña) y quien lo envió ya lo tiene.
 */
public record ValidationErrorResponse(String field, String message) {
}

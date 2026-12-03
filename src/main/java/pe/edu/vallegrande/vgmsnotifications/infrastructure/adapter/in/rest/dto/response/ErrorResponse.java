package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response;

/** Detalle de un error: código estable para el front y mensaje legible, sin detalles internos. */
public record ErrorResponse(String code, String message) {
}

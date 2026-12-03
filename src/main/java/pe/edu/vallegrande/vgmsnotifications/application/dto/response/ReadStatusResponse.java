package pe.edu.vallegrande.vgmsnotifications.application.dto.response;

/**
 * Lecturas de la bandeja de quien llama.
 *
 * @param count cuántas no había leído (al contar) o cuántas quedaron leídas (al marcar todas)
 */
public record ReadStatusResponse(long count) {
}

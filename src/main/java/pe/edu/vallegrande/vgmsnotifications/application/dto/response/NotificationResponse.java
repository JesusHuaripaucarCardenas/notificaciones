package pe.edu.vallegrande.vgmsnotifications.application.dto.response;

import lombok.Builder;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * Notificación tal como la consume el front. Mantiene exactamente los mismos
 * campos que la versión anterior del servicio para no romper el contrato.
 *
 * <p>Las fechas salen como {@link OffsetDateTime} en UTC, es decir con la
 * {@code Z} al final. Antes viajaban sin offset y el navegador las
 * interpretaba como hora local, adelantando o atrasando las notificaciones
 * según la zona de quien mirara la pantalla.</p>
 */
@Builder
public record NotificationResponse(
        String id,
        String organizationId,
        String type,
        String title,
        String message,
        String severity,
        String sourceService,
        String referenceId,
        List<String> targetRoles,
        String targetUserId,
        /** Quién hizo lo que se notifica; vacío en lo que detecta el barrido automático. */
        String actorName,
        String actorRole,
        /**
         * Nombre legible de {@code organizationId}. Solo viaja cuando quien lee
         * está viendo varias organizaciones a la vez (SUPER_ADMIN); para el
         * resto sobra, porque todo lo que ven es de la suya.
         */
        String organizationName,
        Map<String, String> readBy,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}

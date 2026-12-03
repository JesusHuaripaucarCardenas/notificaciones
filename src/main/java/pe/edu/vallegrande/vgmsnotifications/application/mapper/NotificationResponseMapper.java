package pe.edu.vallegrande.vgmsnotifications.application.mapper;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.NotificationResponse;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindOrganizationNameUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** Pasa el modelo de dominio {@link Notification} a la respuesta que consume el front. */
@Component
@RequiredArgsConstructor
public class NotificationResponseMapper {

    private final FindOrganizationNameUseCase findOrganizationName;

    /**
     * La respuesta tal como la ve esa persona: nombra la organización solo
     * cuando está viendo todas a la vez (SUPER_ADMIN sin organización elegida).
     * Para el resto el nombre sobra, porque todo lo que ve es de la suya.
     */
    public Mono<NotificationResponse> toReaderResponse(Notification notification, RequestIdentity reader) {
        if (reader.organizationId() != null) {
            return Mono.just(toResponse(notification));
        }
        return findOrganizationName.findName(notification.getOrganizationId())
                .map(name -> toResponse(notification, name))
                .defaultIfEmpty(toResponse(notification));
    }

    public NotificationResponse toResponse(Notification notification) {
        return toResponse(notification, null);
    }

    /**
     * Igual que {@link #toResponse(Notification)}, pero diciendo además de qué
     * organización viene.
     *
     * <p>Se usa con quien lee varias organizaciones a la vez (SUPER_ADMIN): en
     * una bandeja mezclada, "Nueva especialidad" no dice de cuál de ellas se
     * trata. El nombre viaja en su propio campo para que el front lo componga
     * en la frase que necesite.</p>
     *
     * @param organizationName nombre de la organización, o {@code null}/vacío para omitirlo
     */
    public NotificationResponse toResponse(Notification notification, String organizationName) {
        if (notification == null) {
            return null;
        }
        return NotificationResponse.builder()
                .id(notification.getId())
                .organizationId(notification.getOrganizationId())
                .type(notification.getType())
                .title(notification.getTitle())
                .message(notification.getMessage())
                .severity(notification.getSeverity() != null ? notification.getSeverity().name() : null)
                .sourceService(notification.getSourceService())
                .referenceId(notification.getReferenceId())
                .targetRoles(notification.getTargetRoles())
                .targetUserId(notification.getTargetUserId())
                .actorName(notification.getActorName())
                .actorRole(notification.getActorRole())
                .organizationName(blankToNull(organizationName))
                .readBy(notification.getReadBy())
                .status(notification.getStatus() != null ? notification.getStatus().getPersistedValue() : null)
                .createdAt(asUtc(notification.getCreatedAt()))
                .updatedAt(asUtc(notification.getUpdatedAt()))
                .build();
    }

    /** Un nombre en blanco es lo mismo que no tenerlo: que el front reciba null y no una cadena vacía. */
    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    /** El dominio guarda los instantes en UTC; aquí se declaran como tales. */
    private static OffsetDateTime asUtc(LocalDateTime instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}

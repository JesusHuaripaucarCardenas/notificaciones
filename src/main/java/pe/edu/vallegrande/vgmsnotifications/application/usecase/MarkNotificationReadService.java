package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationByIdUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationsForRolesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.MarkNotificationReadUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;

/**
 * Marca leída por usuario; "leído" vive en {@code read_by} (jsonb), no es un
 * booleano global. Solo puede marcarla quien la puede leer: misma
 * organización y dirigida a esa persona o a uno de sus roles.
 */
@Service
@RequiredArgsConstructor
public class MarkNotificationReadService implements MarkNotificationReadUseCase {

    private final NotificationRepositoryPort notificationRepository;
    private final FindNotificationByIdUseCase findNotificationById;
    private final FindNotificationsForRolesUseCase findNotificationsForRoles;
    private final AuditStoragePort auditStorage;

    @Override
    public Mono<Notification> markRead(String id, RequestIdentity reader) {
        Mono<Notification> operation = findNotificationById.findForReader(id, reader)
                .flatMap(notification -> {
                    notification.markReadBy(reader.userId(), LocalDateTime.now(Constants.SYSTEM_ZONE));
                    return notificationRepository.persist(notification);
                });
        return auditStorage.audit(operation, AuditEvent.Action.NOTIFICATION_MARK_READ,
                reader, id, Notification::getId);
    }

    /**
     * Toda la bandeja de quien llama, en una sola petición: las que no leyó
     * quedan leídas por él, una tras otra. Sale de la misma bandeja que ve,
     * así que no toca notificaciones de otra organización ni de otros roles.
     */
    @Override
    public Mono<Long> markAllRead(RequestIdentity reader) {
        Mono<Long> operation = findNotificationsForRoles.findActiveForReader(reader, Constants.MAX_LIMIT)
                .filter(notification -> !notification.isReadBy(reader.userId()))
                .concatMap(notification -> {
                    notification.markReadBy(reader.userId(), LocalDateTime.now(Constants.SYSTEM_ZONE));
                    return notificationRepository.persist(notification);
                })
                .count();
        return auditStorage.audit(operation, AuditEvent.Action.NOTIFICATION_MARK_ALL_READ,
                reader, null, marked -> null);
    }
}

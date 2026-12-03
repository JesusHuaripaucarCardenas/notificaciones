package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.DeactivateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationByIdUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/**
 * Soft-delete de una notificación, acotado a la organización de quien la pide
 * tanto al buscarla como al escribirla, y auditado con su resultado.
 */
@Service
@RequiredArgsConstructor
public class DeactivateNotificationService implements DeactivateNotificationUseCase {

    private final NotificationRepositoryPort notificationRepository;
    private final FindNotificationByIdUseCase findNotificationById;
    private final AuditStoragePort auditStorage;

    @Override
    public Mono<Notification> deactivate(String id, RequestIdentity actor) {
        Mono<Notification> operation = Mono.defer(() -> {
            // Una baja siempre ocurre dentro de una organización: sin tenant,
            // la escritura no tendría con qué acotarse.
            if (actor.organizationId() == null || actor.organizationId().isBlank()) {
                return Mono.error(ForbiddenOperationException.withoutOrganization());
            }
            return findNotificationById.findById(id, actor.organizationId())
                    .flatMap(notification -> {
                        notification.deactivate();
                        return notificationRepository.persist(notification);
                    });
        });
        return auditStorage.audit(operation, AuditEvent.Action.NOTIFICATION_DEACTIVATE,
                actor, id, Notification::getId);
    }
}

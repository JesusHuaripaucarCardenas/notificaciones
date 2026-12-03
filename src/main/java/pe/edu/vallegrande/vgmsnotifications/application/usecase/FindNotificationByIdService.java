package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationByIdUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/** Consulta por id, acotada al tenant de quien pregunta. */
@Service
@RequiredArgsConstructor
public class FindNotificationByIdService implements FindNotificationByIdUseCase {

    private final NotificationRepositoryPort notificationRepository;

    @Override
    public Mono<Notification> findById(String id, String organizationId) {
        return notificationRepository.findByIdScoped(id, organizationId)
                .switchIfEmpty(Mono.error(ResourceNotFoundException.notification(id)));
    }

    @Override
    public Mono<Notification> findForReader(String id, RequestIdentity reader) {
        if (!reader.receivesNotifications()) {
            return Mono.error(ForbiddenOperationException.outsideNotifications());
        }
        // Una notificación de la organización dirigida a otra persona responde
        // igual que una inexistente: 404, sin revelar que existe.
        return findById(id, reader.organizationId())
                .filter(notification -> notification.isAddressedTo(
                        reader.targetUserIds(), reader.notificationRoles()))
                .switchIfEmpty(Mono.error(ResourceNotFoundException.notification(id)));
    }
}

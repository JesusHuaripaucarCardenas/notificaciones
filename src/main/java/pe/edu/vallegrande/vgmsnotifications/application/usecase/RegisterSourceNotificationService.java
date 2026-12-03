package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.CreateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.RegisterSourceNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import reactor.core.publisher.Mono;

/**
 * Alta idempotente usada por el barrido: no repite lo ya notificado en la
 * organización. La consulta previa ahorra escrituras; la garantía ante
 * barridos concurrentes la da el índice único de activas que usa el alta.
 */
@Service
@RequiredArgsConstructor
public class RegisterSourceNotificationService implements RegisterSourceNotificationUseCase {

    private final NotificationRepositoryPort notificationRepository;
    private final CreateNotificationUseCase createNotification;

    @Override
    public Mono<Void> createIfNotDuplicate(Notification notification) {
        if (notification.getReferenceId() == null) {
            return createNotification.create(notification).then();
        }
        return notificationRepository
                .existsActiveByTypeAndReference(notification.getType(), notification.getReferenceId(),
                        notification.getOrganizationId())
                .flatMap(exists -> Boolean.TRUE.equals(exists) ? Mono.empty() : createNotification.create(notification))
                .then();
    }
}

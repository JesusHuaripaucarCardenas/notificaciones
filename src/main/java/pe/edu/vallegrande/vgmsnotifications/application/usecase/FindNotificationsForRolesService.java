package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationsForRolesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Comparator;

/** Bandeja del usuario: une lo dirigido a cada uno de sus roles. */
@Service
@RequiredArgsConstructor
public class FindNotificationsForRolesService implements FindNotificationsForRolesUseCase {

    private final NotificationRepositoryPort notificationRepository;

    @Override
    public Flux<Notification> findActiveForReader(RequestIdentity reader, int limit) {
        // SUPER_ADMIN no recibe notificaciones: bandeja vacía sin consultar nada.
        if (!reader.receivesNotifications()) {
            return Flux.empty();
        }
        return Flux.fromIterable(reader.notificationRoles())
                .flatMap(role -> notificationRepository.findActiveForRole(
                        role, reader.targetUserIds(), reader.organizationId(), limit))
                .distinct(Notification::getId)
                .sort(Comparator.comparing(Notification::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .take(limit);
    }

    /** La misma bandeja que ve en pantalla, contando solo lo que no leyó. */
    @Override
    public Mono<Long> countUnreadForReader(RequestIdentity reader) {
        return findActiveForReader(reader, Constants.MAX_LIMIT)
                .filter(notification -> !notification.isReadBy(reader.userId()))
                .count();
    }
}

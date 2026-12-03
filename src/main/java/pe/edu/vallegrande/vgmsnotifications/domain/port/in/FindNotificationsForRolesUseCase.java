package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/** Bandeja de un usuario: lo dirigido a cualquiera de sus roles o a él en persona. */
public interface FindNotificationsForRolesUseCase {

    /** Activas, sin repetidas y más recientes primero; vacía para quien no recibe notificaciones. */
    Flux<Notification> findActiveForReader(RequestIdentity reader, int limit);

    /** Cuántas de su bandeja (como mucho {@code Constants.MAX_LIMIT}) no leyó todavía. */
    Mono<Long> countUnreadForReader(RequestIdentity reader);
}

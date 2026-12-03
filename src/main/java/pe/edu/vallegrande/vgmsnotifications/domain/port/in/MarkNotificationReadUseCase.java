package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/** Marca como leídas, por quien las está leyendo, una notificación o toda su bandeja. */
public interface MarkNotificationReadUseCase {

    Mono<Notification> markRead(String id, RequestIdentity reader);

    /** Marca leída toda su bandeja de una vez; devuelve cuántas no había leído. */
    Mono<Long> markAllRead(RequestIdentity reader);
}

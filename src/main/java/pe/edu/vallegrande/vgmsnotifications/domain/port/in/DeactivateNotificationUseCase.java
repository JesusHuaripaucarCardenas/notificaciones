package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/** Desactiva (soft-delete) una notificación de la organización de quien la pide. */
public interface DeactivateNotificationUseCase {

    Mono<Notification> deactivate(String id, RequestIdentity actor);
}

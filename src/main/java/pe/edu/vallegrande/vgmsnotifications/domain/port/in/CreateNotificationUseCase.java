package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/** Crea una notificación aplicando valores por defecto y validando sus invariantes. */
public interface CreateNotificationUseCase {

    /** Alta interna (barrido de fuentes), sin una persona detrás. */
    Mono<Notification> create(Notification notification);

    /** Alta pedida por una persona: además deja auditoría con su identidad y el resultado. */
    Mono<Notification> createOnBehalfOf(Notification notification, RequestIdentity actor, AuditEvent.Action action);
}

package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/** Busca una notificación por id, acotada a la organización de quien consulta. */
public interface FindNotificationByIdUseCase {

    /** {@code organizationId} nulo o vacío = todas las organizaciones (solo SUPER_ADMIN). */
    Mono<Notification> findById(String id, String organizationId);

    /**
     * La notificación tal como la puede leer esa persona: dentro de su
     * organización, dirigida a ella o a uno de sus roles, y solo si participa
     * de las notificaciones. SUPER_ADMIN no
     * recibe ninguna, así que tampoco alcanza una suelta conociendo su id.
     */
    Mono<Notification> findForReader(String id, RequestIdentity reader);
}

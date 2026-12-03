package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityAction;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityEntity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/** Deja constancia de que alguien hizo algo, con su nombre y su rol. */
public interface ReportActivityUseCase {

    Mono<Notification> report(ActivityAction action, ActivityEntity entity,
                              String entityId, String entityLabel, RequestIdentity actor);
}

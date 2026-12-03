package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.CreateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.ReportActivityUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityAction;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityEntity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.DisplayText;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import reactor.core.publisher.Mono;

/**
 * Convierte "fulano hizo esto" en una notificación para su organización.
 *
 * <p><b>Por qué existe.</b> El barrido automático mira el estado de las
 * fuentes, no las acciones, y ninguna de ellas publica quién tocó el registro.
 * El único que sabe quién hizo qué es el propio cliente que acaba de hacerlo,
 * así que lo reporta él.</p>
 *
 * <p><b>Qué pone el cliente y qué pone el servidor.</b> El cliente solo dice la
 * acción, el tipo de registro y cómo se llama. El nombre de quien actúa, su rol
 * y la organización salen del token; el texto y la audiencia, de este servicio.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportActivityService implements ReportActivityUseCase {

    private final CreateNotificationUseCase createNotification;

    @Override
    public Mono<Notification> report(ActivityAction action, ActivityEntity entity,
                                     String entityId, String entityLabel, RequestIdentity actor) {
        return Mono.fromSupplier(() -> build(action, entity, entityId, entityLabel, actor))
                .flatMap(notification -> createNotification.createOnBehalfOf(
                        notification, actor, AuditEvent.Action.ACTIVITY_REPORT))
                .doOnSuccess(saved -> log.info("Actividad registrada: {} sobre {}", action, entity));
    }

    private Notification build(ActivityAction action, ActivityEntity entity,
                               String entityId, String entityLabel, RequestIdentity actor) {
        // SUPER_ADMIN puede leer sin acotarse a una organización, pero no puede
        // actuar "desde ninguna": sin tenant no se sabría a quién mostrarle esto.
        if (actor.organizationId() == null || actor.organizationId().isBlank()) {
            throw BusinessValidationException.activityWithoutOrganization();
        }
        // El nombre lo escribe el cliente y queda dentro del mensaje: se normaliza
        // antes de usarlo (SEC-016).
        String label = DisplayText.normalize(entityLabel);
        if (label.isEmpty()) {
            throw BusinessValidationException.activityWithoutLabel();
        }
        return Notification.create()
                .type(entity.typeFor(action))
                .title(action.title(entity))
                .message(message(action, entity, label, actor.displayName()))
                .severity(Severity.INFO)
                .sourceService(entity.getSource().getCode())
                .organizationId(actor.organizationId())
                .referenceId(entityId)
                .targetRoles(entity.getAudience())
                .actorUserId(actor.userId())
                .actorName(actor.displayName())
                .actorRole(actor.mainRole())
                .build();
    }

    /**
     * Frase completa y con sujeto: "Geovani Sandoval Rosales registró el
     * medicamento «Paracetamol 500mg»." Lleva el nombre dentro aunque además
     * viaje en {@code actorName} para que se entienda sola en los reportes.
     */
    private String message(ActivityAction action, ActivityEntity entity,
                           String entityLabel, String actorName) {
        String who = actorName == null || actorName.isBlank() ? "Alguien" : actorName;
        return who + " " + action.getVerb() + " " + entity.getArticle() + " "
                + entity.getLabel() + " «" + entityLabel + "».";
    }
}

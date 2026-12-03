package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ResourceNotFoundException;

/**
 * Registro de auditoría de una operación sensible (SEC-019): quién, sobre qué
 * recurso, en qué organización y con qué resultado. El cuándo y el id de
 * correlación los pone el adaptador al escribirlo.
 *
 * <p>Solo lleva identificadores, nunca el contenido de la notificación ni
 * datos del token.</p>
 *
 * @param action         operación auditada
 * @param actorUserId    {@code sub} de quien la ejecuta
 * @param organizationId tenant en el que ocurre
 * @param resourceId     id de la notificación afectada (vacío si no llegó a existir)
 * @param result         resultado de la operación
 */
public record AuditEvent(Action action, String actorUserId, String organizationId,
                         String resourceId, Result result) {

    /** Operaciones que dejan rastro de auditoría. */
    public enum Action {
        NOTIFICATION_CREATE,
        NOTIFICATION_DEACTIVATE,
        NOTIFICATION_MARK_READ,
        /** Marcar de una vez como leída toda la bandeja de quien llama. */
        NOTIFICATION_MARK_ALL_READ,
        ACTIVITY_REPORT,
        /** Correo con los datos de acceso de un usuario recién creado. */
        WELCOME_EMAIL_SEND
    }

    /** Resultado de la operación auditada. */
    public enum Result {
        SUCCESS,
        DUPLICATE_IGNORED,
        /** La operación terminó bien pero no tuvo efecto (p. ej. correo sin SMTP configurado). */
        SKIPPED,
        DENIED,
        NOT_FOUND,
        FAILURE;

        /** Resultado de una operación que terminó con este error. */
        public static Result of(Throwable error) {
            if (error instanceof ForbiddenOperationException) {
                return DENIED;
            }
            if (error instanceof ResourceNotFoundException) {
                return NOT_FOUND;
            }
            return FAILURE;
        }
    }

    public static AuditEvent of(Action action, RequestIdentity actor, String resourceId, Result result) {
        return new AuditEvent(action,
                actor != null ? actor.userId() : null,
                actor != null ? actor.organizationId() : null,
                resourceId, result);
    }
}

package pe.edu.vallegrande.vgmsnotifications.domain.exception;

/**
 * El usuario autenticado no puede operar sobre este recurso u organización.
 *
 * <p>El motivo ({@link Reason}) es solo para el log: al cliente le llega
 * siempre el mismo mensaje público, sin detalles de roles ni del token.</p>
 */
public class ForbiddenOperationException extends RuntimeException {

    /** Por qué se negó la operación; se registra, no se responde. */
    public enum Reason {
        /** SUPER_ADMIN administra la plataforma y no participa de las notificaciones de las sedes. */
        OUTSIDE_NOTIFICATIONS,
        /** El token no dice a qué organización pertenece quien llama. */
        WITHOUT_ORGANIZATION,
        /** El destinatario del correo de acceso no es una cuenta de la organización de quien lo pide. */
        RECIPIENT_OUTSIDE_ORGANIZATION
    }

    private final Reason reason;

    private ForbiddenOperationException(Reason reason) {
        super(reason.name());
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }

    public static ForbiddenOperationException outsideNotifications() {
        return new ForbiddenOperationException(Reason.OUTSIDE_NOTIFICATIONS);
    }

    public static ForbiddenOperationException withoutOrganization() {
        return new ForbiddenOperationException(Reason.WITHOUT_ORGANIZATION);
    }

    public static ForbiddenOperationException recipientOutsideOrganization() {
        return new ForbiddenOperationException(Reason.RECIPIENT_OUTSIDE_ORGANIZATION);
    }
}

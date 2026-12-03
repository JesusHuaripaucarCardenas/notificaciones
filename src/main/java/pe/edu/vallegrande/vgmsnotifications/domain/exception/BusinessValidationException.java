package pe.edu.vallegrande.vgmsnotifications.domain.exception;

/**
 * Regla de negocio incumplida. La lanzan el modelo de dominio y los servicios
 * de aplicación; nunca se usa para errores de formato (eso es Bean Validation).
 *
 * <p>El constructor es privado: cada regla es un valor de {@link Rule}, con su
 * mensaje público fijo. El handler responde con ese texto y registra solo el
 * nombre de la regla, así que ningún dato de la petición llega a la respuesta
 * ni al log por esta vía.</p>
 */
public class BusinessValidationException extends RuntimeException {

    /** Catálogo cerrado de reglas, cada una con el texto que ve el usuario. */
    public enum Rule {
        /** Una notificación sin roles ni usuario destino no le llegaría a nadie. */
        WITHOUT_AUDIENCE("La notificación debe tener al menos un rol destino o un usuario destino"),
        /** Una actividad sin organización no se sabría a quién mostrársela. */
        ACTIVITY_WITHOUT_ORGANIZATION("No se puede registrar la actividad sin una organización: "
                + "seleccione la organización en la que está trabajando"),
        /** Un alta manual sin clave se duplicaría si el cliente reintenta la petición. */
        WITHOUT_IDEMPOTENCY_KEY("Indique un identificador de referencia (8 a 64 letras, números o "
                + "guiones) para que reintentar no duplique la notificación"),
        /** El nombre del registro no tiene texto legible una vez normalizado. */
        ACTIVITY_WITHOUT_LABEL("Indique el nombre del registro con texto legible"),
        /** Un correo sin el formato algo@dominio no se puede entregar. */
        INVALID_EMAIL("El correo no tiene un formato válido");

        private final String publicMessage;

        Rule(String publicMessage) {
            this.publicMessage = publicMessage;
        }

        public String publicMessage() {
            return publicMessage;
        }
    }

    private final Rule rule;

    private BusinessValidationException(Rule rule) {
        super(rule.name());
        this.rule = rule;
    }

    public Rule getRule() {
        return rule;
    }

    public static BusinessValidationException withoutAudience() {
        return new BusinessValidationException(Rule.WITHOUT_AUDIENCE);
    }

    public static BusinessValidationException activityWithoutLabel() {
        return new BusinessValidationException(Rule.ACTIVITY_WITHOUT_LABEL);
    }

    public static BusinessValidationException withoutIdempotencyKey() {
        return new BusinessValidationException(Rule.WITHOUT_IDEMPOTENCY_KEY);
    }

    public static BusinessValidationException invalidEmail() {
        return new BusinessValidationException(Rule.INVALID_EMAIL);
    }

    public static BusinessValidationException activityWithoutOrganization() {
        return new BusinessValidationException(Rule.ACTIVITY_WITHOUT_ORGANIZATION);
    }
}

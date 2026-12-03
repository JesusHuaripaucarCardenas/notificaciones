package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/**
 * Lo que una persona acaba de hacer sobre un registro, tal como lo reporta el
 * front en cuanto la operación le responde bien.
 *
 * <p>El verbo vive aquí y no en el front a propósito: el texto de la
 * notificación es una decisión de este servicio, y así una misma acción se lee
 * igual venga de donde venga. El front solo dice <em>qué</em> pasó.</p>
 */
public enum ActivityAction {

    CREATED("registró"),
    UPDATED("actualizó"),
    DEACTIVATED("dio de baja"),
    RESTORED("reactivó"),
    /** Anulación con devolución de stock, propia de las donaciones. */
    REVOKED("revocó");

    private final String verb;

    ActivityAction(String verb) {
        this.verb = verb;
    }

    /** Verbo en pasado y tercera persona: "registró", "actualizó"... */
    public String getVerb() {
        return verb;
    }

    /**
     * Título de la notificación para esta acción sobre esa entidad, concordando
     * en género ("Nuevo medicamento", "Nueva especialidad").
     */
    public String title(ActivityEntity entity) {
        String label = entity.getLabel();
        boolean feminine = entity.isFeminine();
        return switch (this) {
            case CREATED -> (feminine ? "Nueva " : "Nuevo ") + label;
            case UPDATED -> capitalize(label) + (feminine ? " actualizada" : " actualizado");
            case DEACTIVATED -> capitalize(label) + (feminine ? " dada de baja" : " dado de baja");
            case RESTORED -> capitalize(label) + (feminine ? " reactivada" : " reactivado");
            case REVOKED -> capitalize(label) + (feminine ? " revocada" : " revocado");
        };
    }

    private static String capitalize(String text) {
        return text.substring(0, 1).toUpperCase() + text.substring(1);
    }
}

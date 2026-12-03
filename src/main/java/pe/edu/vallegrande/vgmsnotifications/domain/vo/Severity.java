package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/** Criticidad de la notificación. Coincide con {@code CHECK (severity IN (...))} de la tabla. */
public enum Severity {

    INFO,
    WARNING,
    CRITICAL;

    public static final Severity DEFAULT = INFO;

    /** Tolerante a nulos: devuelve {@code null} si el valor no es reconocido. */
    public static Severity from(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase();
        for (Severity severity : values()) {
            if (severity.name().equals(value)) {
                return severity;
            }
        }
        return null;
    }

    public static boolean isValid(String raw) {
        return from(raw) != null;
    }
}

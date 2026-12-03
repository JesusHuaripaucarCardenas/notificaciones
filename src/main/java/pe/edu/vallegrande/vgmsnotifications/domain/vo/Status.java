package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/**
 * Estados estándar con soft-delete (sección 7 del estándar de arquitectura).
 *
 * <p>Desviación documentada: el estándar define los códigos {@code A/I/S/P}, pero la
 * tabla compartida {@code notifications} ya existe con
 * {@code CHECK (status IN ('ACTIVE','INACTIVE'))} y el front lee ese mismo texto, así
 * que lo que se persiste es el nombre del enum. El código corto se expone en
 * {@link #getCode()} para cuando la base de datos pueda migrarse.</p>
 */
public enum Status {

    ACTIVE("A", "Entidad activa y operacional"),
    INACTIVE("I", "Eliminación suave — entidad preservada"),
    SUSPENDED("S", "Temporalmente deshabilitada"),
    PENDING("P", "Esperando activación");

    private final String code;
    private final String description;

    Status(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    /** Valor tal como se guarda en la columna {@code status}. */
    public String getPersistedValue() {
        return name();
    }

    /** Tolerante a nulos y a códigos cortos; devuelve {@code null} si no reconoce el valor. */
    public static Status from(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String value = raw.trim().toUpperCase();
        for (Status status : values()) {
            if (status.name().equals(value) || status.code.equals(value)) {
                return status;
            }
        }
        return null;
    }
}

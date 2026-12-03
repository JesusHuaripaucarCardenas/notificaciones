package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/**
 * Tipos que genera el barrido automático. El campo {@code type} del dominio se
 * mantiene como texto porque hay tipos que no pasan por el scheduler: los que
 * crea a mano un ADMIN, y los {@code ACTIVITY_*} que reporta el front (ver
 * {@code ActivityEntity#tipoDe}).
 *
 * <p>Ya no están NEW_MEDICATION ni NEW_SPECIALTY: esas altas las reporta el
 * front firmadas con quien las hizo, y detectarlas además por barrido duplicaba
 * el aviso. Las filas antiguas con esos valores siguen leyéndose sin problema,
 * porque la columna guarda texto.</p>
 */
public enum NotificationType {

    LOW_STOCK,
    EXPIRING_SOON,
    NEW_THERAPY,
    NEW_CONSULTATION,
    NEW_APPOINTMENT;

    /** Valor que se guarda en la columna {@code type}. */
    public String getCode() {
        return name();
    }
}

package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Parámetros del barrido de fuentes.
 *
 * @param pollInterval          cada cuánto corre el reloj; también define la ventana de novedad
 * @param onDemandMinInterval   mínimo entre dos revisiones de la misma organización
 * @param expirationWarningDays días de anticipación para avisar un vencimiento
 */
public record SweepSettings(Duration pollInterval, Duration onDemandMinInterval, int expirationWarningDays) {

    /** Ventana de novedad: 3 intervalos de sondeo, para no perder items por pequeños retrasos. */
    public static final int RECENT_WINDOW_INTERVALS = 3;

    /** true si lo creado en {@code createdAt} cae dentro de la ventana de novedad. */
    public boolean isRecent(LocalDateTime createdAt) {
        if (createdAt == null) {
            return false;
        }
        Duration window = pollInterval.multipliedBy(RECENT_WINDOW_INTERVALS);
        return createdAt.isAfter(LocalDateTime.now(Constants.SYSTEM_ZONE).minus(window));
    }
}

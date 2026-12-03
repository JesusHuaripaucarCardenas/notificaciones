package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.LocalTime;

/**
 * Lectura tolerante de las fechas que publican los microservicios de origen.
 *
 * <p>Cada fuente sella sus fechas a su manera: con offset ({@code 2026-10-21T15:00:00Z}),
 * sin él ({@code 2026-10-21T15:00:00}) o solo el día. Una fecha que no se pueda
 * leer no es un error: el item simplemente no cuenta como novedad.</p>
 */
public final class SourceDate {

    private static final int ISO_DATE_LENGTH = 10;

    private SourceDate() {
    }

    /**
     * @return el instante en la zona del sistema ({@link Constants#SYSTEM_ZONE}),
     *         o {@code null} si el texto no es una fecha y hora reconocible
     */
    public static LocalDateTime parseDateTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(raw, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                    .atZoneSameInstant(Constants.SYSTEM_ZONE)
                    .toLocalDateTime();
        } catch (DateTimeParseException withoutOffset) {
            try {
                return LocalDateTime.parse(raw, DateTimeFormatter.ISO_DATE_TIME);
            } catch (DateTimeParseException unreadable) {
                return null;
            }
        }
    }

    /** @return la hora ({@code HH:mm} o {@code HH:mm:ss}), o {@code null} si no se puede leer. */
    public static LocalTime parseTime(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalTime.parse(raw.trim(), DateTimeFormatter.ISO_LOCAL_TIME);
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }

    /** @return el día ({@code yyyy-MM-dd}, ignorando la hora si la trae), o {@code null}. */
    public static LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String day = raw.length() >= ISO_DATE_LENGTH ? raw.substring(0, ISO_DATE_LENGTH) : raw;
        try {
            return LocalDate.parse(day, DateTimeFormatter.ISO_DATE);
        } catch (DateTimeParseException unreadable) {
            return null;
        }
    }
}

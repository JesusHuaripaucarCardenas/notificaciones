package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class SourceDateTest {

    @Test
    @DisplayName("parsea fechas ISO con y sin zona, y tolera formatos desconocidos")
    void parsesDateTimes() {
        assertThat(SourceDate.parseDateTime("2026-03-01T10:15:30")).isNotNull();
        assertThat(SourceDate.parseDateTime("2026-03-01T10:15:30.123")).isNotNull();
        assertThat(SourceDate.parseDateTime("01/03/2026")).isNull();
        assertThat(SourceDate.parseDateTime(null)).isNull();
        assertThat(SourceDate.parseDateTime("  ")).isNull();
    }

    @Test
    @DisplayName("una fecha con offset se convierte al instante equivalente en UTC")
    void offsetIsNormalizedToUtc() {
        // Las 10:15 en Lima (-05:00) son las 15:15 UTC: el mismo instante.
        assertThat(SourceDate.parseDateTime("2026-03-01T10:15:30-05:00"))
                .isEqualTo(LocalDateTime.of(2026, 3, 1, 15, 15, 30));
        assertThat(SourceDate.parseDateTime("2026-03-01T15:15:30Z"))
                .isEqualTo(LocalDateTime.of(2026, 3, 1, 15, 15, 30));
    }

    @Test
    @DisplayName("una fecha sin offset se toma como UTC, que es lo que publican los servicios de origen")
    void naiveDateIsTreatedAsUtc() {
        assertThat(SourceDate.parseDateTime("2026-03-01T15:15:30"))
                .isEqualTo(LocalDateTime.of(2026, 3, 1, 15, 15, 30));
    }

    @Test
    @DisplayName("el día se lee aunque venga con hora, y un formato desconocido da null")
    void parsesDates() {
        assertThat(SourceDate.parseDate("2026-12-31")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(SourceDate.parseDate("2026-12-31T08:00:00")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(SourceDate.parseDate("31/12/2026")).isNull();
        assertThat(SourceDate.parseDate(null)).isNull();
    }
}

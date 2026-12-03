package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DisplayTextTest {

    @Test
    @DisplayName("quita controles, formato invisible y marcado, y colapsa espacios")
    void normalizes() {
        assertThat(DisplayText.normalize(" Para\tcetamol\r\n<script>500</script>​ mg ")).isEqualTo("Para cetamol script 500 /script mg");
        assertThat(DisplayText.normalize("Cardiología")).isEqualTo("Cardiología");
        assertThat(DisplayText.normalize(null)).isEmpty();
        assertThat(DisplayText.normalize("\u0000<>")).isEmpty();
    }
}

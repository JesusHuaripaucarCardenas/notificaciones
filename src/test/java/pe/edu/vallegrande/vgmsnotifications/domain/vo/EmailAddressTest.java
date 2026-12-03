package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class EmailAddressTest {

    @Test
    @DisplayName("guarda la dirección sin espacios alrededor")
    void stripsSpaces() {
        assertThat(EmailAddress.of("  ana@correo.com ").value()).isEqualTo("ana@correo.com");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"esto no es un correo", "ana@correo", "@correo.com", "ana@@correo.com", "ana @correo.com"})
    @DisplayName("rechaza lo que no tiene formato de correo")
    void rejectsInvalidFormat(String value) {
        assertThatThrownBy(() -> EmailAddress.of(value))
                .isInstanceOf(BusinessValidationException.class)
                .extracting(error -> ((BusinessValidationException) error).getRule())
                .isEqualTo(BusinessValidationException.Rule.INVALID_EMAIL);
    }

    @Test
    @DisplayName("rechaza una dirección más larga que el máximo")
    void rejectsTooLong() {
        String local = "a".repeat(EmailAddress.MAX_LENGTH);
        assertThatThrownBy(() -> EmailAddress.of(local + "@correo.com"))
                .isInstanceOf(BusinessValidationException.class);
    }

    @Test
    @DisplayName("la misma casilla no distingue mayúsculas")
    void sameMailboxIgnoresCase() {
        assertThat(EmailAddress.of("Ana@Correo.com").sameMailboxAs(" ana@correo.COM")).isTrue();
        assertThat(EmailAddress.of("ana@correo.com").sameMailboxAs("otra@correo.com")).isFalse();
        assertThat(EmailAddress.of("ana@correo.com").sameMailboxAs(null)).isFalse();
    }
}

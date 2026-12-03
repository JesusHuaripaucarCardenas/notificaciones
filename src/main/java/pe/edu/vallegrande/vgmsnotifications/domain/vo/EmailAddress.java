package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Dirección de correo de una persona: la regla de formato vive aquí y no se
 * repite en cada flujo que manda un correo.
 *
 * <p>Se guarda sin espacios alrededor. Dos direcciones son la misma persona
 * aunque difieran en mayúsculas ({@link #sameMailboxAs}).</p>
 *
 * @param value la dirección, ya validada
 */
public record EmailAddress(String value) {

    /** Largo máximo aceptado, el mismo de la cuenta en vg-ms-users. */
    public static final int MAX_LENGTH = 150;

    /** Algo@dominio.tld, sin espacios: lo que un servidor SMTP puede entregar. */
    private static final Pattern FORMAT = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    public EmailAddress {
        value = value == null ? "" : value.strip();
        if (value.isEmpty() || value.length() > MAX_LENGTH || !FORMAT.matcher(value).matches()) {
            throw BusinessValidationException.invalidEmail();
        }
    }

    public static EmailAddress of(String value) {
        return new EmailAddress(value);
    }

    /** La misma casilla, sin distinguir mayúsculas. */
    public boolean sameMailboxAs(String other) {
        return other != null && value.toLowerCase(Locale.ROOT).equals(other.strip().toLowerCase(Locale.ROOT));
    }

    @Override
    public String toString() {
        return value;
    }
}

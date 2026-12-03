package pe.edu.vallegrande.vgmsnotifications.domain.model;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;

import java.util.Locale;

/**
 * Cuenta registrada en vg-ms-users, con solo lo necesario para comprobar que el
 * destinatario de un correo de acceso pertenece a la organización de quien lo
 * envía (SEC-020).
 *
 * @param username       usuario de acceso
 * @param email          correo registrado
 * @param organizationId organización de la cuenta; {@code null} si no está confirmada
 */
public record UserAccountSnapshot(String username, String email, String organizationId) {

    /**
     * Si esta cuenta es la del destinatario de la invitación dentro de esa
     * organización: mismo usuario, mismo correo (sin distinguir mayúsculas) y
     * la misma organización. Sin organización en cualquiera de los dos lados la
     * pertenencia no está confirmada y la respuesta es no (SEC-021).
     */
    public boolean isRecipientOf(UserInvitation invitation, String expectedOrganizationId) {
        return isAccountOf(invitation) && organizationId != null && organizationId.equals(expectedOrganizationId);
    }

    /**
     * Si esta cuenta es la del destinatario, sin mirar la organización: mismo
     * usuario y mismo correo. Solo sirve para quien actúa sobre toda la
     * plataforma (SUPER_ADMIN); el resto pasa por {@link #isRecipientOf}.
     */
    public boolean isAccountOf(UserInvitation invitation) {
        if (invitation == null || username == null || email == null) {
            return false;
        }
        return normalized(username).equals(normalized(invitation.username()))
                && invitation.email() != null && invitation.email().sameMailboxAs(email);
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}

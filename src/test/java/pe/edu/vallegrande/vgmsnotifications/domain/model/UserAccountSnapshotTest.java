package pe.edu.vallegrande.vgmsnotifications.domain.model;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailAddress;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;

import static org.assertj.core.api.Assertions.assertThat;

class UserAccountSnapshotTest {

    private final UserInvitation invitation = new UserInvitation(EmailAddress.of("Ana@Correo.com"), "Ana", "AQuispe");

    @Test
    @DisplayName("es el destinatario si coinciden usuario, correo y organización")
    void matchesRecipient() {
        assertThat(new UserAccountSnapshot("aquispe", "ana@correo.com", "org-1").isRecipientOf(invitation, "org-1")).isTrue();
    }

    @Test
    @DisplayName("no lo es con otro usuario, otro correo u otra organización")
    void rejectsOthers() {
        assertThat(new UserAccountSnapshot("otro", "ana@correo.com", "org-1").isRecipientOf(invitation, "org-1")).isFalse();
        assertThat(new UserAccountSnapshot("aquispe", "otra@correo.com", "org-1").isRecipientOf(invitation, "org-1")).isFalse();
        assertThat(new UserAccountSnapshot("aquispe", "ana@correo.com", "org-2").isRecipientOf(invitation, "org-1")).isFalse();
        assertThat(new UserAccountSnapshot(null, "ana@correo.com", null).isRecipientOf(invitation, "org-1")).isFalse();
        assertThat(new UserAccountSnapshot("aquispe", "ana@correo.com", null).isRecipientOf(null, "org-1")).isFalse();
    }

    @Test
    @DisplayName("sin organización confirmada en la cuenta o en quien envía, no es el destinatario (SEC-021)")
    void rejectsUnconfirmedOrganization() {
        assertThat(new UserAccountSnapshot("aquispe", "ana@correo.com", null).isRecipientOf(invitation, "org-1")).isFalse();
        assertThat(new UserAccountSnapshot("aquispe", "ana@correo.com", "org-1").isRecipientOf(invitation, null)).isFalse();
    }
}

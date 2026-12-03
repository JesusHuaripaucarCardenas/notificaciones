package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailAddress;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindOrganizationNameUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.UserAccountSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.MailClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.UsersClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailMessage;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SendWelcomeEmailServiceTest {

    @Mock
    private MailClientPort mailClient;

    @Mock
    private FindOrganizationNameUseCase findOrganizationName;

    @Mock
    private AuditStoragePort auditStorage;

    @Mock
    private UsersClientPort usersClient;

    @Captor
    private ArgumentCaptor<EmailMessage> message;

    @Captor
    private ArgumentCaptor<AuditEvent> audit;

    private SendWelcomeEmailService service;

    @BeforeEach
    void setUp() {
        service = new SendWelcomeEmailService(mailClient, findOrganizationName, auditStorage, usersClient,
                "https://sigrc.test/app/");
        when(auditStorage.record(any())).thenReturn(Mono.empty());
        // Como el adaptador real: las cuentas quedan en la organización consultada.
        when(usersClient.fetchAccounts(any())).thenAnswer(call -> Flux.just(
                new UserAccountSnapshot("aquispe", "ana@correo.com", call.getArgument(0)),
                new UserAccountSnapshot("a<b>", "ana@correo.com", call.getArgument(0))));
        when(findOrganizationName.findName(any())).thenReturn(Mono.empty());
        when(findOrganizationName.findName("org-huamanga")).thenReturn(Mono.just("Cáritas Huamanga"));
    }

    private static UserInvitation invitation() {
        return new UserInvitation(EmailAddress.of("ana@correo.com"), "Ana Quispe Flores", "aquispe");
    }

    private static RequestIdentity admin(String organizationId) {
        return new RequestIdentity("admin-1", List.of("admin-1"), List.of("ADMIN"), organizationId,
                "Admin Sede", "ADMIN");
    }

    private static RequestIdentity superAdmin() {
        return new RequestIdentity("root-1", List.of("root-1"), List.of(), null, "Plataforma", "SUPER_ADMIN");
    }

    private EmailMessage send(UserInvitation invitation, String organizationId) {
        return sendAs(invitation, organizationId == null ? superAdmin() : admin(organizationId));
    }

    private EmailMessage sendAs(UserInvitation invitation, RequestIdentity actor) {
        when(mailClient.isConfigured()).thenReturn(true);
        when(mailClient.send(any())).thenReturn(Mono.empty());
        Boolean sent = service.send(invitation, actor).block();
        assertThat(sent).isTrue();
        verify(mailClient).send(message.capture());
        return message.getValue();
    }

    @Test
    @DisplayName("el correo va al usuario nuevo con su usuario y el enlace, sin ninguna contraseña (SEC-002)")
    void sendsAccessData() {
        EmailMessage mail = send(invitation(), "org-huamanga");

        assertThat(mail.recipient().value()).isEqualTo("ana@correo.com");
        assertThat(mail.subject()).isEqualTo("Tu acceso a SisCáritas");
        assertThat(mail.textBody())
                .contains("Hola Ana")
                .contains("Cáritas Huamanga")
                .contains("aquispe")
                .contains("https://sigrc.test/app/login?perfil=1")
                .doesNotContain("Contraseña:");
        assertThat(mail.htmlBody()).contains("aquispe").doesNotContain(">Contraseña<");
    }

    @Test
    @DisplayName("el mensaje dice que la contraseña temporal la da quien creó la cuenta y cómo cambiarla")
    void explainsHowToChangePassword() {
        EmailMessage mail = send(invitation(), "org-huamanga");

        assertThat(mail.textBody()).contains(SendWelcomeEmailService.FIRST_LOGIN_NOTE);
        assertThat(mail.htmlBody()).contains("la persona que creó").contains("Mi perfil");
    }

    @Test
    @DisplayName("sin organización resuelta el correo sale igual, solo que sin nombrarla")
    void withoutOrganizationItStillGoesOut() {
        EmailMessage mail = send(invitation(), null);

        assertThat(mail.textBody()).contains("Te crearon una cuenta en SisCáritas.");
    }

    @Test
    @DisplayName("si el catálogo no conoce la organización, el correo sale sin nombrarla")
    void unknownOrganizationIsOmitted() {
        EmailMessage mail = send(invitation(), "org-desconocida");

        assertThat(mail.textBody()).contains("Te crearon una cuenta en SisCáritas.");
    }

    @Test
    @DisplayName("un nombre o un usuario con caracteres de HTML no rompen el cuerpo del mensaje")
    void escapesHtml() {
        EmailMessage mail = send(new UserInvitation(EmailAddress.of("ana@correo.com"), "A&na Quispe", "a<b>"), null);

        assertThat(mail.htmlBody()).contains("a&lt;b&gt;").contains("Hola A&amp;na");
    }

    @Test
    @DisplayName("sin servidor de correo configurado no se envía nada y tampoco se falla")
    void withoutSmtpItIsNotAnError() {
        when(mailClient.isConfigured()).thenReturn(false);

        Boolean sent = service.send(invitation(), admin("org-huamanga")).block();

        assertThat(sent).isFalse();
        verify(mailClient).isConfigured();
        verify(mailClient, never()).send(any());
        verifyNoMoreInteractions(mailClient);
        verifyNoInteractions(findOrganizationName);
    }

    @Test
    @DisplayName("el enlace no duplica la barra cuando la URL base ya la trae")
    void respectsBaseUrl() {
        service = new SendWelcomeEmailService(mailClient, findOrganizationName, auditStorage, usersClient,
                "https://sigrc.test");

        EmailMessage mail = send(invitation(), null);

        assertThat(mail.textBody()).contains("https://sigrc.test/login?perfil=1");
    }

    @Test
    @DisplayName("sin nombre de pila el saludo no queda colgando")
    void greetingWithoutName() {
        EmailMessage mail = send(new UserInvitation(EmailAddress.of("ana@correo.com"), "  ", "aquispe"), null);

        assertThat(mail.textBody()).startsWith("Hola,");
    }

    // ── Auditoría (SEC-019) ─────────────────────────────────────────────────

    @Test
    @DisplayName("un envío exitoso queda auditado con actor, organización y usuario, sin el correo")
    void successfulSendIsAudited() {
        send(invitation(), "org-huamanga");

        verify(auditStorage).record(audit.capture());
        AuditEvent event = audit.getValue();
        assertThat(event.action()).isEqualTo(AuditEvent.Action.WELCOME_EMAIL_SEND);
        assertThat(event.result()).isEqualTo(AuditEvent.Result.SUCCESS);
        assertThat(event.actorUserId()).isEqualTo("admin-1");
        assertThat(event.organizationId()).isEqualTo("org-huamanga");
        assertThat(event.resourceId()).isEqualTo("aquispe");
        assertThat(event.toString()).doesNotContain("ana@correo.com");
    }

    @Test
    @DisplayName("sin SMTP el intento queda auditado como omitido")
    void skippedSendIsAudited() {
        when(mailClient.isConfigured()).thenReturn(false);

        service.send(invitation(), admin("org-huamanga")).block();

        verify(auditStorage).record(audit.capture());
        assertThat(audit.getValue().result()).isEqualTo(AuditEvent.Result.SKIPPED);
    }

    @Test
    @DisplayName("si el servidor de correo falla, el fallo queda auditado y el error se propaga")
    void failedSendIsAudited() {
        when(mailClient.isConfigured()).thenReturn(true);
        when(mailClient.send(any())).thenReturn(Mono.error(new IllegalStateException("smtp caído")));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.send(invitation(), admin("org-huamanga")).block())
                .isInstanceOf(IllegalStateException.class);

        verify(auditStorage).record(audit.capture());
        assertThat(audit.getValue().result()).isEqualTo(AuditEvent.Result.FAILURE);
    }

    // ── Pertenencia del destinatario (SEC-020) ────────────────────────────────

    @Test
    @DisplayName("un destinatario que no es cuenta de la organización se rechaza: 403, sin correo y auditado")
    void recipientOutsideOrganizationIsRejected() {
        when(mailClient.isConfigured()).thenReturn(true);
        when(usersClient.fetchAccounts("org-huamanga")).thenReturn(Flux.just(
                new UserAccountSnapshot("otro", "otro@correo.com", "org-huamanga")));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.send(invitation(), admin("org-huamanga")).block())
                .isInstanceOf(ForbiddenOperationException.class);

        verify(mailClient, never()).send(any());
        verify(auditStorage).record(audit.capture());
        assertThat(audit.getValue().result()).isEqualTo(AuditEvent.Result.DENIED);
    }

    @Test
    @DisplayName("la misma cuenta registrada en otra organización tampoco recibe el correo")
    void accountOfAnotherOrganizationIsRejected() {
        when(mailClient.isConfigured()).thenReturn(true);
        when(usersClient.fetchAccounts("org-huamanga")).thenReturn(Flux.just(
                new UserAccountSnapshot("aquispe", "ana@correo.com", "org-lima")));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.send(invitation(), admin("org-huamanga")).block())
                .isInstanceOf(ForbiddenOperationException.class);
        verify(mailClient, never()).send(any());
    }

    @Test
    @DisplayName("sin organización solo envía SUPER_ADMIN: otro rol sin organización recibe 403 (SEC-021)")
    void roleWithoutOrganizationIsRejected() {
        when(mailClient.isConfigured()).thenReturn(true);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.send(invitation(), admin(null)).block())
                .isInstanceOf(ForbiddenOperationException.class);
        verify(mailClient, never()).send(any());
    }

    @Test
    @DisplayName("si vg-ms-users no responde, no se envía nada y el fallo queda auditado")
    void usersSourceFailureStopsTheEmail() {
        when(mailClient.isConfigured()).thenReturn(true);
        when(usersClient.fetchAccounts(any())).thenReturn(Flux.error(new IllegalStateException("caído")));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> service.send(invitation(), admin("org-huamanga")).block())
                .isInstanceOf(IllegalStateException.class);
        verify(mailClient, never()).send(any());
        verify(auditStorage).record(audit.capture());
        assertThat(audit.getValue().result()).isEqualTo(AuditEvent.Result.FAILURE);
    }
}

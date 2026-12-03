package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindOrganizationNameUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SendWelcomeEmailUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.MailClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.UsersClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailMessage;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;
import reactor.core.publisher.Mono;

/**
 * Arma y manda el correo de bienvenida del usuario recién creado.
 *
 * <p><b>Por qué vive aquí.</b> Ningún microservicio de la plataforma manda
 * correos y el realm de Keycloak no tiene servidor SMTP configurado.
 * Notificaciones ya es el servicio que avisa cosas a las personas, así que el
 * correo entra por la misma puerta: el front llama apenas ms-users responde
 * que el alta salió bien.</p>
 *
 * <p><b>Sin contraseñas (SEC-002).</b> La autenticación es de Keycloak (OIDC):
 * este servicio no recibe, guarda ni envía contraseñas. El correo da el usuario
 * y el enlace; la contraseña temporal se la entrega a la persona quien creó la
 * cuenta, y el mensaje le indica cambiarla desde Mi perfil al entrar. No se
 * persiste ni se escribe en los logs el correo del destinatario.</p>
 *
 * <p><b>Auditoría (SEC-019).</b> Escribirle a una persona desde la cuenta
 * del proyecto es una operación sensible: cada intento deja en el logger
 * {@code AUDIT} quién lo pidió, en qué organización, a qué usuario (por su
 * nombre de usuario, nunca el correo) y cómo terminó: enviado,
 * omitido por falta de SMTP o fallido.</p>
 *
 * <p><b>Pertenencia del destinatario (SEC-020).</b> Antes de enviar se
 * comprueba en vg-ms-users, la fuente confiable de cuentas, que exista una
 * cuenta con ese usuario y ese correo en la organización de quien lo pide.
 * Si no, se rechaza con 403 y no se envía nada: el endpoint no sirve para
 * escribir a direcciones arbitrarias ni de otra sede.</p>
 */
@Slf4j
@Service
public class SendWelcomeEmailService implements SendWelcomeEmailUseCase {

    private static final String SUBJECT = "Tu acceso a SisCáritas";

    private final MailClientPort mailClient;
    private final FindOrganizationNameUseCase findOrganizationName;
    private final AuditStoragePort auditStorage;
    private final UsersClientPort usersClient;
    private final String baseUrl;

    public SendWelcomeEmailService(MailClientPort mailClient,
                                   FindOrganizationNameUseCase findOrganizationName,
                                   AuditStoragePort auditStorage,
                                   UsersClientPort usersClient,
                                   @Value("${app.base-url}") String baseUrl) {
        this.mailClient = mailClient;
        this.findOrganizationName = findOrganizationName;
        this.auditStorage = auditStorage;
        this.usersClient = usersClient;
        this.baseUrl = withoutTrailingSlash(baseUrl);
    }

    /**
     * Quita las barras del final para que el enlace no salga con dos.
     *
     * <p>A mano y no con {@code replaceAll("/+$", "")}: ese patrón es de los que
     * degeneran en tiempo cuadrático ante una cadena larga de barras, y SonarQube
     * lo marca como riesgo de denegación de servicio. Aquí el valor viene de la
     * configuración, pero no cuesta nada hacerlo bien.</p>
     */
    private static String withoutTrailingSlash(String url) {
        if (url == null) {
            return "";
        }
        int end = url.length();
        while (end > 0 && url.charAt(end - 1) == '/') {
            end--;
        }
        return url.substring(0, end);
    }

    @Override
    public Mono<Boolean> send(UserInvitation invitation, RequestIdentity actor) {
        String username = invitation.username();
        return requireRecipientOfOrganization(invitation, actor)
                .then(Mono.defer(() -> deliver(invitation, actor.organizationId())))
                .flatMap(sent -> auditStorage.record(AuditEvent.of(AuditEvent.Action.WELCOME_EMAIL_SEND,
                                actor, username,
                                Boolean.TRUE.equals(sent) ? AuditEvent.Result.SUCCESS : AuditEvent.Result.SKIPPED))
                        .thenReturn(sent))
                .onErrorResume(error -> auditStorage.record(AuditEvent.of(AuditEvent.Action.WELCOME_EMAIL_SEND,
                                actor, username, AuditEvent.Result.of(error)))
                        .then(Mono.error(error)));
    }

    /**
     * La cuenta destinataria debe existir en vg-ms-users dentro de la
     * organización de quien envía (SEC-020, SEC-021). Sin organización solo
     * pasa SUPER_ADMIN, que da de alta cuentas de cualquier organización; para
     * cualquier otro rol, una organización que falta es un rechazo.
     */
    private Mono<Void> requireRecipientOfOrganization(UserInvitation invitation, RequestIdentity actor) {
        String organizationId = actor.organizationId();
        return usersClient.fetchAccounts(organizationId)
                .any(account -> actor.actsOnWholePlatform()
                        ? account.isAccountOf(invitation)
                        : account.isRecipientOf(invitation, organizationId))
                .flatMap(found -> Boolean.TRUE.equals(found)
                        ? Mono.<Void>empty()
                        : Mono.error(ForbiddenOperationException.recipientOutsideOrganization()));
    }

    private Mono<Boolean> deliver(UserInvitation invitation, String organizationId) {
        if (!mailClient.isConfigured()) {
            log.warn("Usuario creado sin correo de bienvenida: no hay servidor SMTP configurado");
            return Mono.just(false);
        }
        return findOrganizationName.findName(organizationId)
                .defaultIfEmpty("")
                .flatMap(organizationName -> mailClient.send(new EmailMessage(
                        invitation.email(), SUBJECT,
                        textBody(invitation, organizationName), htmlBody(invitation, organizationName))))
                .doOnSuccess(ignored -> log.info("Correo de bienvenida enviado"))
                .thenReturn(true);
    }

    /**
     * Cómo entra la primera vez sin que el correo lleve credenciales: la
     * contraseña temporal la da quien creó la cuenta y se cambia en Mi perfil.
     */
    static final String FIRST_LOGIN_NOTE = "Tu contraseña temporal te la entrega la persona que creó "
            + "tu cuenta. Apenas entres, cámbiala por una tuya: abre tu nombre abajo a la izquierda, "
            + "entra a Mi perfil y escríbela en el campo Contraseña.";

    /** Enlace que lleva al login y, una vez dentro, abre Mi perfil. */
    private String loginLink() {
        return baseUrl + "/login?perfil=1";
    }

    private String greeting(UserInvitation invitation) {
        String name = invitation.firstName();
        return name.isBlank() ? "Hola" : "Hola " + name;
    }

    private String introduction(String organizationName) {
        return organizationName == null || organizationName.isBlank()
                ? "Te crearon una cuenta en SisCáritas."
                : "Te crearon una cuenta en SisCáritas, en " + organizationName + ".";
    }

    private String textBody(UserInvitation invitation, String organizationName) {
        return greeting(invitation) + ",\n\n"
                + introduction(organizationName) + "\n\n"
                + "Usuario: " + invitation.username() + "\n\n"
                + "Entra desde aquí: " + loginLink() + "\n\n"
                + FIRST_LOGIN_NOTE + "\n\n"
                + "Este mensaje es automático, no hace falta responderlo.";
    }

    /**
     * El mismo texto en HTML, con estilos en línea: los clientes de correo
     * descartan las hojas de estilo y la mitad de las etiquetas modernas.
     */
    private String htmlBody(UserInvitation invitation, String organizationName) {
        return """
                <div style="font-family:Arial,Helvetica,sans-serif;background:#f1f5f9;padding:24px">
                  <div style="max-width:520px;margin:0 auto;background:#ffffff;border-radius:12px;padding:28px">
                    <h1 style="margin:0 0 4px;font-size:19px;color:#0f172a">%s,</h1>
                    <p style="margin:0 0 20px;font-size:14px;color:#475569">%s</p>
                    <table style="width:100%%;border-collapse:collapse;background:#f8fafc;border-radius:8px">
                      <tr>
                        <td style="padding:12px 16px;font-size:13px;color:#64748b">Usuario</td>
                        <td style="padding:12px 16px;font-size:14px;color:#0f172a;font-weight:bold">%s</td>
                      </tr>
                    </table>
                    <p style="margin:24px 0">
                      <a href="%s" style="background:#0d9488;color:#ffffff;text-decoration:none;
                         padding:11px 22px;border-radius:8px;font-size:14px;display:inline-block">
                        Entrar a SisCáritas
                      </a>
                    </p>
                    <p style="margin:0 0 18px;font-size:13px;color:#475569">
                      %s
                    </p>
                    <p style="margin:0;font-size:12px;color:#94a3b8">
                      Este mensaje es automático, no hace falta responderlo.
                    </p>
                  </div>
                </div>
                """.formatted(
                escape(greeting(invitation)), escape(introduction(organizationName)),
                escape(invitation.username()), escape(loginLink()), escape(FIRST_LOGIN_NOTE));
    }

    /** Un nombre o un usuario con {@code &} o {@code <} romperían el HTML. */
    private String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }
}

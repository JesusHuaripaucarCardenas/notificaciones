package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;
import reactor.core.publisher.Mono;

/** Le escribe a quien acaba de ser dado de alta para que pueda entrar. */
public interface SendWelcomeEmailUseCase {

    /**
     * @param invitation     a quién se le escribe y con qué entra
     * @param actor      quien da el alta: su organización nombra el saludo y su
     *                   identidad queda en la auditoría del envío
     * @return {@code true} si el correo salió; {@code false} si no hay SMTP configurado
     */
    Mono<Boolean> send(UserInvitation invitation, RequestIdentity actor);
}

package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailMessage;
import reactor.core.publisher.Mono;

/**
 * Salida hacia el servidor de correo.
 *
 * <p>El núcleo no sabe si detrás hay Gmail, un relay institucional o nada:
 * solo pide que se entregue un mensaje. {@link #isConfigured()} existe porque
 * "no hay servidor de correo configurado" es un estado normal —el servicio
 * arranca igual y el resto de las notificaciones siguen funcionando— y quien
 * llama necesita poder decirlo sin tratarlo como un error.</p>
 */
public interface MailClientPort {

    /** Entrega el mensaje. */
    Mono<Void> send(EmailMessage message);

    /** {@code false} cuando el servicio corre sin credenciales SMTP. */
    boolean isConfigured();
}

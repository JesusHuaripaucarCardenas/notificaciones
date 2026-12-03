package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import reactor.core.publisher.Mono;

/**
 * Registra una notificación nacida del barrido, solo si no existe ya una activa
 * del mismo tipo para la misma referencia. Evita repetir, por ejemplo, el
 * "stock bajo" del mismo medicamento en cada corrida.
 */
public interface RegisterSourceNotificationUseCase {

    Mono<Void> createIfNotDuplicate(Notification notification);
}

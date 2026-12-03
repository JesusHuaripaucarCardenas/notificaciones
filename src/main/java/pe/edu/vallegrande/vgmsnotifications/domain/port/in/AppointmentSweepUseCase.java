package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import reactor.core.publisher.Flux;

/**
 * Revisión de las citas nuevas, que se consultan con la cuenta de servicio y
 * no con la identidad de un lector. Devuelve los avisos; no los guarda.
 */
public interface AppointmentSweepUseCase {

    Flux<Notification> detect();
}

package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.model.AppointmentSnapshot;
import reactor.core.publisher.Flux;

/** Puerto de salida hacia ms-appointments. */
public interface AppointmentsClientPort {

    Flux<AppointmentSnapshot> fetchAll();
}

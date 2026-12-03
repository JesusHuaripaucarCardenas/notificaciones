package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/**
 * Revisa el estado de los microservicios de origen y registra lo que haya que
 * avisar: stock bajo, lotes por vencer, terapias, consultas y citas nuevas.
 */
public interface SweepSourcesUseCase {

    /** Citas nuevas. Las dispara el reloj, con la cuenta de servicio del microservicio. */
    Mono<Void> sweepAppointments();

    /**
     * Fuentes con tenant de la organización de quien lee su bandeja (medicamentos,
     * terapias y consultas), como mucho una vez cada intervalo mínimo por
     * organización. Se consultan con la identidad de esa persona, que el adaptador
     * de entrada pone en el contexto reactivo. No hace nada para quien no recibe
     * notificaciones (SUPER_ADMIN) ni sin una organización a la que acotar.
     */
    Mono<Void> sweepForReaderIfDue(RequestIdentity reader);
}

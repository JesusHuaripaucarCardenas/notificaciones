package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

import java.util.function.Function;

/** Almacén de los registros de auditoría de las operaciones sensibles (SEC-019). */
public interface AuditStoragePort {

    /** Guarda el evento. Nunca falla: la auditoría no debe tumbar la operación. */
    Mono<Void> record(AuditEvent event);

    /**
     * Envuelve una operación sensible para que deje auditoría tanto si sale bien
     * como si falla, sin cambiar su resultado ni su error.
     *
     * @param requestedId   id pedido, para auditar el fallo cuando el recurso no llegó a existir
     * @param resourceIdOf  id del recurso resultante, para auditar el éxito
     */
    default <T> Mono<T> audit(Mono<T> operation, AuditEvent.Action action, RequestIdentity actor,
                              String requestedId, Function<T, String> resourceIdOf) {
        return operation
                .flatMap(result -> record(AuditEvent.of(action, actor, resourceIdOf.apply(result),
                        AuditEvent.Result.SUCCESS))
                        .thenReturn(result))
                .onErrorResume(error -> record(AuditEvent.of(action, actor, requestedId,
                        AuditEvent.Result.of(error)))
                        .then(Mono.error(error)));
    }
}

package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.storage.log;

import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import reactor.core.publisher.Mono;

import java.time.Instant;

/**
 * Almacena la auditoría en el log: escribe como una línea estructurada (clave=valor) en el logger
 * {@code AUDIT}, que el despliegue puede enviar a su propio destino. Incluye el
 * id de correlación de la petición (ver {@code CorrelationIdFilter}) para
 * cruzarla con el resto de logs del gateway y los servicios.
 */
@Slf4j(topic = "AUDIT")
@Component
public class AuditStorageAdapter implements AuditStoragePort {

    private static final String NONE = "-";

    /**
     * Logger de la aplicación (no el de auditoría) para dejar visible cuando un
     * evento no se pudo escribir. El error además se propaga: una operación
     * sensible no se da por buena si su auditoría no quedó escrita (SEC-019).
     */
    private static final Logger FAILURES = LoggerFactory.getLogger(AuditStorageAdapter.class);

    @Override
    public Mono<Void> record(AuditEvent event) {
        return Mono.deferContextual(context -> Mono.<Void>fromRunnable(() ->
                        write(event, context.getOrDefault(Constants.CORRELATION_ID_CONTEXT_KEY, NONE))))
                .doOnError(error -> reportFailure(event, error));
    }

    /** Escribe la línea de auditoría. Protegido para poder simular su falla en las pruebas. */
    protected void write(AuditEvent event, String correlationId) {
        log.info("action={} result={} actor={} organization={} resource={} correlationId={} at={}",
                event.action(), event.result(), valueOrNone(event.actorUserId()),
                valueOrNone(event.organizationId()), valueOrNone(event.resourceId()),
                correlationId, Instant.now());
    }

    /**
     * Falla segura: identifica qué evento se perdió (acción, resultado, recurso) y
     * el tipo de error, sin su mensaje ni su stack trace.
     */
    private static void reportFailure(AuditEvent event, Throwable error) {
        FAILURES.error("AUDIT_WRITE_FAILED action={} result={} resource={} tipo={}",
                event.action(), event.result(), valueOrNone(event.resourceId()), error.getClass().getName());
    }

    private static String valueOrNone(String value) {
        return value == null || value.isBlank() ? NONE : value;
    }
}

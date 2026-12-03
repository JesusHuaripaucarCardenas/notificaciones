package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.SourceSweepException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.AppointmentSweepUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.RegisterSourceNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SourceSweepUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Decide cuándo se revisan las fuentes y guarda lo que cada una detecta. Qué
 * avisa cada fuente lo decide su propio servicio ({@link SourceSweepUseCase}
 * para medicamentos, terapias y consultas; {@link AppointmentSweepUseCase}
 * para citas); aquí solo se coordinan.
 *
 * <p><b>Quién dispara cada revisión.</b> Medicamentos, terapias y consultas
 * acotan lo que devuelven al {@code organizationId} del token de quien
 * consulta, así que se revisan con la identidad de alguien de esa
 * organización: las dispara la lectura de la bandeja, como mucho una vez cada
 * {@code notifications.on-demand-min-interval-ms} por organización. El reloj
 * se queda con las citas, que se consultan con la cuenta de servicio.</p>
 *
 * <p><b>Tenant.</b> Lo que no se puede atribuir a ninguna organización no se
 * guarda: guardarlo sin organización lo volvería visible desde todas.</p>
 *
 * <p>Una fuente caída no detiene a las demás: la revisión sigue con la
 * siguiente y, al terminar, devuelve el error de la que falló como
 * {@link SourceSweepException}, que también queda en el log con su contexto.</p>
 */
@Slf4j
@Service
public class SweepSourcesService implements SweepSourcesUseCase {

    private static final String APPOINTMENTS = "citas";

    private final List<SourceSweepUseCase> organizationSources;
    private final AppointmentSweepUseCase appointmentSweep;
    private final RegisterSourceNotificationUseCase registerSourceNotification;
    private final SweepSettings settings;

    /** Última revisión lanzada por organización, para no repetirla en cada lectura de la bandeja. */
    private final Map<String, Instant> lastSweepByOrganization = new ConcurrentHashMap<>();

    public SweepSourcesService(List<SourceSweepUseCase> organizationSources,
                               AppointmentSweepUseCase appointmentSweep,
                               RegisterSourceNotificationUseCase registerSourceNotification,
                               SweepSettings settings) {
        this.organizationSources = List.copyOf(organizationSources);
        this.appointmentSweep = appointmentSweep;
        this.registerSourceNotification = registerSourceNotification;
        this.settings = settings;
    }

    @Override
    public Mono<Void> sweepAppointments() {
        return guarded(APPOINTMENTS, appointmentSweep.detect().flatMap(this::register));
    }

    /**
     * Las fuentes van en secuencia y no en paralelo, para no disparar varias
     * llamadas salientes a la vez sobre un contenedor con poca memoria.
     */
    @Override
    public Mono<Void> sweepForReaderIfDue(RequestIdentity reader) {
        String organizationId = reader.organizationId();
        if (!reader.receivesNotifications() || organizationId == null || organizationId.isBlank()
                || !claimTurn(organizationId)) {
            return Mono.empty();
        }
        log.debug("Revisando las fuentes de una organización");
        return Flux.fromIterable(organizationSources)
                .concatMapDelayError(source -> guarded(source.sourceName(),
                        source.detect(organizationId).flatMap(this::register)))
                .then();
    }

    /**
     * Revisa una fuente y, si falla, deja en el log qué fuente fue, el tipo de
     * error y de su causa y el id de correlación (sin datos de la fuente ni de
     * la organización, SEC-018). Después traduce el error a
     * {@link SourceSweepException}, que sigue su curso hasta quien lanzó la
     * revisión.
     */
    private Mono<Void> guarded(String source, Flux<Void> work) {
        return work.then()
                .transformDeferredContextual((sweep, context) -> sweep.doOnError(error -> log.warn(
                        "Falló la revisión de {} (tipo={}, causa={}, correlationId={})",
                        source, error.getClass().getSimpleName(), causeType(error),
                        context.getOrDefault(Constants.CORRELATION_ID_CONTEXT_KEY, "-"))))
                .onErrorMap(error -> !(error instanceof SourceSweepException),
                        error -> new SourceSweepException(source, error));
    }

    private static String causeType(Throwable error) {
        return error.getCause() == null ? "-" : error.getCause().getClass().getSimpleName();
    }

    /**
     * Punto único de alta del barrido: descarta lo que no se puede atribuir a
     * una organización y delega el resto en el caso de uso idempotente.
     */
    private Mono<Void> register(Notification notification) {
        if (notification.getOrganizationId() == null) {
            log.warn("{} no informa organizationId: la notificación se omite para no cruzar organizaciones",
                    notification.getSourceService());
            return Mono.empty();
        }
        return registerSourceNotification.createIfNotDuplicate(notification);
    }

    /**
     * true si a esta organización le toca revisión ahora. Atómico a propósito:
     * varios usuarios de la misma organización preguntan a la vez y solo uno
     * debe disparar el trabajo.
     */
    private boolean claimTurn(String organizationId) {
        Instant now = Instant.now();
        AtomicBoolean claimed = new AtomicBoolean(false);
        lastSweepByOrganization.compute(organizationId, (id, previous) -> {
            if (previous != null && previous.plus(settings.onDemandMinInterval()).isAfter(now)) {
                return previous;
            }
            claimed.set(true);
            return now;
        });
        return claimed.get();
    }
}

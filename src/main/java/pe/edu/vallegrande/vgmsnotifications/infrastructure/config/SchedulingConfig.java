package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.CallerToken;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;

/**
 * Reloj de las revisiones de fuentes. Solo dispara el caso de uso: qué se
 * revisa y qué se notifica lo decide {@code SweepSourcesService}.
 *
 * <p>Los métodos devuelven {@link Mono} y Spring (6.1+) se suscribe en cada
 * ejecución: el flujo no se suscribe a mano y la siguiente vuelta espera a que
 * termine la anterior. Spring pide el {@code Mono} una sola vez y se vuelve a
 * suscribir a él, por eso todo lo que cambia entre vueltas va dentro de
 * {@code defer}. Si una vuelta falla, el error no se oculta: llega a Spring,
 * que lo deja en el log, y el reloj sigue con la vuelta siguiente.</p>
 *
 * <p>Los tiempos salen de {@code notifications.*} en application.yml, el único
 * lugar donde tienen valor. El primer barrido de citas espera para no sumar
 * llamadas salientes al pico de memoria del arranque; con poca memoria el
 * contenedor se reiniciaba en bucle.</p>
 */
@Slf4j
@Configuration
@EnableScheduling
@RequiredArgsConstructor
public class SchedulingConfig {

    private final SweepSourcesUseCase sweepSources;
    private final PendingReaderSweeps pendingReaderSweeps;

    @Bean
    public static SweepSettings sweepSettings(
            @Value("${notifications.poll-interval-ms}") long pollIntervalMs,
            @Value("${notifications.on-demand-min-interval-ms}") long onDemandMinIntervalMs,
            @Value("${notifications.expiration-warning-days}") int expirationWarningDays) {
        return new SweepSettings(Duration.ofMillis(pollIntervalMs), Duration.ofMillis(onDemandMinIntervalMs),
                expirationWarningDays);
    }

    @Scheduled(fixedDelayString = "${notifications.poll-interval-ms}",
               initialDelayString = "${notifications.poll-initial-delay-ms}")
    public Mono<Void> sweepAppointments() {
        return Mono.defer(() -> {
            log.info("Revisando las citas médicas...");
            return sweepSources.sweepAppointments();
        }).doOnError(error -> log.warn("No se pudo revisar las citas en esta vuelta (tipo={}, causa={})",
                error.getClass().getSimpleName(), causeType(error)));
    }

    /**
     * Revisa las fuentes de las organizaciones cuyos lectores abrieron la
     * bandeja, con el token de quien leyó. Lo que encuentre aparece en el
     * siguiente sondeo del front.
     *
     * <p>Si falla, el log lleva solo el id de correlación de la petición que lo
     * pidió y el tipo de error (SEC-018): ni la organización ni el usuario.</p>
     */
    @Scheduled(fixedDelayString = "${notifications.reader-sweep-delay-ms}")
    public Mono<Void> sweepPendingReaders() {
        return Flux.defer(() -> Flux.fromIterable(pendingReaderSweeps.takeAll()))
                .concatMapDelayError(pending -> sweepSources.sweepForReaderIfDue(pending.reader())
                        .contextWrite(CallerToken.of(pending.token()))
                        .contextWrite(context -> context.put(Constants.CORRELATION_ID_CONTEXT_KEY,
                                pending.correlationId()))
                        .doOnError(error -> log.warn(
                                "No se pudo revisar las fuentes en segundo plano (correlationId={}, tipo={})",
                                pending.correlationId(), error.getClass().getSimpleName())))
                .then();
    }

    /** Tipo de la causa original, sin su mensaje: puede traer datos de la fuente. */
    private static String causeType(Throwable error) {
        return error.getCause() == null ? "-" : error.getCause().getClass().getSimpleName();
    }
}

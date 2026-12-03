package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Revisiones de fuentes pedidas por la bandeja")
class PendingReaderSweepsTest {

    private PendingReaderSweeps pending;
    private SweepSourcesUseCase sweepSources;
    private SchedulingConfig scheduling;

    @BeforeEach
    void setUp() {
        pending = new PendingReaderSweeps();
        sweepSources = mock(SweepSourcesUseCase.class);
        scheduling = new SchedulingConfig(sweepSources, pending);
    }

    private static RequestIdentity reader(String organizationId) {
        return new RequestIdentity("u-1", List.of("u-1"), List.of("ADMIN"), organizationId, "Lucía", "ADMIN");
    }

    @Test
    @DisplayName("guarda una sola revisión por organización y sin organización no guarda nada")
    void onePerOrganization() {
        pending.request(reader("org-1"), "token-1", "corr-1");
        pending.request(reader("org-1"), "token-2", "corr-2");
        pending.request(reader("org-2"), "token-3", "corr-3");
        pending.request(reader(" "), "token-4", "corr-4");

        List<PendingSweep> taken = pending.takeAll();

        assertThat(taken).hasSize(2);
        assertThat(taken).extracting(PendingSweep::token).contains("token-2", "token-3");
        assertThat(pending.takeAll()).isEmpty();
    }

    @Test
    @DisplayName("cada vuelta del reloj ejecuta todo lo pendiente y, si una revisión falla, lo informa al final")
    void eachTickRunsWhatIsPending() {
        when(sweepSources.sweepForReaderIfDue(any()))
                .thenReturn(Mono.error(new IllegalStateException("caída")), Mono.empty());
        Mono<Void> tick = scheduling.sweepPendingReaders();

        StepVerifier.create(tick).verifyComplete();
        verify(sweepSources, never()).sweepForReaderIfDue(any());

        pending.request(reader("org-1"), "token-1", "corr-1");
        pending.request(reader("org-2"), "token-2", "corr-2");
        StepVerifier.create(tick).expectError(IllegalStateException.class).verify();
        verify(sweepSources, times(2)).sweepForReaderIfDue(any());

        StepVerifier.create(tick).verifyComplete();
    }

    @Test
    @DisplayName("si el barrido de citas falla, el error llega al planificador en vez de ocultarse")
    void appointmentSweepFailureReachesTheScheduler() {
        when(sweepSources.sweepAppointments()).thenReturn(Mono.error(new IllegalStateException("caída")));

        StepVerifier.create(scheduling.sweepAppointments()).expectError(IllegalStateException.class).verify();
    }
}

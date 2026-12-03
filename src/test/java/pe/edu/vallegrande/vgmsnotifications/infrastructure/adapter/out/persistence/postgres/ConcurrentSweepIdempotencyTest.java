package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.application.usecase.CreateNotificationService;
import pe.edu.vallegrande.vgmsnotifications.application.usecase.RegisterSourceNotificationService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reintentos y barridos concurrentes del alta de origen (SEC-022, SEC-024-D):
 * varias revisiones a la vez sobre el mismo stock bajo dejan una sola
 * notificación activa por organización.
 */
class ConcurrentSweepIdempotencyTest {

    private final InMemoryNotificationRepository store = new InMemoryNotificationRepository();
    private final CreateNotificationService create = new CreateNotificationService(store, event -> Mono.empty());
    private final RegisterSourceNotificationService register = new RegisterSourceNotificationService(store, create);

    @Test
    @DisplayName("veinte barridos simultáneos de la misma alerta crean una sola notificación")
    void concurrentSweepsCreateOnce() {
        Flux.range(0, 20)
                .parallel(8)
                .runOn(Schedulers.parallel())
                .flatMap(attempt -> register.createIfNotDuplicate(lowStock("org-a")))
                .sequential()
                .blockLast();

        assertThat(store.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("reintentar el alta devuelve la notificación ya creada, no una nueva")
    void retryReturnsTheSameNotification() {
        Notification first = create.create(lowStock("org-a")).block();
        Notification retry = create.create(lowStock("org-a")).block();

        assertThat(retry).isNotNull();
        assertThat(retry.getId()).isEqualTo(first.getId());
        assertThat(store.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("la misma alerta en dos organizaciones queda una en cada una")
    void eachTenantKeepsItsOwnAlert() {
        register.createIfNotDuplicate(lowStock("org-a")).block();
        register.createIfNotDuplicate(lowStock("org-b")).block();
        register.createIfNotDuplicate(lowStock("org-b")).block();

        assertThat(store.size()).isEqualTo(2);
    }

    private static Notification lowStock(String organizationId) {
        return Notification.create()
                .organizationId(organizationId)
                .type("LOW_STOCK")
                .title("Stock bajo de medicamento")
                .message("\"Paracetamol\" tiene 2 unidades (mínimo 10).")
                .severity(Severity.WARNING)
                .sourceService("ms-medications")
                .referenceId("med-1")
                .targetRoles(List.of("ADMIN", "BUYER"))
                .build();
    }
}

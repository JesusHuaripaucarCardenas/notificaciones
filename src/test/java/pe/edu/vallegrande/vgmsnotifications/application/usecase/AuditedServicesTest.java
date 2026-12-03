package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Las operaciones sensibles dejan auditoría con su resultado, también cuando fallan (SEC-019). */
class AuditedServicesTest {

    private final List<AuditEvent> recorded = new ArrayList<>();
    private final AuditStoragePort audit = event -> {
        recorded.add(event);
        return Mono.empty();
    };
    private final RequestIdentity admin = new RequestIdentity("sub-1", List.of("sub-1"), List.of("ADMIN"),
            "org-1", "Ana", "ADMIN");

    @Test
    @DisplayName("éxito: audita el id del recurso resultante")
    void success() {
        StepVerifier.create(audit.audit(Mono.just("n-1"), AuditEvent.Action.NOTIFICATION_CREATE,
                admin, null, value -> value)).expectNext("n-1").verifyComplete();

        assertThat(recorded).containsExactly(new AuditEvent(AuditEvent.Action.NOTIFICATION_CREATE,
                "sub-1", "org-1", "n-1", AuditEvent.Result.SUCCESS));
    }

    @Test
    @DisplayName("un 404 queda auditado como NOT_FOUND y el error se propaga intacto")
    void notFound() {
        StepVerifier.create(audit.audit(Mono.<String>error(ResourceNotFoundException.notification("x")),
                        AuditEvent.Action.NOTIFICATION_DEACTIVATE, admin, "x", value -> value))
                .expectError(ResourceNotFoundException.class).verify();

        assertThat(recorded.get(0).result()).isEqualTo(AuditEvent.Result.NOT_FOUND);
        assertThat(recorded.get(0).resourceId()).isEqualTo("x");
    }

    @Test
    @DisplayName("una negativa queda como DENIED y cualquier otro error como FAILURE")
    void deniedAndFailure() {
        assertThat(AuditEvent.Result.of(ForbiddenOperationException.withoutOrganization()))
                .isEqualTo(AuditEvent.Result.DENIED);
        assertThat(AuditEvent.Result.of(new IllegalStateException())).isEqualTo(AuditEvent.Result.FAILURE);
    }

    @Test
    @DisplayName("desactivar sin organización se rechaza y queda auditado como DENIED")
    void deactivateWithoutOrganizationIsDenied() {
        NotificationRepositoryPort repository = mock(NotificationRepositoryPort.class);
        DeactivateNotificationService service = new DeactivateNotificationService(repository,
                new FindNotificationByIdService(repository), audit);
        RequestIdentity withoutOrganization = new RequestIdentity("sub-9", List.of("sub-9"), List.of("ADMIN"),
                null, "X", "ADMIN");

        StepVerifier.create(service.deactivate("n-1", withoutOrganization))
                .expectError(ForbiddenOperationException.class).verify();

        assertThat(recorded.get(0).result()).isEqualTo(AuditEvent.Result.DENIED);
    }

    @Test
    @DisplayName("createOnBehalfOf audita el alta con la identidad de quien la pidió")
    void createOnBehalfOfAudits() {
        NotificationRepositoryPort repository = mock(NotificationRepositoryPort.class);
        Notification saved = Notification.rehydrate().id("n-7").type("MANUAL").targetRoles(List.of("ADMIN")).build();
        when(repository.persist(org.mockito.ArgumentMatchers.any())).thenReturn(Mono.just(saved));
        CreateNotificationService service = new CreateNotificationService(repository, audit);

        StepVerifier.create(service.createOnBehalfOf(Notification.rehydrate().type("MANUAL")
                        .targetRoles(List.of("ADMIN")).build(), admin, AuditEvent.Action.NOTIFICATION_CREATE))
                .expectNext(saved).verifyComplete();

        assertThat(recorded.get(0)).isEqualTo(new AuditEvent(AuditEvent.Action.NOTIFICATION_CREATE,
                "sub-1", "org-1", "n-7", AuditEvent.Result.SUCCESS));
    }
}

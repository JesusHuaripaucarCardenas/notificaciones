package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServicesTest {

    @Mock
    private NotificationRepositoryPort notificationRepository;

    @Mock
    private AuditStoragePort auditPort;

    private CreateNotificationService createNotification;
    private FindNotificationByIdService findNotificationById;
    private FindNotificationsForRolesService findNotificationsForRoles;
    private MarkNotificationReadService markNotificationRead;
    private DeactivateNotificationService deactivateNotification;
    private RegisterSourceNotificationService registerSourceNotification;

    @BeforeEach
    void setUp() {
        lenient().when(auditPort.record(any())).thenReturn(Mono.empty());
        lenient().when(auditPort.audit(any(), any(), any(), any(), any())).thenCallRealMethod();
        createNotification = new CreateNotificationService(notificationRepository, auditPort);
        findNotificationById = new FindNotificationByIdService(notificationRepository);
        findNotificationsForRoles = new FindNotificationsForRolesService(notificationRepository);
        markNotificationRead = new MarkNotificationReadService(notificationRepository, findNotificationById,
                findNotificationsForRoles, auditPort);
        deactivateNotification = new DeactivateNotificationService(notificationRepository, findNotificationById, auditPort);
        registerSourceNotification = new RegisterSourceNotificationService(notificationRepository, createNotification);
    }

    private static RequestIdentity reader(List<String> roles) {
        return new RequestIdentity("user-nuevo", List.of("user-nuevo", "u-1"), roles, "org-1", "Lucía Torres", "ADMIN");
    }

    private Notification minimalNotification() {
        return Notification.create()
                .type("LOW_STOCK")
                .title("Stock bajo")
                .message("Quedan 2 unidades")
                .sourceService("ms-medications")
                .targetRoles(List.of("ADMIN"))
                .build();
    }

    @Test
    @DisplayName("create aplica severity INFO, estado ACTIVE y readBy vacío por defecto")
    void createAppliesDefaults() {
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        StepVerifier.create(createNotification.create(minimalNotification()))
                .assertNext(saved -> {
                    assertThat(saved.getSeverity()).isEqualTo(Severity.INFO);
                    assertThat(saved.getStatus()).isEqualTo(Status.ACTIVE);
                    assertThat(saved.getReadBy()).isEmpty();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("create respeta la severity que ya traía la notificación")
    void createKeepsProvidedSeverity() {
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));
        Notification notification = Notification.create().type("LOW_STOCK").targetRoles(List.of("ADMIN"))
                .severity(Severity.CRITICAL).build();

        StepVerifier.create(createNotification.create(notification))
                .assertNext(saved -> assertThat(saved.getSeverity()).isEqualTo(Severity.CRITICAL))
                .verifyComplete();
    }

    @Test
    @DisplayName("createIfNotDuplicate no vuelve a crear si ya hay una activa para la misma referencia")
    void createIfNotDuplicateSkipsExisting() {
        Notification notification = minimalNotification().toBuilder().referenceId("med-1").build();
        when(notificationRepository.existsActiveByTypeAndReference("LOW_STOCK", "med-1", null))
                .thenReturn(Mono.just(true));

        StepVerifier.create(registerSourceNotification.createIfNotDuplicate(notification)).verifyComplete();

        verify(notificationRepository, never()).persist(any());
    }

    @Test
    @DisplayName("createIfNotDuplicate crea cuando no existe una activa para la referencia")
    void createIfNotDuplicateCreatesWhenAbsent() {
        Notification notification = minimalNotification().toBuilder().referenceId("med-1").build();
        when(notificationRepository.existsActiveByTypeAndReference("LOW_STOCK", "med-1", null))
                .thenReturn(Mono.just(false));
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        StepVerifier.create(registerSourceNotification.createIfNotDuplicate(notification)).verifyComplete();

        verify(notificationRepository).persist(any());
    }

    @Test
    @DisplayName("createIfNotDuplicate sin referencia crea directamente, sin consultar duplicados")
    void createIfNotDuplicateWithoutReferenceCreatesDirectly() {
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        StepVerifier.create(registerSourceNotification.createIfNotDuplicate(minimalNotification())).verifyComplete();

        verify(notificationRepository, never()).existsActiveByTypeAndReference(anyString(), anyString(), any());
        verify(notificationRepository).persist(any());
    }

    @Test
    @DisplayName("findById propaga 404 cuando la notificación no existe en la organización")
    void findByIdFailsWhenMissing() {
        when(notificationRepository.findByIdScoped("abc", "org-1")).thenReturn(Mono.empty());

        StepVerifier.create(findNotificationById.findById("abc", "org-1"))
                .expectError(ResourceNotFoundException.class)
                .verify();
    }

    @Test
    @DisplayName("markRead agrega el usuario a readBy sin borrar las lecturas previas")
    void markReadKeepsPreviousReaders() {
        Notification stored = minimalNotification().toBuilder().id("id-1").readBy(Map.of("user-previo", "2026-01-01T10:00:00")).build();
        when(notificationRepository.findByIdScoped("id-1", "org-1")).thenReturn(Mono.just(stored));
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        StepVerifier.create(markNotificationRead.markRead("id-1", reader(List.of("ADMIN"))))
                .assertNext(updated -> assertThat(updated.getReadBy())
                        .containsKeys("user-previo", "user-nuevo"))
                .verifyComplete();
    }

    @Test
    @DisplayName("deactivate deja la notificación en INACTIVE")
    void deactivateSetsInactive() {
        Notification stored = minimalNotification().toBuilder().id("id-1").status(Status.ACTIVE).build();
        when(notificationRepository.findByIdScoped("id-1", "org-1")).thenReturn(Mono.just(stored));
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        StepVerifier.create(deactivateNotification.deactivate("id-1", reader(List.of("ADMIN"))))
                .assertNext(updated -> assertThat(updated.getStatus()).isEqualTo(Status.INACTIVE))
                .verifyComplete();

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).persist(captor.capture());
        assertThat(captor.getValue().getStatus()).isEqualTo(Status.INACTIVE);
    }

    @Test
    @DisplayName("la bandeja une los roles sin repetir y ordena por fecha descendente")
    void inboxDeduplicatesAndSorts() {
        Notification old = Notification.rehydrate().id("1").createdAt(LocalDateTime.of(2026, 1, 1, 8, 0)).build();
        Notification recent = Notification.rehydrate().id("2").createdAt(LocalDateTime.of(2026, 3, 1, 8, 0)).build();
        List<String> targetUserIds = List.of("user-nuevo", "u-1");
        when(notificationRepository.findActiveForRole("ADMIN", targetUserIds, "org-1", 10))
                .thenReturn(Flux.just(old, recent));
        when(notificationRepository.findActiveForRole("DOCTOR", targetUserIds, "org-1", 10))
                .thenReturn(Flux.just(recent));

        StepVerifier.create(findNotificationsForRoles.findActiveForReader(reader(List.of("ADMIN", "DOCTOR")), 10))
                .expectNext(recent, old)
                .verifyComplete();
    }

    @Test
    @DisplayName("SUPER_ADMIN (sin roles de notificación) recibe la bandeja vacía sin consultar nada")
    void inboxWithoutRolesIsEmpty() {
        StepVerifier.create(findNotificationsForRoles.findActiveForReader(reader(List.of()), 10))
                .verifyComplete();

        verify(notificationRepository, never()).findActiveForRole(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    @DisplayName("quien no recibe notificaciones no puede leer una suelta conociendo su id")
    void findForReaderRejectsSuperAdmin() {
        StepVerifier.create(findNotificationById.findForReader("id-1", reader(List.of())))
                .expectError(ForbiddenOperationException.class)
                .verify();

        verify(notificationRepository, never()).findByIdScoped(anyString(), anyString());
    }

    @Test
    @DisplayName("quien no recibe notificaciones tampoco puede marcarlas como leídas")
    void markReadRejectsSuperAdmin() {
        StepVerifier.create(markNotificationRead.markRead("id-1", reader(List.of())))
                .expectError(ForbiddenOperationException.class)
                .verify();

        verify(notificationRepository, never()).persist(any());
    }

    @Test
    @DisplayName("el contador de la campana cuenta solo lo que este usuario no leyó de su bandeja")
    void unreadCountIgnoresWhatTheReaderAlreadyRead() {
        Notification read = Notification.rehydrate().id("1").createdAt(LocalDateTime.of(2026, 1, 1, 8, 0))
                .readBy(Map.of("user-nuevo", "2026-01-02T08:00:00")).build();
        Notification readByOther = Notification.rehydrate().id("2").createdAt(LocalDateTime.of(2026, 2, 1, 8, 0))
                .readBy(Map.of("otro", "2026-02-02T08:00:00")).build();
        Notification unread = Notification.rehydrate().id("3").createdAt(LocalDateTime.of(2026, 3, 1, 8, 0)).build();
        when(notificationRepository.findActiveForRole(eq("ADMIN"), any(), eq("org-1"), anyInt()))
                .thenReturn(Flux.just(read, readByOther, unread));

        StepVerifier.create(findNotificationsForRoles.countUnreadForReader(reader(List.of("ADMIN"))))
                .expectNext(2L)
                .verifyComplete();
    }

    @Test
    @DisplayName("marcar todas deja leídas por este usuario solo las que no había leído, en una sola operación")
    void markAllReadMarksOnlyUnread() {
        Notification read = Notification.rehydrate().id("1").createdAt(LocalDateTime.of(2026, 1, 1, 8, 0))
                .readBy(Map.of("user-nuevo", "2026-01-02T08:00:00")).build();
        Notification unread = Notification.rehydrate().id("2").createdAt(LocalDateTime.of(2026, 3, 1, 8, 0))
                .readBy(Map.of("otro", "2026-02-02T08:00:00")).build();
        when(notificationRepository.findActiveForRole(eq("ADMIN"), any(), eq("org-1"), anyInt()))
                .thenReturn(Flux.just(read, unread));
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        StepVerifier.create(markNotificationRead.markAllRead(reader(List.of("ADMIN"))))
                .expectNext(1L)
                .verifyComplete();

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).persist(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo("2");
        assertThat(captor.getValue().getReadBy()).containsKeys("otro", "user-nuevo");
    }

    @Test
    @DisplayName("SUPER_ADMIN no tiene bandeja: marcar todas no toca nada")
    void markAllReadForSuperAdminTouchesNothing() {
        StepVerifier.create(markNotificationRead.markAllRead(reader(List.of())))
                .expectNext(0L)
                .verifyComplete();

        verify(notificationRepository, never()).persist(any());
    }
}

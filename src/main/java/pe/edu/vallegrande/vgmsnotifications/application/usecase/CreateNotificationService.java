package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.CreateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AuditStoragePort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import reactor.core.publisher.Mono;

/**
 * Alta de una notificación: defaults, invariantes y persistencia.
 *
 * <p>La persistencia es idempotente: si ya existe una notificación activa con
 * la misma organización, tipo y referencia, se devuelve esa en vez de crear
 * otra (ver {@code NotificationRepositoryPort#persist}).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreateNotificationService implements CreateNotificationUseCase {

    private final NotificationRepositoryPort notificationRepository;
    private final AuditStoragePort auditStorage;

    @Override
    public Mono<Notification> create(Notification notification) {
        // Llega ya validada: Notification.create() no deja construir una sin audiencia.
        return notificationRepository.persist(notification)
                .doOnSuccess(saved -> {
                    if (saved != null) {
                        log.info("Notificación creada: {} ({})", saved.getId(), saved.getType());
                    }
                });
    }

    @Override
    public Mono<Notification> createOnBehalfOf(Notification notification, RequestIdentity actor,
                                               AuditEvent.Action action) {
        return auditStorage.audit(create(notification), action, actor, null, Notification::getId);
    }
}

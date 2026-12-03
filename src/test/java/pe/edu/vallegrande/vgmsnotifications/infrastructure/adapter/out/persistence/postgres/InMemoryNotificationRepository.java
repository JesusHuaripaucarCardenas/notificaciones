package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Almacén en memoria con las mismas reglas que el SQL de
 * {@code NotificationPersistenceAdapter}: lecturas y escrituras acotadas a la
 * organización, y alta idempotente con la misma clave que el índice único de
 * activas ({@code organization_id, type, reference_id} sin actor). Permite
 * probar de punta a punta, por HTTP, el aislamiento entre tenants, la
 * pertenencia y los reintentos sin depender de la base real.
 */
public class InMemoryNotificationRepository implements NotificationRepositoryPort {

    private final Map<String, Notification> rows = new LinkedHashMap<>();

    public synchronized Notification save(Notification notification) {
        Notification stored = notification.getId() == null
                ? notification.toBuilder().id(UUID.randomUUID().toString()).build() : notification;
        rows.put(stored.getId(), copy(stored));
        return copy(stored);
    }

    public synchronized Optional<Notification> stored(String id) {
        return Optional.ofNullable(rows.get(id)).map(InMemoryNotificationRepository::copy);
    }

    public synchronized int size() {
        return rows.size();
    }

    public synchronized void clear() {
        rows.clear();
    }

    @Override
    public Mono<Notification> persist(Notification notification) {
        return Mono.fromCallable(() -> notification.getId() == null ? insert(notification) : update(notification))
                .flatMap(Mono::justOrEmpty);
    }

    private synchronized Optional<Notification> insert(Notification notification) {
        Optional<Notification> existing = activeEquivalent(notification);
        if (existing.isPresent()) {
            return existing.map(InMemoryNotificationRepository::copy);
        }
        LocalDateTime now = LocalDateTime.now();
        Notification created = copy(notification).toBuilder()
                .id(UUID.randomUUID().toString()).createdAt(now).updatedAt(now).build();
        rows.put(created.getId(), created);
        return Optional.of(copy(created));
    }

    private synchronized Optional<Notification> update(Notification notification) {
        Notification current = rows.get(notification.getId());
        // WHERE id = :id AND organization_id = :organizationId
        if (current == null || notification.getOrganizationId() == null
                || !notification.getOrganizationId().equals(current.getOrganizationId())) {
            return Optional.empty();
        }
        Notification updated = copy(notification).toBuilder().updatedAt(LocalDateTime.now()).build();
        rows.put(updated.getId(), updated);
        return Optional.of(copy(updated));
    }

    private Optional<Notification> activeEquivalent(Notification candidate) {
        if (candidate.getReferenceId() == null || candidate.getActorUserId() != null) {
            return Optional.empty();
        }
        return rows.values().stream()
                .filter(row -> row.getStatus() == Status.ACTIVE && row.getActorUserId() == null)
                .filter(row -> Objects.equals(row.getOrganizationId(), candidate.getOrganizationId()))
                .filter(row -> Objects.equals(row.getType(), candidate.getType()))
                .filter(row -> Objects.equals(row.getReferenceId(), candidate.getReferenceId()))
                .findFirst();
    }

    @Override
    public synchronized Mono<Notification> findByIdScoped(String id, String organizationId) {
        Notification row = rows.get(id);
        boolean visible = row != null && (organizationId == null || organizationId.isBlank()
                || organizationId.equals(row.getOrganizationId()));
        return visible ? Mono.just(copy(row)) : Mono.empty();
    }

    @Override
    public synchronized Flux<Notification> findActiveForRole(String role, List<String> targetUserIds,
                                                             String organizationId, int limit) {
        List<Notification> found = new ArrayList<>();
        for (Notification row : rows.values()) {
            boolean active = row.getStatus() == Status.ACTIVE;
            boolean sameOrganization = organizationId == null || organizationId.equals(row.getOrganizationId());
            boolean toRole = row.getTargetRoles() != null && row.getTargetRoles().contains(role);
            boolean toUser = row.getTargetUserId() != null && targetUserIds != null
                    && targetUserIds.contains(row.getTargetUserId());
            if (active && sameOrganization && (toRole || toUser)) {
                found.add(copy(row));
            }
        }
        found.sort(Comparator.comparing(Notification::getCreatedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return Flux.fromIterable(found).take(limit);
    }

    @Override
    public synchronized Mono<Boolean> existsActiveByTypeAndReference(String type, String referenceId,
                                                                     String organizationId) {
        Notification probe = Notification.rehydrate()
                .type(type).referenceId(referenceId).organizationId(organizationId).build();
        return Mono.just(activeEquivalent(probe).isPresent());
    }

    @Override
    public synchronized Mono<Void> deactivateByTypeAndReference(String type, String referenceId,
                                                               String organizationId) {
        rows.values().stream()
                .filter(row -> Objects.equals(row.getOrganizationId(), organizationId))
                .filter(row -> Objects.equals(row.getType(), type) && Objects.equals(row.getReferenceId(), referenceId))
                .forEach(Notification::deactivate);
        return Mono.empty();
    }

    private static Notification copy(Notification source) {
        return Notification.rehydrate()
                .id(source.getId())
                .organizationId(source.getOrganizationId())
                .type(source.getType())
                .title(source.getTitle())
                .message(source.getMessage())
                .severity(source.getSeverity())
                .sourceService(source.getSourceService())
                .referenceId(source.getReferenceId())
                .targetRoles(source.getTargetRoles() == null ? null : List.copyOf(source.getTargetRoles()))
                .targetUserId(source.getTargetUserId())
                .actorUserId(source.getActorUserId())
                .actorName(source.getActorName())
                .actorRole(source.getActorRole())
                .readBy(source.getReadBy() == null ? null : new HashMap<>(source.getReadBy()))
                .status(source.getStatus())
                .createdAt(source.getCreatedAt())
                .updatedAt(source.getUpdatedAt())
                .build();
    }
}

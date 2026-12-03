package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres;

import io.r2dbc.spi.Row;
import lombok.RequiredArgsConstructor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.entity.NotificationEntity;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.mapper.NotificationMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.repository.NotificationRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Adaptador de persistencia de notificaciones (PostgreSQL / R2DBC).
 *
 * <p>Todo el acceso es reactivo de punta a punta (R2DBC): ninguna llamada
 * bloquea el event loop. Las consultas simples van por el repositorio reactivo
 * {@link NotificationRepository}. El resto va por SQL explícito con el
 * {@link DatabaseClient} reactivo: el UUID se genera en el código
 * (un {@code save()} con id lo tomaría por un UPDATE), las lecturas por rol
 * necesitan {@code = ANY(target_roles)} y {@code read_by} es {@code jsonb}.</p>
 */
@Component
@RequiredArgsConstructor
public class NotificationPersistenceAdapter implements NotificationRepositoryPort {

    /**
     * Columnas de lectura. {@code read_by} ya no es una columna: las lecturas
     * viven normalizadas en {@code notification_reads} (una fila por usuario y
     * notificación, DB6-B017) y aquí se arman como el mismo objeto
     * {@code {userId: instante}} que espera el dominio, también en los
     * {@code RETURNING}.
     */
    private static final String COLUMNS = """
            id, type, title, message, severity, source_service, reference_id,
            target_roles, target_user_id, actor_user_id, actor_name, actor_role,
            COALESCE((SELECT jsonb_object_agg(r.user_id, r.read_at)
                      FROM notification_reads r
                      WHERE r.notification_id = notifications.id), '{}'::jsonb) AS read_by,
            organization_id, status, created_at, updated_at
            """;

    // Largos de las columnas varchar(n) de notifications (y de message, text con
    // límite de negocio): se exigen aquí en todos los caminos de alta y
    // actualización, no solo en el DTO del endpoint manual (DB6-B013).
    static final int ORGANIZATION_ID_MAX = 100;
    static final int TYPE_MAX = 50;
    static final int TITLE_MAX = 200;
    static final int MESSAGE_MAX = 1000;
    static final int SOURCE_SERVICE_MAX = 50;
    static final int REFERENCE_ID_MAX = 100;
    static final int USER_ID_MAX = 100;
    static final int ACTOR_NAME_MAX = 200;
    static final int ROLE_MAX = 50;

    /**
     * Acota la consulta a la organización del usuario, sin excepciones: cada
     * organización tiene su propio catálogo, sus doctores y sus lotes, así que
     * una notificación sin organización no se muestra a nadie.
     */
    private static final String ORGANIZATION_FILTER = "  AND organization_id = :organizationId ";

    /** Valor persistido del estado activo, para enlazarlo como parámetro en las consultas. */
    private static final String ACTIVE = Status.ACTIVE.getPersistedValue();

    /**
     * Predicado del índice único parcial de notificaciones activas. El
     * {@code ON CONFLICT} lo repite tal cual (PostgreSQL solo infiere el
     * índice si el predicado coincide) y {@code UniqueIndexGuard} lo cita al
     * avisar que falta. Va escrito en el SQL, no como parámetro, porque la
     * inferencia no admite parámetros.
     */
    public static final String ACTIVE_REFERENCE_PREDICATE = "status = '" + ACTIVE
            + "' AND reference_id IS NOT NULL AND actor_user_id IS NULL";

    private final DatabaseClient databaseClient;
    private final NotificationRepository notificationRepository;
    private final NotificationMapper notificationMapper;

    @Override
    public Mono<Notification> persist(Notification notification) {
        requireWritableColumns(notification);
        return notification.getId() == null ? insert(notification) : update(notification);
    }

    /**
     * Columnas que escriben el alta y la edición: las NOT NULL con valor y
     * todas dentro de su largo, antes de armar cualquier sentencia (DB6-B012,
     * DB6-B013). Cubre también lo que llega del barrido y del front, no solo
     * el endpoint manual.
     */
    private static void requireWritableColumns(Notification notification) {
        requireText("type", notification.getType(), TYPE_MAX);
        requireText("title", notification.getTitle(), TITLE_MAX);
        requireText("message", notification.getMessage(), MESSAGE_MAX);
        requireText("sourceService", notification.getSourceService(), SOURCE_SERVICE_MAX);
        requireMaxLength("referenceId", notification.getReferenceId(), REFERENCE_ID_MAX);
        requireMaxLength("targetUserId", notification.getTargetUserId(), USER_ID_MAX);
        if (notification.getTargetRoles() != null) {
            notification.getTargetRoles().forEach(role -> requireText("targetRoles", role, ROLE_MAX));
        }
    }

    @Override
    public Mono<Notification> findByIdScoped(String id, String organizationId) {
        UUID uuid = parseId(id);
        if (uuid == null) {
            return Mono.empty();
        }
        boolean scoped = !allOrganizations(organizationId);
        DatabaseClient.GenericExecuteSpec spec = databaseClient.sql("SELECT " + COLUMNS
                        + " FROM notifications WHERE id = :id " + (scoped ? ORGANIZATION_FILTER : ""))
                .bind("id", uuid);
        if (scoped) {
            spec = spec.bind("organizationId", organizationId);
        }
        return spec.map((row, metadata) -> toDomain(row)).one();
    }

    @Override
    public Flux<Notification> findActiveForRole(String role, List<String> targetUserIds,
                                                String organizationId, int limit) {
        boolean scoped = !allOrganizations(organizationId);
        DatabaseClient.GenericExecuteSpec spec = databaseClient.sql("SELECT " + COLUMNS + """
                        FROM notifications
                        WHERE status = :activeStatus
                          AND (target_roles @> ARRAY[CAST(:role AS text)] OR target_user_id = ANY(:targetUserIds))
                        """ + (scoped ? ORGANIZATION_FILTER : "") + """
                        ORDER BY created_at DESC
                        LIMIT :limit
                        """)
                .bind("role", role != null ? role : "")
                // Un arreglo vacío hace que ANY(...) sea siempre falso, que es justo
                // lo que se quiere cuando no hay identificadores de usuario.
                .bind("targetUserIds", targetUserIds == null ? new String[0] : targetUserIds.toArray(new String[0]))
                .bind("limit", limit)
                .bind("activeStatus", ACTIVE);
        if (scoped) {
            spec = spec.bind("organizationId", organizationId);
        }
        return spec.map((row, metadata) -> toDomain(row)).all();
    }

    @Override
    public Mono<Boolean> existsActiveByTypeAndReference(String type, String referenceId, String organizationId) {
        return notificationRepository.existsByOrganizationIdAndTypeAndReferenceIdAndStatus(
                organizationId, type, referenceId, Status.ACTIVE.getPersistedValue());
    }

    @Override
    public Mono<Void> deactivateByTypeAndReference(String type, String referenceId, String organizationId) {
        return notificationRepository.deactivateActiveByTypeAndReference(
                        organizationId, type, referenceId, LocalDateTime.now(Constants.SYSTEM_ZONE),
                        ACTIVE, Status.INACTIVE.getPersistedValue())
                .then();
    }

    /**
     * La notificación activa equivalente a la que se intentó insertar, para
     * responder lo mismo cuando un reintento choca con el índice único.
     */
    private Mono<Notification> findActiveEquivalent(Notification notification) {
        if (notification.getReferenceId() == null || notification.getOrganizationId() == null) {
            return Mono.empty();
        }
        return databaseClient.sql("SELECT " + COLUMNS + """
                        FROM notifications
                        WHERE organization_id = :organizationId
                          AND type = :type
                          AND reference_id = :referenceId
                          AND status = :activeStatus
                          AND actor_user_id IS NULL
                        LIMIT 1
                        """)
                .bind("activeStatus", ACTIVE)
                .bind("organizationId", notification.getOrganizationId())
                .bind("type", notification.getType())
                .bind("referenceId", notification.getReferenceId())
                .map((row, metadata) -> toDomain(row))
                .one();
    }

    /**
     * Alta. La organización es obligatoria (columna NOT NULL, DB6-B012): una
     * notificación sin tenant no se escribe. Una notificación nueva nace sin
     * lecturas.
     */
    private Mono<Notification> insert(Notification notification) {
        requireText("organizationId", notification.getOrganizationId(), ORGANIZATION_ID_MAX);
        requireMaxLength("actorUserId", notification.getActorUserId(), USER_ID_MAX);
        requireMaxLength("actorName", notification.getActorName(), ACTOR_NAME_MAX);
        requireMaxLength("actorRole", notification.getActorRole(), ROLE_MAX);
        LocalDateTime now = LocalDateTime.now(Constants.SYSTEM_ZONE);
        DatabaseClient.GenericExecuteSpec spec = databaseClient.sql("""
                        INSERT INTO notifications
                            (id, type, title, message, severity, source_service, reference_id,
                             target_roles, target_user_id, actor_user_id, actor_name, actor_role,
                             organization_id, status, created_at, updated_at)
                        VALUES
                            (:id, :type, :title, :message, :severity, :sourceService, :referenceId,
                             :targetRoles, :targetUserId, :actorUserId, :actorName, :actorRole,
                             :organizationId, :status, :createdAt, :updatedAt)
                        ON CONFLICT (organization_id, type, reference_id) WHERE
                        """ + ACTIVE_REFERENCE_PREDICATE + """
                         DO NOTHING
                        RETURNING
                        """ + COLUMNS)
                .bind("id", UUID.randomUUID())
                .bind("createdAt", now)
                .bind("updatedAt", now);
        spec = bindCommon(spec, notification);
        spec = spec.bind("organizationId", notification.getOrganizationId());
        spec = bindNullable(spec, "actorUserId", notification.getActorUserId());
        spec = bindNullable(spec, "actorName", notification.getActorName());
        spec = bindNullable(spec, "actorRole", notification.getActorRole());
        // Sin fila devuelta = chocó con el índice único de activas: un reintento
        // o un barrido concurrente ya la creó, así que se responde con esa.
        return spec.map((row, metadata) -> toDomain(row)).one()
                .switchIfEmpty(Mono.defer(() -> findActiveEquivalent(notification)));
    }

    /**
     * No toca {@code actor_*} ni la organización a propósito: quién hizo la
     * acción y dónde es un hecho del momento en que ocurrió, y lo que pasa por
     * aquí son lecturas y bajas. La escritura se acota a la organización de la
     * notificación (SEC-009): sin organización no se actualiza nada.
     */
    private Mono<Notification> update(Notification notification) {
        DatabaseClient.GenericExecuteSpec spec = databaseClient.sql("""
                        UPDATE notifications SET
                            type           = :type,
                            title          = :title,
                            message        = :message,
                            severity       = :severity,
                            source_service = :sourceService,
                            reference_id   = :referenceId,
                            target_roles   = :targetRoles,
                            target_user_id = :targetUserId,
                            status         = :status,
                            updated_at     = :updatedAt
                        WHERE id = :id
                          AND organization_id = :organizationId
                        RETURNING
                        """ + COLUMNS)
                .bind("id", UUID.fromString(notification.getId()))
                .bind("updatedAt", LocalDateTime.now(Constants.SYSTEM_ZONE));
        spec = bindCommon(spec, notification);
        spec = bindNullable(spec, "organizationId", notification.getOrganizationId());
        Mono<Notification> updated = spec.map((row, metadata) -> toDomain(row)).one();
        return saveReads(notification).then(updated);
    }

    /**
     * Guarda las lecturas como filas de {@code notification_reads}: las que ya
     * estaban no cambian ({@code ON CONFLICT DO NOTHING}) y solo se agregan a
     * una notificación de la misma organización (SEC-009). Va antes del
     * {@code UPDATE} para que su {@code RETURNING} ya las incluya.
     */
    private Mono<Void> saveReads(Notification notification) {
        Map<String, String> readBy = notification.getReadBy();
        if (readBy == null || readBy.isEmpty() || notification.getOrganizationId() == null) {
            return Mono.empty();
        }
        String[] userIds = readBy.keySet().stream()
                .map(userId -> requireText("readBy.userId", userId, USER_ID_MAX))
                .toArray(String[]::new);
        String[] readAts = readBy.keySet().stream()
                .map(readBy::get)
                .toArray(String[]::new);
        return databaseClient.sql("""
                        INSERT INTO notification_reads (notification_id, user_id, read_at)
                        SELECT n.id, r.user_id, CAST(r.read_at AS timestamp)
                        FROM notifications n
                        CROSS JOIN unnest(CAST(:userIds AS text[]), CAST(:readAts AS text[])) AS r(user_id, read_at)
                        WHERE n.id = :id
                          AND n.organization_id = :organizationId
                        ON CONFLICT (notification_id, user_id) DO NOTHING
                        """)
                .bind("id", UUID.fromString(notification.getId()))
                .bind("organizationId", notification.getOrganizationId())
                .bind("userIds", userIds)
                .bind("readAts", readAts)
                .then();
    }

    /** Columnas que escriben tanto el alta como la actualización. */
    private DatabaseClient.GenericExecuteSpec bindCommon(DatabaseClient.GenericExecuteSpec spec,
                                                         Notification notification) {
        DatabaseClient.GenericExecuteSpec bound = spec
                .bind("type", notification.getType())
                .bind("title", notification.getTitle())
                .bind("message", notification.getMessage())
                .bind("severity", notificationMapper.severityValue(notification.getSeverity()))
                .bind("sourceService", notification.getSourceService())
                .bind("targetRoles", notification.getTargetRoles() == null
                        ? new String[0]
                        : notification.getTargetRoles().toArray(new String[0]))
                .bind("status", notificationMapper.statusValue(notification.getStatus()));
        bound = bindNullable(bound, "referenceId", notification.getReferenceId());
        return bindNullable(bound, "targetUserId", notification.getTargetUserId());
    }

    private static DatabaseClient.GenericExecuteSpec bindNullable(DatabaseClient.GenericExecuteSpec spec,
                                                                  String name, String value) {
        return value == null ? spec.bindNull(name, String.class) : spec.bind(name, value);
    }

    static String requireText(String name, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Falta un dato obligatorio de la notificación: " + name);
        }
        return requireMaxLength(name, value, maxLength);
    }

    static String requireMaxLength(String name, String value, int maxLength) {
        if (value != null && value.length() > maxLength) {
            throw new IllegalArgumentException("El dato " + name + " supera los " + maxLength + " caracteres permitidos");
        }
        return value;
    }

    /** Sin organización (solo SUPER_ADMIN, lectura) no se acota la consulta. */
    private static boolean allOrganizations(String organizationId) {
        return organizationId == null || organizationId.isBlank();
    }

    /** Un id que no es UUID no puede existir en la tabla: se trata como "no encontrado". */
    private static UUID parseId(String id) {
        try {
            return id == null ? null : UUID.fromString(id);
        } catch (IllegalArgumentException notUuid) {
            return null;
        }
    }

    /** Fila cruda → entidad → dominio, para que el mapeo viva en {@link NotificationMapper}. */
    private Notification toDomain(Row row) {
        NotificationEntity entity = new NotificationEntity();
        entity.setId(row.get("id", UUID.class));
        entity.setType(row.get("type", String.class));
        entity.setTitle(row.get("title", String.class));
        entity.setMessage(row.get("message", String.class));
        entity.setSeverity(row.get("severity", String.class));
        entity.setSourceService(row.get("source_service", String.class));
        entity.setReferenceId(row.get("reference_id", String.class));
        entity.setTargetRoles(row.get("target_roles", String[].class));
        entity.setTargetUserId(row.get("target_user_id", String.class));
        entity.setActorUserId(row.get("actor_user_id", String.class));
        entity.setActorName(row.get("actor_name", String.class));
        entity.setActorRole(row.get("actor_role", String.class));
        entity.setReadBy(row.get("read_by", String.class));
        entity.setOrganizationId(row.get("organization_id", String.class));
        entity.setStatus(row.get("status", String.class));
        entity.setCreatedAt(row.get("created_at", LocalDateTime.class));
        entity.setUpdatedAt(row.get("updated_at", LocalDateTime.class));
        return notificationMapper.toDomain(entity);
    }
}

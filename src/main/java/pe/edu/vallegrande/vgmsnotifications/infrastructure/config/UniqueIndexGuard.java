package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.ReactiveHealthIndicator;
import org.springframework.context.annotation.Profile;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.NotificationPersistenceAdapter;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Verifica en producción que exista el índice único parcial del que depende
 * la deduplicación por tenant (SEC-009-C, SEC-022), como parte del health.
 *
 * <p>El esquema se administra a mano (no hay migraciones en el repositorio) y
 * el {@code INSERT ... ON CONFLICT (organization_id, type, reference_id) WHERE
 * ...} de {@code NotificationPersistenceAdapter} necesita ese índice con las
 * mismas columnas y el mismo predicado. Sin él, la unicidad por organización
 * no estaría garantizada por la base, así que {@code /actuator/health}
 * responde DOWN y el contenedor queda {@code unhealthy}, con el motivo en el
 * log (sin datos de conexión).</p>
 *
 * <p>La consulta es reactiva: no bloquea el arranque ni el event loop. Si la
 * base no responde, el estado queda UNKNOWN, porque lo que se verifica es el
 * esquema y la disponibilidad ya la informa el health de R2DBC. Una vez
 * encontrado el índice no se vuelve a consultar.</p>
 */
@Slf4j
@Component
@Profile("prod")
public class UniqueIndexGuard implements ReactiveHealthIndicator {

    static final String INDEX_QUERY = """
            SELECT indexdef FROM pg_indexes
            WHERE schemaname = current_schema() AND tablename = 'notifications'
            """;

    static final String MISSING_INDEX = "Falta el índice único parcial de notificaciones activas "
            + "(organization_id, type, reference_id) WHERE "
            + NotificationPersistenceAdapter.ACTIVE_REFERENCE_PREDICATE
            + ". Ver README, sección 'Índice único en la base'.";

    /** El valor del estado activo tal como aparece en la definición del índice. */
    private static final String ACTIVE_LITERAL =
            "'" + Status.ACTIVE.getPersistedValue().toLowerCase(Locale.ROOT) + "'";

    private static final Duration TIMEOUT = Duration.ofSeconds(3);

    private final DatabaseClient databaseClient;
    private final AtomicBoolean verified = new AtomicBoolean();

    public UniqueIndexGuard(DatabaseClient databaseClient) {
        this.databaseClient = databaseClient;
    }

    @Override
    public Mono<Health> health() {
        if (verified.get()) {
            return Mono.just(Health.up().build());
        }
        return databaseClient.sql(INDEX_QUERY)
                .map((row, metadata) -> row.get("indexdef", String.class))
                .all()
                .any(UniqueIndexGuard::isActiveReferenceIndex)
                .timeout(TIMEOUT)
                .map(this::toHealth)
                .onErrorResume(error -> {
                    log.warn("No se pudo verificar el índice único (tipo={})", error.getClass().getSimpleName());
                    return Mono.just(Health.unknown().build());
                });
    }

    private Health toHealth(boolean present) {
        if (!present) {
            log.error(MISSING_INDEX);
            return Health.down().build();
        }
        if (verified.compareAndSet(false, true)) {
            log.info("Índice único de notificaciones activas verificado");
        }
        return Health.up().build();
    }

    /**
     * Si la definición que devuelve {@code pg_indexes} es la del índice
     * esperado: único, sobre las tres columnas y con el predicado de activas
     * sin actor. Compara sin espacios, paréntesis ni mayúsculas porque
     * PostgreSQL reescribe la definición a su manera.
     */
    static boolean isActiveReferenceIndex(String indexDefinition) {
        if (indexDefinition == null) {
            return false;
        }
        String compact = indexDefinition.toLowerCase(Locale.ROOT).replaceAll("[\\s()]", "");
        return compact.startsWith("createuniqueindex")
                && compact.contains("organization_id,type,reference_id")
                && compact.contains("status")
                && compact.contains(ACTIVE_LITERAL)
                && compact.contains("reference_idisnotnull")
                && compact.contains("actor_user_idisnull");
    }
}

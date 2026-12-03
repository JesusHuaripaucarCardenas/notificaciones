package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.repository;

import org.springframework.data.r2dbc.repository.Modifying;
import org.springframework.data.r2dbc.repository.Query;
import org.springframework.data.repository.reactive.ReactiveCrudRepository;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.entity.NotificationEntity;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Repositorio reactivo (Spring Data R2DBC, {@link ReactiveCrudRepository}) de
 * la tabla {@code notifications}: devuelve {@code Mono}/{@code Flux} y no
 * bloquea el event loop. Es un detalle
 * interno de {@code NotificationPersistenceAdapter}: nadie fuera del adaptador
 * lo conoce.
 */
public interface NotificationRepository extends ReactiveCrudRepository<NotificationEntity, UUID> {

    /** Deduplicador del barrido: ¿ya hay en la organización una notificación con ese estado, tipo y referencia? */
    Mono<Boolean> existsByOrganizationIdAndTypeAndReferenceIdAndStatus(
            String organizationId, String type, String referenceId, String status);

    /**
     * Apaga las alertas activas de condición (p. ej. stock bajo) cuando la
     * condición ya no aplica. Los estados llegan como parámetros, tomados de
     * {@code Status}: la consulta no repite sus valores.
     */
    @Modifying
    @Query("""
            UPDATE notifications SET status = :inactiveStatus, updated_at = :now
            WHERE organization_id = :organizationId
              AND type = :type AND reference_id = :referenceId AND status = :activeStatus
            """)
    Mono<Integer> deactivateActiveByTypeAndReference(String organizationId, String type, String referenceId,
                                                     LocalDateTime now, String activeStatus,
                                                     String inactiveStatus);
}

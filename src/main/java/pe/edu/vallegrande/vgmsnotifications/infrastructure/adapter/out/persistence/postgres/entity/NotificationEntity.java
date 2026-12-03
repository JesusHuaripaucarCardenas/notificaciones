package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.entity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.ReadOnlyProperty;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.util.UUID;

/**
 * Entidad de persistencia de la tabla {@code notifications} (PostgreSQL / R2DBC).
 *
 * <p>Las consultas con arrays ({@code target_roles}), las lecturas
 * ({@code notification_reads}) y el insert con UUID generado en código van por SQL explícito en
 * {@code NotificationPersistenceAdapter}; esta entidad define el mapeo de columnas y es
 * lo que devuelven los métodos heredados de {@code ReactiveCrudRepository}.</p>
 */
@Getter
@Setter
@NoArgsConstructor
@Table("notifications")
public class NotificationEntity extends BaseEntity {

    @Id
    private UUID id;

    @Column("organization_id")
    private String organizationId;

    @Column("type")
    private String type;

    @Column("title")
    private String title;

    @Column("message")
    private String message;

    @Column("severity")
    private String severity;

    @Column("source_service")
    private String sourceService;

    @Column("reference_id")
    private String referenceId;

    @Column("target_roles")
    private String[] targetRoles;

    @Column("target_user_id")
    private String targetUserId;

    /** Quien hizo la acción, cuando la reportó el front; nulo en lo que detecta el barrido. */
    @Column("actor_user_id")
    private String actorUserId;

    @Column("actor_name")
    private String actorName;

    @Column("actor_role")
    private String actorRole;

    /**
     * Lecturas {@code {userId: instante}} en JSON. No es una columna de
     * {@code notifications}: el adaptador la arma desde la tabla
     * {@code notification_reads} con el alias {@code read_by}, así que nunca
     * se escribe por esta entidad.
     */
    @ReadOnlyProperty
    @Column("read_by")
    private String readBy;
}

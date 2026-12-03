package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.entity;

import lombok.Getter;
import lombok.Setter;
import org.springframework.data.annotation.Transient;
import org.springframework.data.relational.core.mapping.Column;

import java.time.LocalDateTime;

/**
 * Campos de auditoría comunes a las entidades de persistencia (sección 7 del estándar).
 *
 * <p>Desviación documentada: la tabla compartida {@code notifications} hoy no tiene
 * las columnas {@code created_by}/{@code updated_by}, así que esos dos campos viajan
 * como {@code @Transient} (se exponen en el modelo, no se persisten) hasta que se
 * agreguen en una migración coordinada con los demás microservicios que usan el
 * mismo {@code appdb}.</p>
 */
@Getter
@Setter
public abstract class BaseEntity {

    @Column("created_at")
    private LocalDateTime createdAt;

    @Column("updated_at")
    private LocalDateTime updatedAt;

    @Transient
    private String createdBy;

    @Transient
    private String updatedBy;

    /** Estado con soft-delete: ver {@code domain.vo.Status}. */
    @Column("status")
    private String status;
}

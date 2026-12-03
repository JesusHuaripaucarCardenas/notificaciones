package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.mapper;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.entity.NotificationEntity;
import com.fasterxml.jackson.core.type.TypeReference;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Traduce entre {@link NotificationEntity} (persistencia) y {@link Notification} (dominio). */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationMapper {

    private static final TypeReference<Map<String, String>> READ_BY_TYPE = new TypeReference<>() {
    };

    private final ObjectMapper objectMapper;

    public Notification toDomain(NotificationEntity entity) {
        if (entity == null) {
            return null;
        }
        return Notification.rehydrate()
                .id(entity.getId() != null ? entity.getId().toString() : null)
                .organizationId(entity.getOrganizationId())
                .type(entity.getType())
                .title(entity.getTitle())
                .message(entity.getMessage())
                .severity(Severity.from(entity.getSeverity()))
                .sourceService(entity.getSourceService())
                .referenceId(entity.getReferenceId())
                .targetRoles(entity.getTargetRoles() != null ? List.of(entity.getTargetRoles()) : List.of())
                .targetUserId(entity.getTargetUserId())
                .actorUserId(entity.getActorUserId())
                .actorName(entity.getActorName())
                .actorRole(entity.getActorRole())
                .readBy(readByToMap(entity.getReadBy()))
                .status(Status.from(entity.getStatus()))
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    public NotificationEntity toEntity(Notification domain) {
        if (domain == null) {
            return null;
        }
        NotificationEntity entity = new NotificationEntity();
        entity.setId(domain.getId() != null ? UUID.fromString(domain.getId()) : null);
        entity.setOrganizationId(domain.getOrganizationId());
        entity.setType(domain.getType());
        entity.setTitle(domain.getTitle());
        entity.setMessage(domain.getMessage());
        entity.setSeverity(severityValue(domain.getSeverity()));
        entity.setSourceService(domain.getSourceService());
        entity.setReferenceId(domain.getReferenceId());
        entity.setTargetRoles(domain.getTargetRoles() != null
                ? domain.getTargetRoles().toArray(new String[0])
                : new String[0]);
        entity.setTargetUserId(domain.getTargetUserId());
        entity.setActorUserId(domain.getActorUserId());
        entity.setActorName(domain.getActorName());
        entity.setActorRole(domain.getActorRole());
        entity.setReadBy(readByToJson(domain.getReadBy()));
        entity.setStatus(statusValue(domain.getStatus()));
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    /** Valor que se guarda en la columna {@code severity}; nunca nulo. */
    public String severityValue(Severity severity) {
        return (severity != null ? severity : Severity.DEFAULT).name();
    }

    /** Valor que se guarda en la columna {@code status}; nunca nulo. */
    public String statusValue(Status status) {
        return (status != null ? status : Status.ACTIVE).getPersistedValue();
    }

    /** Serializa {@code read_by} a texto JSON; ante un fallo guarda un objeto vacío en lugar de perder la fila. */
    public String readByToJson(Map<String, String> readBy) {
        try {
            return objectMapper.writeValueAsString(readBy != null ? readBy : Map.of());
        } catch (JsonProcessingException ex) {
            log.error("No se pudo serializar read_by a JSON, se guarda vacío ({})", ex.getClass().getSimpleName());
            return "{}";
        }
    }

    /** {@code read_by} guarda, por usuario, el instante ISO-8601 en que leyó la notificación. */
    public Map<String, String> readByToMap(String raw) {
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(raw, READ_BY_TYPE);
        } catch (JsonProcessingException ex) {
            log.error("No se pudo parsear read_by, se devuelve vacío ({})", ex.getClass().getSimpleName());
            return Map.of();
        }
    }
}

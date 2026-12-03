package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.entity.NotificationEntity;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationMapperTest {

    private final NotificationMapper mapper = new NotificationMapper(new ObjectMapper());

    private NotificationEntity entity() {
        NotificationEntity entity = new NotificationEntity();
        entity.setId(UUID.fromString("11111111-1111-1111-1111-111111111111"));
        entity.setOrganizationId("org-1");
        entity.setType("LOW_STOCK");
        entity.setTitle("Stock bajo");
        entity.setMessage("Quedan 2 unidades");
        entity.setSeverity("WARNING");
        entity.setSourceService("ms-medications");
        entity.setReferenceId("med-1");
        entity.setTargetRoles(new String[]{"ADMIN", "DOCTOR"});
        entity.setTargetUserId("u-1");
        entity.setReadBy("{\"u-1\":\"2026-01-01T10:00:00\"}");
        entity.setStatus("ACTIVE");
        entity.setCreatedAt(LocalDateTime.of(2026, 1, 1, 8, 0));
        entity.setUpdatedAt(LocalDateTime.of(2026, 1, 2, 8, 0));
        return entity;
    }

    @Test
    @DisplayName("toDomain traduce enums, array de roles y jsonb de lecturas")
    void toDomainMapsEverything() {
        Notification domain = mapper.toDomain(entity());

        assertThat(domain.getId()).isEqualTo("11111111-1111-1111-1111-111111111111");
        assertThat(domain.getSeverity()).isEqualTo(Severity.WARNING);
        assertThat(domain.getStatus()).isEqualTo(Status.ACTIVE);
        assertThat(domain.getTargetRoles()).containsExactly("ADMIN", "DOCTOR");
        assertThat(domain.getReadBy()).containsEntry("u-1", "2026-01-01T10:00:00");
        assertThat(domain.getOrganizationId()).isEqualTo("org-1");
    }

    @Test
    @DisplayName("ida y vuelta dominio -> entidad conserva los datos persistibles")
    void roundTripKeepsData() {
        Notification domain = mapper.toDomain(entity());

        NotificationEntity back = mapper.toEntity(domain);

        assertThat(back.getId()).isEqualTo(entity().getId());
        assertThat(back.getSeverity()).isEqualTo("WARNING");
        assertThat(back.getStatus()).isEqualTo("ACTIVE");
        assertThat(back.getTargetRoles()).containsExactly("ADMIN", "DOCTOR");
        assertThat(back.getReadBy()).contains("u-1");
    }

    @Test
    @DisplayName("severity y status nulos caen en INFO y ACTIVE al persistir")
    void nullEnumsFallBackToDefaults() {
        assertThat(mapper.severityValue(null)).isEqualTo("INFO");
        assertThat(mapper.statusValue(null)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("readBy nulo o vacío se traduce a un mapa vacío, no a null")
    void readByNullBecomesEmptyMap() {
        assertThat(mapper.readByToMap(null)).isEmpty();
        assertThat(mapper.readByToMap("")).isEmpty();
        assertThat(mapper.readByToJson(null)).isEqualTo("{}");
    }

    @Test
    @DisplayName("un readBy corrupto no rompe la lectura: devuelve mapa vacío")
    void corruptReadByIsTolerated() {
        assertThat(mapper.readByToMap("{no-es-json")).isEmpty();
    }

    @Test
    @DisplayName("un status desconocido en base de datos no revienta el mapeo")
    void unknownStatusIsNull() {
        NotificationEntity entity = entity();
        entity.setStatus("LO-QUE-SEA");
        entity.setSeverity("LO-QUE-SEA");

        Notification domain = mapper.toDomain(entity);

        assertThat(domain.getStatus()).isNull();
        assertThat(domain.getSeverity()).isNull();
    }

    @Test
    @DisplayName("nulos de entrada no revientan los mapeos")
    void nullInputs() {
        assertThat(mapper.toDomain(null)).isNull();
        assertThat(mapper.toEntity(null)).isNull();
    }

    @Test
    @DisplayName("un dominio sin roles se persiste como arreglo vacío, no como null")
    void domainWithoutRolesBecomesEmptyArray() {
        Notification domain = Notification.rehydrate().type("X").readBy(Map.of()).build();

        NotificationEntity entity = mapper.toEntity(domain);

        assertThat(entity.getTargetRoles()).isEmpty();
        assertThat(entity.getId()).isNull();
    }

    @Test
    @DisplayName("un entity sin roles se traduce a lista vacía")
    void entityWithoutRolesBecomesEmptyList() {
        NotificationEntity entity = entity();
        entity.setTargetRoles(null);

        assertThat(mapper.toDomain(entity).getTargetRoles()).isEqualTo(List.of());
    }
}

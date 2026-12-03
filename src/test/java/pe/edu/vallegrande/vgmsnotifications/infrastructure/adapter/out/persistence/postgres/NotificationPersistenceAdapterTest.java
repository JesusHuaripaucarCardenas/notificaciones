package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.r2dbc.spi.Row;
import io.r2dbc.spi.RowMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;
import org.mockito.ArgumentCaptor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.RowsFetchSpec;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.mapper.NotificationMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.repository.NotificationRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * El SQL lo prueba la prueba de integración contra Postgres; aquí se comprueba
 * qué parámetros se enlazan en cada caso y que la fila vuelva al dominio.
 */
class NotificationPersistenceAdapterTest {

    private static final UUID ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 11, 1, 10, 0);

    private DatabaseClient databaseClient;
    private DatabaseClient.GenericExecuteSpec spec;
    private NotificationRepository repository;
    private NotificationPersistenceAdapter adapter;

    @BeforeEach
    void setUp() {
        databaseClient = mock(DatabaseClient.class);
        spec = mock(DatabaseClient.GenericExecuteSpec.class);
        repository = mock(NotificationRepository.class);
        adapter = new NotificationPersistenceAdapter(
                databaseClient, repository, new NotificationMapper(new ObjectMapper()));

        when(databaseClient.sql(anyString())).thenReturn(spec);
        when(spec.bind(anyString(), any())).thenReturn(spec);
        when(spec.bindNull(anyString(), any())).thenReturn(spec);
        when(spec.then()).thenReturn(Mono.empty());
        when(spec.map(any(BiFunction.class))).thenAnswer(invocation -> {
            BiFunction<Row, RowMetadata, Notification> mapper = invocation.getArgument(0);
            Notification mapped = mapper.apply(row(), mock(RowMetadata.class));
            @SuppressWarnings("unchecked")
            RowsFetchSpec<Notification> fetch = mock(RowsFetchSpec.class);
            when(fetch.one()).thenReturn(Mono.just(mapped));
            when(fetch.all()).thenReturn(Flux.just(mapped));
            return fetch;
        });
    }

    /** Fila tal como la devuelve Postgres, con todas las columnas que lee el adaptador. */
    private static Row row() {
        Map<String, Object> values = new HashMap<>();
        values.put("id", ID);
        values.put("type", "LOW_STOCK");
        values.put("title", "Stock bajo");
        values.put("message", "Quedan 3 unidades");
        values.put("severity", "WARNING");
        values.put("source_service", "inventory");
        values.put("reference_id", "med-1");
        values.put("target_roles", new String[]{"ADMIN"});
        values.put("target_user_id", null);
        values.put("actor_user_id", "user-1");
        values.put("actor_name", "Ana Pérez");
        values.put("actor_role", "ADMIN");
        values.put("read_by", "{\"user-1\":\"2026-11-01T10:05:00\"}");
        values.put("organization_id", "org-1");
        values.put("status", "ACTIVE");
        values.put("created_at", CREATED);
        values.put("updated_at", CREATED);
        Row row = mock(Row.class);
        when(row.get(anyString(), any(Class.class)))
                .thenAnswer(invocation -> values.get(invocation.<String>getArgument(0)));
        return row;
    }

    private static Notification.NotificationBuilder base() {
        return Notification.rehydrate()
                .type("LOW_STOCK")
                .title("Stock bajo")
                .message("Quedan 3 unidades")
                .severity(Severity.WARNING)
                .sourceService("inventory")
                .targetRoles(List.of("ADMIN"))
                .readBy(Map.of())
                .status(Status.ACTIVE);
    }

    @Test
    void insertGeneratesIdAndBindsActorAndOrganization() {
        Notification toCreate = base()
                .organizationId("org-1")
                .referenceId("med-1")
                .actorUserId("user-1")
                .actorName("Ana Pérez")
                .actorRole("ADMIN")
                .build();

        StepVerifier.create(adapter.persist(toCreate))
                .assertNext(saved -> {
                    assertThat(saved.getId()).isEqualTo(ID.toString());
                    assertThat(saved.getOrganizationId()).isEqualTo("org-1");
                    assertThat(saved.getActorName()).isEqualTo("Ana Pérez");
                    assertThat(saved.getTargetRoles()).containsExactly("ADMIN");
                    assertThat(saved.getReadBy()).containsKey("user-1");
                    assertThat(saved.getStatus()).isEqualTo(Status.ACTIVE);
                })
                .verifyComplete();

        verify(databaseClient).sql(contains("INSERT INTO notifications"));
        verify(spec).bind(eq("id"), any(UUID.class));
        verify(spec).bind("organizationId", "org-1");
        verify(spec).bind("actorName", "Ana Pérez");
        verify(spec).bind("referenceId", "med-1");
        verify(spec).bindNull("targetUserId", String.class);
    }

    @Test
    void insertBindsNullsWhenOptionalFieldsAreMissing() {
        Notification toCreate = base().organizationId("org-1").targetRoles(null).targetUserId("user-9").build();

        StepVerifier.create(adapter.persist(toCreate)).expectNextCount(1).verifyComplete();

        verify(spec).bind("organizationId", "org-1");
        verify(spec).bindNull("actorUserId", String.class);
        verify(spec).bindNull("actorName", String.class);
        verify(spec).bindNull("actorRole", String.class);
        verify(spec).bindNull("referenceId", String.class);
        verify(spec).bind("targetUserId", "user-9");
        verify(spec).bind(eq("targetRoles"), any(String[].class));
    }

    @Test
    void updateUsesExistingIdAndLeavesActorUntouched() {
        Notification existing = base().id(ID.toString()).actorName("Ana Pérez").build();

        StepVerifier.create(adapter.persist(existing)).expectNextCount(1).verifyComplete();

        verify(databaseClient).sql(contains("UPDATE notifications SET"));
        verify(spec).bind("id", ID);
        verify(spec, never()).bind(eq("actorName"), any());
        verify(spec, never()).bind(eq("organizationId"), any());
    }

    @Test
    void findByIdScopedFiltersByOrganization() {
        StepVerifier.create(adapter.findByIdScoped(ID.toString(), "org-1"))
                .assertNext(found -> assertThat(found.getId()).isEqualTo(ID.toString()))
                .verifyComplete();

        verify(databaseClient).sql(contains("organization_id = :organizationId"));
        verify(spec).bind("organizationId", "org-1");
    }

    @Test
    void findByIdWithoutOrganizationReadsAllOrganizations() {
        StepVerifier.create(adapter.findByIdScoped(ID.toString(), " ")).expectNextCount(1).verifyComplete();

        verify(databaseClient, never()).sql(contains("organization_id = :organizationId"));
        verify(spec, never()).bind(eq("organizationId"), any());
    }

    @Test
    void findByIdThatIsNotUuidIsEmptyWithoutQuerying() {
        StepVerifier.create(adapter.findByIdScoped("no-es-uuid", "org-1")).verifyComplete();
        StepVerifier.create(adapter.findByIdScoped(null, "org-1")).verifyComplete();

        verifyNoInteractions(databaseClient);
    }

    @Test
    void findActiveForRoleBindsRoleUsersLimitAndOrganization() {
        StepVerifier.create(adapter.findActiveForRole("ADMIN", List.of("user-1"), "org-1", 20))
                .expectNextCount(1)
                .verifyComplete();

        verify(spec).bind("role", "ADMIN");
        verify(spec).bind(eq("targetUserIds"), any(String[].class));
        verify(spec).bind("limit", 20);
        verify(spec).bind("organizationId", "org-1");
    }

    @Test
    void findActiveForRoleWithoutRoleUsersOrOrganization() {
        StepVerifier.create(adapter.findActiveForRole(null, null, null, 5))
                .expectNextCount(1)
                .verifyComplete();

        verify(spec).bind("role", "");
        verify(spec, never()).bind(eq("organizationId"), any());
    }

    @Test
    void existsActiveDelegatesToRepositoryWithPersistedStatus() {
        when(repository.existsByOrganizationIdAndTypeAndReferenceIdAndStatus("org-1", "LOW_STOCK", "med-1",
                Status.ACTIVE.getPersistedValue())).thenReturn(Mono.just(true));

        StepVerifier.create(adapter.existsActiveByTypeAndReference("LOW_STOCK", "med-1", "org-1"))
                .expectNext(true)
                .verifyComplete();
    }

    @Test
    void deactivateDelegatesToRepository() {
        when(repository.deactivateActiveByTypeAndReference(eq("org-1"), eq("LOW_STOCK"), eq("med-1"), any(),
                eq("ACTIVE"), eq("INACTIVE")))
                .thenReturn(Mono.just(2));

        StepVerifier.create(adapter.deactivateByTypeAndReference("LOW_STOCK", "med-1", "org-1")).verifyComplete();

        verify(repository).deactivateActiveByTypeAndReference(eq("org-1"), eq("LOW_STOCK"), eq("med-1"), any(),
                eq("ACTIVE"), eq("INACTIVE"));
    }

    @Test
    @DisplayName("un alta sin organización se rechaza antes de tocar la base (DB6-B012)")
    void insertWithoutOrganizationIsRejected() {
        assertThatThrownBy(() -> adapter.persist(base().build())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adapter.persist(base().organizationId(" ").build()))
                .isInstanceOf(IllegalArgumentException.class);
        verify(databaseClient, never()).sql(anyString());
    }

    @Test
    @DisplayName("los textos más largos que su columna o los obligatorios vacíos se rechazan en alta y edición (DB6-B013)")
    void invalidValuesAreRejected() {
        List<Notification> invalid = List.of(
                base().organizationId("org-1").title("a".repeat(NotificationPersistenceAdapter.TITLE_MAX + 1)).build(),
                base().organizationId("org-1").type("a".repeat(NotificationPersistenceAdapter.TYPE_MAX + 1)).build(),
                base().organizationId("org-1").message(" ").build(),
                base().organizationId("org-1").message("a".repeat(NotificationPersistenceAdapter.MESSAGE_MAX + 1)).build(),
                base().organizationId("org-1").referenceId("a".repeat(101)).build(),
                base().organizationId("org-1").actorName("a".repeat(201)).build(),
                base().organizationId("org-1").targetRoles(List.of("a".repeat(51))).build(),
                base().id(ID.toString()).organizationId("org-1").sourceService(null).build());
        invalid.forEach(notification -> assertThatThrownBy(() -> adapter.persist(notification))
                .isInstanceOf(IllegalArgumentException.class));
        verify(databaseClient, never()).sql(anyString());
    }

    @Test
    @DisplayName("un texto en el límite de su columna se guarda")
    void valuesAtTheLimitAreAccepted() {
        Notification atLimit = base().organizationId("org-1")
                .title("a".repeat(NotificationPersistenceAdapter.TITLE_MAX))
                .message("a".repeat(NotificationPersistenceAdapter.MESSAGE_MAX))
                .build();

        StepVerifier.create(adapter.persist(atLimit)).expectNextCount(1).verifyComplete();
    }

    @Test
    @DisplayName("las lecturas se guardan como filas de notification_reads, solo dentro de la organización (DB6-B017)")
    void readsAreStoredAsRows() {
        Notification read = base().id(ID.toString()).organizationId("org-1")
                .readBy(Map.of("user-1", "2026-11-01T10:05")).build();

        StepVerifier.create(adapter.persist(read))
                .assertNext(saved -> assertThat(saved.getReadBy()).containsKey("user-1"))
                .verifyComplete();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(databaseClient, org.mockito.Mockito.times(2)).sql(sql.capture());
        assertThat(sql.getAllValues()).anySatisfy(statement -> assertThat(statement)
                .contains("INSERT INTO notification_reads")
                .contains("AND n.organization_id = :organizationId")
                .contains("ON CONFLICT (notification_id, user_id) DO NOTHING"));
        assertThat(sql.getAllValues()).allSatisfy(statement -> assertThat(statement).doesNotContain(":readBy"));
        verify(spec).bind("userIds", new String[]{"user-1"});
        verify(spec).bind("readAts", new String[]{"2026-11-01T10:05"});
    }

    @Test
    @DisplayName("sin lecturas no se escribe en notification_reads y la lectura las arma desde esa tabla")
    void withoutReadsOnlyUpdates() {
        StepVerifier.create(adapter.persist(base().id(ID.toString()).organizationId("org-1").build()))
                .expectNextCount(1).verifyComplete();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(databaseClient).sql(sql.capture());
        assertThat(sql.getValue()).contains("UPDATE notifications SET").contains("FROM notification_reads r");
    }

    @Test
    @DisplayName("la bandeja filtra el rol con @> para que pueda usar el índice GIN de target_roles (DB6-B020)")
    void roleFilterUsesArrayContainment() {
        StepVerifier.create(adapter.findActiveForRole("ADMIN", List.of(), "org-1", 10))
                .expectNextCount(1).verifyComplete();

        verify(databaseClient).sql(contains("target_roles @> ARRAY[CAST(:role AS text)]"));
    }
}

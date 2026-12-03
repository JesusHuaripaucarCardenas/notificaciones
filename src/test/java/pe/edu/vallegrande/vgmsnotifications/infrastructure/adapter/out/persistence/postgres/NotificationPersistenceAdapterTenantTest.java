package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.r2dbc.spi.RowMetadata;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.r2dbc.core.DatabaseClient;
import org.springframework.r2dbc.core.RowsFetchSpec;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.mapper.NotificationMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.repository.NotificationRepository;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.LinkedList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Escrituras acotadas al tenant e idempotencia del alta en el SQL del
 * adaptador (SEC-009, SEC-022).
 */
class NotificationPersistenceAdapterTenantTest {

    private DatabaseClient databaseClient;
    private DatabaseClient.GenericExecuteSpec spec;
    private NotificationPersistenceAdapter adapter;
    /** Lo que devuelve cada consulta, en orden: null = sin fila. */
    private final Deque<Notification> results = new LinkedList<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        databaseClient = mock(DatabaseClient.class);
        spec = mock(DatabaseClient.GenericExecuteSpec.class);
        adapter = new NotificationPersistenceAdapter(databaseClient, mock(NotificationRepository.class),
                new NotificationMapper(new ObjectMapper()));
        when(databaseClient.sql(anyString())).thenReturn(spec);
        when(spec.bind(anyString(), any())).thenReturn(spec);
        when(spec.bindNull(anyString(), any())).thenReturn(spec);
        when(spec.map(any(BiFunction.class))).thenAnswer(invocation -> {
            RowsFetchSpec<Notification> fetch = mock(RowsFetchSpec.class);
            Notification next = results.isEmpty() ? null : results.poll();
            when(fetch.one()).thenReturn(Mono.justOrEmpty(next));
            return fetch;
        });
    }

    private static Notification lowStock(String id) {
        return Notification.rehydrate()
                .id(id)
                .organizationId("org-1")
                .type("LOW_STOCK")
                .title("Stock bajo")
                .message("Quedan 3 unidades")
                .severity(Severity.WARNING)
                .sourceService("inventory")
                .referenceId("med-1")
                .targetRoles(List.of("ADMIN"))
                .readBy(Map.of())
                .status(Status.ACTIVE)
                .build();
    }

    @Test
    @DisplayName("el alta usa ON CONFLICT sobre el índice único de activas por organización")
    void insertIsIdempotentInSql() {
        results.add(lowStock("11111111-1111-1111-1111-111111111111"));

        StepVerifier.create(adapter.persist(lowStock(null))).expectNextCount(1).verifyComplete();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(databaseClient).sql(sql.capture());
        assertThat(sql.getValue())
                .contains("ON CONFLICT (organization_id, type, reference_id) WHERE")
                .contains("status = 'ACTIVE' AND reference_id IS NOT NULL AND actor_user_id IS NULL")
                .contains("DO NOTHING");
    }

    @Test
    @DisplayName("si el alta choca con una activa equivalente, se devuelve la existente de la misma organización")
    void conflictingInsertReturnsTheExistingOne() {
        results.add(null);
        results.add(lowStock("22222222-2222-2222-2222-222222222222"));

        StepVerifier.create(adapter.persist(lowStock(null)))
                .assertNext(found -> assertThat(found.getId()).isEqualTo("22222222-2222-2222-2222-222222222222"))
                .verifyComplete();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(databaseClient, atLeastOnce()).sql(sql.capture());
        assertThat(sql.getAllValues().get(1))
                .contains("WHERE organization_id = :organizationId")
                .contains("AND actor_user_id IS NULL");
        verify(spec, atLeastOnce()).bind("organizationId", "org-1");
    }

    @Test
    @DisplayName("una alta sin referencia que no devuelve fila no busca equivalentes")
    void insertWithoutReferenceDoesNotLookForEquivalents() {
        Notification manual = lowStock(null).toBuilder().referenceId(null).build();

        StepVerifier.create(adapter.persist(manual)).verifyComplete();

        verify(databaseClient).sql(anyString());
    }

    @Test
    @DisplayName("la actualización filtra por id y por la organización de la notificación")
    void updateIsScopedToTheOrganization() {
        results.add(lowStock("11111111-1111-1111-1111-111111111111"));

        StepVerifier.create(adapter.persist(lowStock("11111111-1111-1111-1111-111111111111")))
                .expectNextCount(1)
                .verifyComplete();

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(databaseClient).sql(sql.capture());
        assertThat(sql.getValue()).contains("WHERE id = :id").contains("AND organization_id = :organizationId");
        verify(spec).bind("organizationId", "org-1");
    }

    @Test
    @DisplayName("una actualización fuera de la organización no encuentra fila y no devuelve nada")
    void updateOutsideTheOrganizationChangesNothing() {
        results.add(null);

        StepVerifier.create(adapter.persist(lowStock("11111111-1111-1111-1111-111111111111")))
                .verifyComplete();
    }

    @SuppressWarnings("unused")
    private static RowMetadata metadata() {
        return mock(RowMetadata.class);
    }
}

package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.boot.actuate.health.Status;
import org.springframework.r2dbc.core.DatabaseClient;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UniqueIndexGuardTest {

    /** Definición tal como la devuelve pg_indexes para el índice del README. */
    private static final String EXPECTED = "CREATE UNIQUE INDEX uq_notifications_active_reference "
            + "ON public.notifications USING btree (organization_id, type, reference_id) "
            + "WHERE (((status)::text = 'ACTIVE'::text) AND (reference_id IS NOT NULL) AND (actor_user_id IS NULL))";

    private static final String PLAIN = "CREATE INDEX ix_notifications_org_status_created "
            + "ON public.notifications USING btree (organization_id, status, created_at DESC)";

    @Test
    @DisplayName("reconoce el índice único parcial aunque PostgreSQL lo reescriba")
    void recognizesTheExpectedIndex() {
        assertThat(UniqueIndexGuard.isActiveReferenceIndex(EXPECTED)).isTrue();
    }

    @Test
    @DisplayName("no acepta un índice sin organización, no único o sin el predicado")
    void rejectsLookalikes() {
        assertThat(UniqueIndexGuard.isActiveReferenceIndex(null)).isFalse();
        assertThat(UniqueIndexGuard.isActiveReferenceIndex(PLAIN)).isFalse();
        assertThat(UniqueIndexGuard.isActiveReferenceIndex(EXPECTED.replace("UNIQUE ", ""))).isFalse();
        assertThat(UniqueIndexGuard.isActiveReferenceIndex(
                EXPECTED.replace("organization_id, ", ""))).isFalse();
        assertThat(UniqueIndexGuard.isActiveReferenceIndex(
                EXPECTED.replace(" AND (actor_user_id IS NULL)", ""))).isFalse();
    }

    @Test
    @DisplayName("health UP si el índice existe, y no lo vuelve a consultar")
    void upWhenIndexExists() {
        DatabaseClient database = databaseReturning(Flux.just(PLAIN, EXPECTED));
        UniqueIndexGuard guard = new UniqueIndexGuard(database);
        clearInvocations(database);

        StepVerifier.create(guard.health()).assertNext(h -> assertThat(h.getStatus()).isEqualTo(Status.UP))
                .verifyComplete();
        StepVerifier.create(guard.health()).assertNext(h -> assertThat(h.getStatus()).isEqualTo(Status.UP))
                .verifyComplete();
        verify(database, times(1)).sql(anyString());
    }

    @Test
    @DisplayName("health DOWN si falta el índice, sin detalles de conexión")
    void downWhenIndexIsMissing() {
        UniqueIndexGuard guard = new UniqueIndexGuard(databaseReturning(Flux.just(PLAIN)));

        StepVerifier.create(guard.health())
                .assertNext(h -> {
                    assertThat(h.getStatus()).isEqualTo(Status.DOWN);
                    assertThat(h.getDetails()).isEmpty();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("si la base no responde queda UNKNOWN: verifica esquema, no disponibilidad")
    void unknownWhenDatabaseIsUnreachable() {
        UniqueIndexGuard guard = new UniqueIndexGuard(
                databaseReturning(Flux.error(new IllegalStateException("sin conexión"))));

        StepVerifier.create(guard.health()).assertNext(h -> assertThat(h.getStatus()).isEqualTo(Status.UNKNOWN))
                .verifyComplete();
    }

    @SuppressWarnings("unchecked")
    private static DatabaseClient databaseReturning(Flux<String> definitions) {
        DatabaseClient client = mock(DatabaseClient.class, Answers.RETURNS_DEEP_STUBS);
        when(client.sql(anyString()).map(any(java.util.function.BiFunction.class)).all())
                .thenReturn((Flux) definitions);
        return client;
    }
}

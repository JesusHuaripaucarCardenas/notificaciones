package pe.edu.vallegrande.vgmsnotifications.infrastructure.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.OrganizationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.persistence.postgres.InMemoryNotificationRepository;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

/**
 * Aislamiento entre tenants, pertenencia del recurso e idempotencia, de punta
 * a punta por HTTP (SEC-009, SEC-010, SEC-020, SEC-022, SEC-024).
 *
 * <p>Corre con los casos de uso reales y un almacén en memoria que aplica las
 * mismas reglas que el SQL (filtro de organización en lecturas y escrituras y
 * el índice único de activas), así que cada prueba comprueba tanto la
 * respuesta como el estado que quedó guardado.</p>
 */
@SpringBootTest(properties = {
        "notifications.poll-initial-delay-ms=3600000",
        "management.health.r2dbc.enabled=false"
})
@AutoConfigureWebTestClient
class TenantAndOwnershipSecurityTest {

    private static final String ORG_A = "org-a";
    private static final String ORG_B = "org-b";
    private static final String BASE = "/api/v1/notifications";

    @TestConfiguration
    static class InMemoryStoreConfig {

        @Bean
        @Primary
        InMemoryNotificationRepository inMemoryNotificationRepository() {
            return new InMemoryNotificationRepository();
        }
    }

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private InMemoryNotificationRepository store;

    @MockBean
    private SweepSourcesUseCase sweepSources;

    @MockBean
    private OrganizationsClientPort organizationsClient;

    @BeforeEach
    void setUp() {
        store.clear();
        when(sweepSources.sweepForReaderIfDue(any())).thenReturn(Mono.empty());
        when(organizationsClient.fetchAll()).thenReturn(Flux.empty());
    }

    // ── Dos organizaciones ─────────────────────────────────────────────────

    @Test
    @DisplayName("un ADMIN de otra organización no puede leer el recurso: 404 sin revelar su contenido")
    void crossTenantReadIsNotFound() {
        Notification foreign = store.save(notification(ORG_A, List.of("ADMIN"), null));

        byte[] body = as("ADMIN", "admin-b", ORG_B).get().uri(BASE + "/" + foreign.getId())
                .exchange()
                .expectStatus().isNotFound()
                .expectBody().returnResult().getResponseBodyContent();

        assertThat(new String(body)).doesNotContain(foreign.getTitle()).doesNotContain(ORG_A);
    }

    @Test
    @DisplayName("otra organización no puede marcar como leída una notificación ajena y su estado no cambia")
    void crossTenantMarkReadIsRejectedAndNothingChanges() {
        Notification foreign = store.save(notification(ORG_A, List.of("ADMIN"), null));

        as("ADMIN", "admin-b", ORG_B).patch().uri(BASE + "/" + foreign.getId() + "/read")
                .exchange()
                .expectStatus().isNotFound();

        assertThat(store.stored(foreign.getId()).orElseThrow().getReadBy()).isEmpty();
    }

    @Test
    @DisplayName("otra organización no puede desactivar una notificación ajena y sigue activa")
    void crossTenantDeactivateIsRejectedAndStaysActive() {
        Notification foreign = store.save(notification(ORG_A, List.of("ADMIN"), null));

        as("ADMIN", "admin-b", ORG_B).patch().uri(BASE + "/" + foreign.getId() + "/status")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("status", "INACTIVE"))
                .exchange()
                .expectStatus().isNotFound();

        assertThat(store.stored(foreign.getId()).orElseThrow().getStatus()).isEqualTo(Status.ACTIVE);
    }

    @Test
    @DisplayName("la bandeja de cada organización solo trae lo suyo")
    void inboxDoesNotLeakAcrossTenants() {
        Notification ofA = store.save(notification(ORG_A, List.of("ADMIN"), null));

        as("ADMIN", "admin-b", ORG_B).get().uri(BASE + "/mine")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.data.length()").isEqualTo(0);

        as("ADMIN", "admin-a", ORG_A).get().uri(BASE + "/mine")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.data[0].id").isEqualTo(ofA.getId());
    }

    @Test
    @DisplayName("el header de organización no permite a un ADMIN saltar a otro tenant")
    void organizationHeaderCannotSwitchTenant() {
        Notification foreign = store.save(notification(ORG_A, List.of("ADMIN"), null));

        as("ADMIN", "admin-b", ORG_B).get().uri(BASE + "/" + foreign.getId())
                .header("X-Organization-Id", ORG_A)
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    @DisplayName("dentro de su organización, el ADMIN sí desactiva la notificación")
    void sameTenantDeactivateWorks() {
        Notification own = store.save(notification(ORG_A, List.of("ADMIN"), null));

        as("ADMIN", "admin-a", ORG_A).patch().uri(BASE + "/" + own.getId() + "/status")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("status", "INACTIVE"))
                .exchange()
                .expectStatus().isOk();

        assertThat(store.stored(own.getId()).orElseThrow().getStatus()).isEqualTo(Status.INACTIVE);
    }

    // ── Pertenencia: notificaciones dirigidas a una persona ────────────────

    @Test
    @DisplayName("otro doctor de la misma organización no ve la cita asignada a un colega")
    void anotherDoctorCannotReadIt() {
        Notification appointment = store.save(notification(ORG_A, List.of("ADMIN"), "doctor-1"));

        as("DOCTOR", "doctor-2", ORG_A).get().uri(BASE + "/" + appointment.getId())
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    @DisplayName("otro doctor no puede marcarla como leída y el registro queda intacto")
    void anotherDoctorCannotMarkItRead() {
        Notification appointment = store.save(notification(ORG_A, List.of("ADMIN"), "doctor-1"));

        as("DOCTOR", "doctor-2", ORG_A).patch().uri(BASE + "/" + appointment.getId() + "/read")
                .exchange()
                .expectStatus().isNotFound();

        assertThat(store.stored(appointment.getId()).orElseThrow().getReadBy()).isEmpty();
    }

    @Test
    @DisplayName("el doctor destinatario sí la lee y la marca como leída a su nombre")
    void addresseeCanReadAndMarkIt() {
        Notification appointment = store.save(notification(ORG_A, List.of("ADMIN"), "doctor-1"));

        as("DOCTOR", "doctor-1", ORG_A).patch().uri(BASE + "/" + appointment.getId() + "/read")
                .exchange()
                .expectStatus().isOk();

        assertThat(store.stored(appointment.getId()).orElseThrow().getReadBy()).containsKey("doctor-1");
    }

    @Test
    @DisplayName("el alias userId del token firmado identifica al destinatario")
    void signedUserIdAliasIdentifiesTheAddressee() {
        Notification appointment = store.save(notification(ORG_A, List.of("ADMIN"), "mongo-doctor-1"));

        as("DOCTOR", "kc-sub-1", ORG_A, jwt -> jwt.claim("userId", "mongo-doctor-1"))
                .get().uri(BASE + "/" + appointment.getId())
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    @DisplayName("un claim userId contradictorio (varios valores) no suplanta al destinatario")
    void contradictoryUserIdClaimIsIgnored() {
        Notification appointment = store.save(notification(ORG_A, List.of("ADMIN"), "mongo-doctor-1"));

        as("DOCTOR", "kc-sub-2", ORG_A, jwt -> jwt.claim("userId", List.of("mongo-doctor-1", "mongo-doctor-2")))
                .get().uri(BASE + "/" + appointment.getId())
                .exchange()
                .expectStatus().isNotFound();
    }

    // ── Idempotencia ───────────────────────────────────────────────────────

    @Test
    @DisplayName("reintentar la misma creación no duplica: devuelve la misma notificación")
    void retriedCreateDoesNotDuplicate() {
        String body = """
                {"type":"MANUAL_NOTICE","title":"Corte de agua","message":"Mañana de 8 a 10",
                 "sourceService":"ms-notifications","referenceId":"aviso-2026-11-10",
                 "targetRoles":["ADMIN"]}
                """;

        String first = create(body);
        String second = create(body);

        assertThat(second).isEqualTo(first);
        assertThat(store.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("reintentar un alta sin referenceId con el mismo Idempotency-Key no duplica")
    void retriedCreateWithIdempotencyKeyDoesNotDuplicate() {
        String body = """
                {"type":"MANUAL_NOTICE","title":"Reunión","message":"Hoy 5 pm",
                 "sourceService":"ms-notifications","targetRoles":["ADMIN"]}
                """;

        String first = createWithKey(body, "reintento-0001");
        String second = createWithKey(body, "reintento-0001");
        String other = createWithKey(body, "reintento-0002");

        assertThat(second).isEqualTo(first);
        assertThat(other).isNotEqualTo(first);
        assertThat(store.size()).isEqualTo(2);
    }

    @Test
    @DisplayName("un reintento con la misma clave y otro contenido no duplica ni sobrescribe: devuelve la original")
    void retryWithSameKeyDoesNotOverwrite() {
        String original = """
                {"type":"MANUAL_NOTICE","title":"Corte de agua","message":"Mañana de 8 a 10",
                 "sourceService":"ms-notifications","targetRoles":["ADMIN"]}
                """;
        String altered = """
                {"type":"MANUAL_NOTICE","title":"Título cambiado","message":"Otro texto",
                 "sourceService":"ms-notifications","targetRoles":["ADMIN","DOCTOR"]}
                """;

        String firstId = createWithKey(original, "reintento-0100");
        as("ADMIN", "admin-a", ORG_A).post().uri(BASE)
                .header("Idempotency-Key", "reintento-0100")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(altered)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.id").isEqualTo(firstId)
                .jsonPath("$.data.title").isEqualTo("Corte de agua");

        assertThat(store.size()).isEqualTo(1);
        Notification stored = store.stored(firstId).orElseThrow();
        assertThat(stored.getTitle()).isEqualTo("Corte de agua");
        assertThat(stored.getMessage()).isEqualTo("Mañana de 8 a 10");
        assertThat(stored.getTargetRoles()).containsExactly("ADMIN");
    }

    @Test
    @DisplayName("un alta sin referenceId ni Idempotency-Key se rechaza con 422 y no guarda nada")
    void createWithoutIdempotencyKeyIsRejected() {
        as("ADMIN", "admin-a", ORG_A).post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON).bodyValue("""
                        {"type":"MANUAL_NOTICE","title":"Sin clave","message":"x",
                         "sourceService":"ms-notifications","targetRoles":["ADMIN"]}
                        """)
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.data.code").isEqualTo("BUSINESS_RULE_VIOLATION");

        assertThat(store.size()).isZero();
    }

    @Test
    @DisplayName("la misma referencia en otra organización sí crea su propia notificación")
    void sameReferenceInAnotherTenantIsIndependent() {
        String body = """
                {"type":"MANUAL_NOTICE","title":"Corte de agua","message":"Mañana de 8 a 10",
                 "sourceService":"ms-notifications","referenceId":"aviso-2026-11-10",
                 "targetRoles":["ADMIN"]}
                """;

        String inA = create(body);
        String inB = as("ADMIN", "admin-b", ORG_B).post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange().expectStatus().isCreated()
                .expectBody(Map.class).returnResult().getResponseBody().get("data") instanceof Map<?, ?> data ? String.valueOf(data.get("id")) : null;

        assertThat(inB).isNotEqualTo(inA);
        assertThat(store.size()).isEqualTo(2);
    }

    private String createWithKey(String body, String key) {
        return as("ADMIN", "admin-a", ORG_A).post().uri(BASE)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange().expectStatus().isCreated()
                .expectBody(Map.class).returnResult().getResponseBody().get("data") instanceof Map<?, ?> data
                ? String.valueOf(data.get("id")) : null;
    }

    private String create(String body) {
        return as("ADMIN", "admin-a", ORG_A).post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody(Map.class).returnResult().getResponseBody().get("data") instanceof Map<?, ?> data ? String.valueOf(data.get("id")) : null;
    }

    // ── Entradas inválidas por HTTP (SEC-016, SEC-024-C) ───────────────────

    @Test
    @DisplayName("un alta con campos vacíos y un rol inventado responde 422 con los campos públicos y no guarda nada")
    void invalidCreateBodyIsRejectedWithFieldErrors() {
        String body = """
                {"type":"","title":"","message":"Hola","sourceService":"ms-notifications",
                 "referenceId":"aviso-invalido","targetRoles":["ROOT"]}
                """;

        @SuppressWarnings("unchecked")
        Map<String, Object> response = as("ADMIN", "admin-a", ORG_A).post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody(Map.class).returnResult().getResponseBody();

        assertThat(response).containsEntry("success", false);
        List<Object> fields = ((List<?>) response.get("data")).stream()
                .map(error -> (Object) ((Map<?, ?>) error).get("field"))
                .toList();
        assertThat(fields).contains("tipo", "título", "roles destino");
        assertThat(String.valueOf(response)).doesNotContain("ROOT").doesNotContain("Exception");
        assertThat(store.size()).isZero();
    }

    @Test
    @DisplayName("un JSON mal formado responde 422 con mensaje fijo y no guarda nada")
    void malformedJsonIsRejected() {
        @SuppressWarnings("unchecked")
        Map<String, Object> response = as("ADMIN", "admin-a", ORG_A).post().uri(BASE)
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{\"type\": \"MANUAL\", \"title\": ")
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody(Map.class).returnResult().getResponseBody();

        assertThat(response).containsEntry("success", false);
        assertThat(String.valueOf(response)).doesNotContain("Jackson").doesNotContain("at [Source");
        assertThat(store.size()).isZero();
    }

    @Test
    @DisplayName("un reporte de actividad con un tipo de registro desconocido responde 422 y no guarda nada")
    void unknownActivityEntityIsRejected() {
        String body = """
                {"action":"CREATED","entity":"PAYROLL","entityLabel":"Planilla"}
                """;

        as("CASHIER", "caja-a", ORG_A).post().uri(BASE + "/activities")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.success").isEqualTo(false);

        assertThat(store.size()).isZero();
    }

    @Test
    @DisplayName("un reporte de actividad sin nombre del registro responde 422 con el campo y no guarda nada")
    void activityWithoutLabelIsRejected() {
        String body = """
                {"action":"CREATED","entity":"DONATION","entityLabel":"  "}
                """;

        as("CASHIER", "caja-a", ORG_A).post().uri(BASE + "/activities")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody().jsonPath("$.data[0].field").isEqualTo("nombre del registro");

        assertThat(store.size()).isZero();
    }

    // ── Audiencia de donaciones y productos ────────────────────────────────

    @Test
    @DisplayName("una donación avisa solo a MANAGER, ADMIN y CASHIER de su organización")
    void donationReachesOnlyManagementAndCashier() {
        String body = """
                {"action":"CREATED","entity":"DONATION","entityId":"don-1","entityLabel":"DON-2026-11-11-0001"}
                """;

        as("CASHIER", "caja-a", ORG_A).post().uri(BASE + "/activities")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.title").isEqualTo("Nueva donación")
                .jsonPath("$.data.sourceService").isEqualTo("ms-donation");

        assertThat(inboxTitles("MANAGER", ORG_A)).contains("Nueva donación");
        assertThat(inboxTitles("ADMIN", ORG_A)).contains("Nueva donación");
        assertThat(inboxTitles("CASHIER", ORG_A)).contains("Nueva donación");
        assertThat(inboxTitles("DOCTOR", ORG_A)).doesNotContain("Nueva donación");
        assertThat(inboxTitles("BUYER", ORG_A)).doesNotContain("Nueva donación");
        assertThat(inboxTitles("ADMIN", ORG_B)).doesNotContain("Nueva donación");
    }

    @Test
    @DisplayName("revocar una donación se notifica como «Donación revocada»")
    void revokedDonationIsNotified() {
        String body = """
                {"action":"REVOKED","entity":"DONATION","entityId":"don-1","entityLabel":"DON-2026-11-11-0001"}
                """;

        as("ADMIN", "admin-a", ORG_A).post().uri(BASE + "/activities")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.data.title").isEqualTo("Donación revocada");
    }

    @Test
    @DisplayName("un producto nuevo avisa a quienes entran al módulo de productos")
    void productReachesProductsModule() {
        String body = """
                {"action":"CREATED","entity":"PRODUCT","entityId":"prod-1","entityLabel":"Alcohol en gel 1L"}
                """;

        as("BUYER", "compras-a", ORG_A).post().uri(BASE + "/activities")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(body)
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.data.title").isEqualTo("Nuevo producto");

        assertThat(inboxTitles("ADMIN", ORG_A)).contains("Nuevo producto");
        assertThat(inboxTitles("CASHIER", ORG_A)).contains("Nuevo producto");
        assertThat(inboxTitles("BUYER", ORG_A)).contains("Nuevo producto");
        assertThat(inboxTitles("DOCTOR", ORG_A)).doesNotContain("Nuevo producto");
    }

    private List<Object> inboxTitles(String role, String organizationId) {
        Map<?, ?> body = as(role, role.toLowerCase() + "-lector", organizationId).get().uri(BASE + "/mine")
                .exchange()
                .expectStatus().isOk()
                .expectBody(Map.class).returnResult().getResponseBody();
        List<?> inbox = (List<?>) body.get("data");
        return inbox.stream().map(item -> (Object) ((Map<?, ?>) item).get("title")).toList();
    }

    // ── Apoyo ──────────────────────────────────────────────────────────────

    private static Notification notification(String organizationId, List<String> roles, String targetUserId) {
        return Notification.rehydrate()
                .organizationId(organizationId)
                .type("NEW_APPOINTMENT")
                .title("Nueva cita agendada")
                .message("Cita del paciente para mañana.")
                .severity(Severity.INFO)
                .sourceService("ms-appointments")
                .referenceId("cita-" + organizationId)
                .targetRoles(roles)
                .targetUserId(targetUserId)
                .readBy(new HashMap<>())
                .status(Status.ACTIVE)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    private WebTestClient as(String role, String subject, String organizationId) {
        return as(role, subject, organizationId, jwt -> { });
    }

    private WebTestClient as(String role, String subject, String organizationId,
                             Consumer<org.springframework.security.oauth2.jwt.Jwt.Builder> extra) {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> {
                    jwt.subject(subject)
                            .claim("realm_access", Map.of("roles", List.of(role)))
                            .claim("organizationId", organizationId);
                    extra.accept(jwt);
                })
                .authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}

package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.reactive.server.WebTestClient;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.CreateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.DeactivateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SendWelcomeEmailUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SweepSourcesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.OrganizationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.config.SchedulingConfig;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDateTime;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;
import static org.mockito.Mockito.timeout;

/**
 * Contrato HTTP de los controllers con el servicio simulado: no toca la base de
 * datos, así que corre en el pipeline. La prueba contra la base real está en
 * {@code NotificationRestIT}.
 */
@SpringBootTest(properties = {
        "notifications.poll-initial-delay-ms=3600000"
})
@AutoConfigureWebTestClient
class NotificationRestTest {

    @Autowired
    private WebTestClient webTestClient;

    @Autowired
    private SchedulingConfig schedulingConfig;

    /**
     * Se simula el almacén y no los casos de uso de lectura: así las reglas de
     * quién puede leer qué, que viven en esos casos de uso, se prueban de verdad.
     */
    @MockBean
    private NotificationRepositoryPort notificationRepository;

    @MockBean
    private CreateNotificationUseCase createNotification;

    @MockBean
    private DeactivateNotificationUseCase deactivateNotification;

    @MockBean
    private SweepSourcesUseCase sweepSources;

    @MockBean
    private OrganizationsClientPort organizationsClient;

    @MockBean
    private SendWelcomeEmailUseCase sendWelcomeEmail;

    @BeforeEach
    void setUp() {
        when(sweepSources.sweepForReaderIfDue(any())).thenReturn(Mono.empty());
        when(organizationsClient.fetchAll()).thenReturn(Flux.empty());
    }

    private Notification stored() {
        return Notification.rehydrate()
                .id("11111111-1111-1111-1111-111111111111")
                .organizationId("org-1")
                .type("LOW_STOCK")
                .title("Stock bajo de medicamento")
                .message("\"Paracetamol\" tiene 2 unidades (mínimo 5).")
                .severity(Severity.WARNING)
                .sourceService("ms-medications")
                .referenceId("med-1")
                .targetRoles(List.of("ADMIN", "DOCTOR"))
                .readBy(Map.of())
                .status(Status.ACTIVE)
                .createdAt(LocalDateTime.of(2026, 3, 1, 10, 0))
                .updatedAt(LocalDateTime.of(2026, 3, 1, 10, 0))
                .build();
    }

    private WebTestClient as(String role) {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> jwt
                        .subject("u-1")
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .claim("organizationId", "org-1"))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    /** Como {@link #as(String)}, pero con el nombre que el realm tiene del usuario. */
    private WebTestClient as(String role, String givenName, String familyName) {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> jwt
                        .subject("u-1")
                        .claim("realm_access", Map.of("roles", List.of(role)))
                        .claim("organizationId", "org-1")
                        .claim("given_name", givenName)
                        .claim("family_name", familyName))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role)));
    }

    /** SUPER_ADMIN no pertenece a ninguna organización: su token no trae el claim. */
    private WebTestClient asSuperAdmin() {
        return webTestClient.mutateWith(mockJwt()
                .jwt(jwt -> jwt
                        .subject("u-super")
                        .claim("realm_access", Map.of("roles", List.of("SUPER_ADMIN"))))
                .authorities(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN")));
    }

    @Test
    @DisplayName("un token sin rol de la aplicación recibe 403 en la bandeja y en las acciones")
    void tokenWithoutAppRoleIsForbidden() {
        as("GUEST").get().uri("/api/v1/notifications/mine").exchange().expectStatus().isForbidden();
        as("GUEST").get().uri("/api/v1/notifications/00000000-0000-0000-0000-000000000001").exchange().expectStatus().isForbidden();
        as("GUEST").patch().uri("/api/v1/notifications/00000000-0000-0000-0000-000000000001/read").exchange().expectStatus().isForbidden();
    }

    @Test
    @DisplayName("/mine devuelve las notificaciones dentro del sobre ApiResponse")
    void mineReturnsWrappedList() {
        when(notificationRepository.findActiveForRole(anyString(), any(), anyString(), anyInt()))
                .thenReturn(Flux.just(stored()));

        as("DOCTOR").get().uri("/api/v1/notifications/mine?limit=10")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data").isArray()
                .jsonPath("$.data[0].id").isEqualTo("11111111-1111-1111-1111-111111111111")
                .jsonPath("$.data[0].severity").isEqualTo("WARNING")
                .jsonPath("$.data[0].status").isEqualTo("ACTIVE")
                .jsonPath("$.data[0].targetRoles[0]").isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("cualquier usuario puede reportar lo que acaba de hacer, y queda firmado con su token")
    void anyUserCanReportTheirOwnActivity() {
        when(createNotification.createOnBehalfOf(any(), any(), any())).thenAnswer(i -> Mono.just(i.getArgument(0)));

        as("CASHIER", "Geovani", "Sandoval Rosales").post().uri("/api/v1/notifications/activities")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"action":"CREATED","entity":"MEDICATION",
                         "entityId":"med-9","entityLabel":"Paracetamol 500mg"}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.actorName").isEqualTo("Geovani Sandoval Rosales")
                .jsonPath("$.data.actorRole").isEqualTo("CASHIER")
                .jsonPath("$.data.title").isEqualTo("Nuevo medicamento")
                .jsonPath("$.data.message")
                .isEqualTo("Geovani Sandoval Rosales registró el medicamento «Paracetamol 500mg».");
    }

    @Test
    @DisplayName("el cuerpo no puede elegir autor ni organización: eso lo pone el token")
    void theBodyCannotChooseTheActorOrTheOrganization() {
        when(createNotification.createOnBehalfOf(any(), any(), any())).thenAnswer(i -> Mono.just(i.getArgument(0)));

        as("CASHIER", "Geovani", "Sandoval Rosales").post().uri("/api/v1/notifications/activities")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"action":"CREATED","entity":"SPECIALTY","entityId":"esp-1","entityLabel":"Cardiología",
                         "actorName":"Otra Persona Distinta","actorRole":"SUPER_ADMIN",
                         "organizationId":"org-ajena","targetRoles":["SUPER_ADMIN"]}
                        """)
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.data.actorName").isEqualTo("Geovani Sandoval Rosales")
                .jsonPath("$.data.actorRole").isEqualTo("CASHIER")
                .jsonPath("$.data.organizationId").isEqualTo("org-1");
    }

    @Test
    @DisplayName("una acción o un registro que no existen se rechazan con 422")
    void unknownActionIsRejected() {
        as("CASHIER", "Geovani", "Sandoval Rosales").post().uri("/api/v1/notifications/activities")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"action":"BORRO_TODO","entity":"MEDICATION","entityLabel":"Paracetamol"}
                        """)
                .exchange()
                .expectStatus().isEqualTo(422);
    }

    @Test
    @DisplayName("SUPER_ADMIN recibe la bandeja vacía: no se le consulta ninguna notificación")
    void superAdminGetsAnEmptyInbox() {
        asSuperAdmin().get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data").isArray()
                .jsonPath("$.data.length()").isEqualTo(0);

        verifyNoInteractions(notificationRepository);
    }

    @Test
    @DisplayName("SUPER_ADMIN tampoco puede abrir una notificación suelta por su id")
    void superAdminCannotReadASingleNotification() {
        asSuperAdmin().get().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.success").isEqualTo(false)
                .jsonPath("$.data.code").isEqualTo("FORBIDDEN");

        verifyNoInteractions(notificationRepository);
    }

    @Test
    @DisplayName("SUPER_ADMIN tampoco puede marcar nada como leído")
    void superAdminCannotMarkAsRead() {
        asSuperAdmin().patch().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111/read")
                .exchange()
                .expectStatus().isForbidden();

        verifyNoInteractions(notificationRepository);
    }

    @Test
    @DisplayName("leer la bandeja revisa las fuentes con el token y la organización de quien lee")
    void readingTheInboxSweepsWithTheCallerIdentity() {
        when(notificationRepository.findActiveForRole(anyString(), any(), anyString(), anyInt()))
                .thenReturn(Flux.empty());

        as("DOCTOR").get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isOk();

        // La revisión queda pendiente y la ejecuta el reloj (o esta llamada, lo que llegue primero).
        schedulingConfig.sweepPendingReaders().block(Duration.ofSeconds(5));
        // La organización sale del token de quien lee, nunca de lo que pida el cliente.
        verify(sweepSources, timeout(3000)).sweepForReaderIfDue(
                argThat(reader -> "org-1".equals(reader.organizationId())));
    }

    @Test
    @DisplayName("si la revisión de las fuentes falla, la bandeja responde igual")
    void aFailingSweepDoesNotBreakTheInbox() {
        when(sweepSources.sweepForReaderIfDue(any())).thenReturn(Mono.error(new IllegalStateException("caída")));
        when(notificationRepository.findActiveForRole(anyString(), any(), anyString(), anyInt()))
                .thenReturn(Flux.just(stored()));

        as("DOCTOR").get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data[0].id").isEqualTo("11111111-1111-1111-1111-111111111111");
    }

    @Test
    @DisplayName("un usuario de una sola organización no ve el nombre: sería ruido")
    void regularUserDoesNotSeeTheOrganizationName() {
        when(notificationRepository.findActiveForRole(anyString(), any(), anyString(), anyInt()))
                .thenReturn(Flux.just(stored()));

        as("DOCTOR").get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data[0].title").isEqualTo("Stock bajo de medicamento");
    }

    @Test
    @DisplayName("/mine usa el límite por defecto cuando el front no lo envía")
    void mineUsesDefaultLimit() {
        when(notificationRepository.findActiveForRole(anyString(), any(), anyString(), anyInt()))
                .thenReturn(Flux.empty());

        as("DOCTOR").get().uri("/api/v1/notifications/mine")
                .exchange()
                .expectStatus().isOk();

        verify(notificationRepository).findActiveForRole(eq("DOCTOR"), eq(List.of("u-1")), eq("org-1"), eq(50));
    }

    @Test
    @DisplayName("el detalle viene envuelto en ApiResponse con success y data")
    void findByIdWrapsInApiResponse() {
        when(notificationRepository.findByIdScoped(anyString(), anyString())).thenReturn(Mono.just(stored()));

        as("DOCTOR").get().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.success").isEqualTo(true)
                .jsonPath("$.message").isEqualTo("Notificación encontrada")
                .jsonPath("$.data.id").isEqualTo("11111111-1111-1111-1111-111111111111")
                .jsonPath("$.timestamp").exists();
    }

    @Test
    @DisplayName("una notificación inexistente responde 404 con ErrorResponse y sin revelar el id")
    void findByIdNotFound() {
        when(notificationRepository.findByIdScoped(anyString(), anyString())).thenReturn(Mono.empty());

        as("DOCTOR").get().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isNotFound()
                .expectBody()
                .jsonPath("$.success").isEqualTo(false)
                .jsonPath("$.data.code").isEqualTo("NOT_FOUND")
                .jsonPath("$.data.message").isEqualTo("La notificación solicitada no existe");
    }

    @Test
    @DisplayName("la campana cuenta las no leídas y 'marcar todas' las deja leídas en una sola petición")
    void unreadCountAndMarkAllRead() {
        when(notificationRepository.findActiveForRole(any(), any(), eq("org-1"), anyInt()))
                .thenReturn(Flux.just(stored()));
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        as("DOCTOR").get().uri("/api/v1/notifications/mine/unread-count")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.count").isEqualTo(1);

        as("DOCTOR").patch().uri("/api/v1/notifications/mine/read")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.count").isEqualTo(1);

        org.mockito.ArgumentCaptor<Notification> captor = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).persist(captor.capture());
        assertThat(captor.getValue().getReadBy()).containsOnlyKeys("u-1");
    }

    @Test
    @DisplayName("marcar como leída pasa el usuario del token, no uno del cliente")
    void markReadUsesTokenSubject() {
        when(notificationRepository.findByIdScoped("11111111-1111-1111-1111-111111111111", "org-1"))
                .thenReturn(Mono.just(stored()));
        when(notificationRepository.persist(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        as("DOCTOR").patch().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111/read")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.success").isEqualTo(true);

        org.mockito.ArgumentCaptor<Notification> captor = org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).persist(captor.capture());
        assertThat(captor.getValue().getReadBy()).containsOnlyKeys("u-1");
    }

    @Test
    @DisplayName("un ADMIN crea una notificación manual y recibe 201")
    void adminCreatesNotification() {
        when(createNotification.createOnBehalfOf(any(), any(), any())).thenReturn(Mono.just(stored()));

        as("ADMIN").post().uri("/api/v1/notifications")
                .header("Idempotency-Key", "aviso-manual-0001")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "type", "MANUAL",
                        "title", "Aviso",
                        "message", "Mensaje de prueba",
                        "severity", "INFO",
                        "sourceService", "ms-notifications",
                        "targetRoles", List.of("ADMIN")))
                .exchange()
                .expectStatus().isCreated()
                .expectBody()
                .jsonPath("$.success").isEqualTo(true)
                .jsonPath("$.message").isEqualTo("Notificación creada exitosamente");
    }

    @Test
    @DisplayName("la organización de una notificación creada sale del token, no del cuerpo")
    void createIgnoresClientOrganization() {
        when(createNotification.createOnBehalfOf(any(), any(), any())).thenReturn(Mono.just(stored()));

        as("ADMIN").post().uri("/api/v1/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "type", "MANUAL",
                        "title", "Aviso",
                        "message", "Mensaje de prueba",
                        "sourceService", "ms-notifications",
                        "organizationId", "org-ajena",
                        "referenceId", "aviso-del-cuerpo",
                        "targetRoles", List.of("ADMIN")))
                .exchange()
                .expectStatus().isCreated();

        org.mockito.ArgumentCaptor<Notification> captor =
                org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(createNotification).createOnBehalfOf(captor.capture(), any(), eq(AuditEvent.Action.NOTIFICATION_CREATE));
        assertThat(captor.getValue().getOrganizationId()).isEqualTo("org-1");
        assertThat(captor.getValue().getReferenceId()).isEqualTo("aviso-del-cuerpo");
    }

    @Test
    @DisplayName("sin referenceId, el encabezado Idempotency-Key se guarda como referencia del alta")
    void idempotencyKeyBecomesReference() {
        when(createNotification.createOnBehalfOf(any(), any(), any())).thenReturn(Mono.just(stored()));

        as("ADMIN").post().uri("/api/v1/notifications")
                .header("Idempotency-Key", "2f6c1a0e-aviso")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(manualBodyWithoutReference())
                .exchange()
                .expectStatus().isCreated();

        org.mockito.ArgumentCaptor<Notification> captor =
                org.mockito.ArgumentCaptor.forClass(Notification.class);
        verify(createNotification).createOnBehalfOf(captor.capture(), any(), any());
        assertThat(captor.getValue().getReferenceId()).isEqualTo("2f6c1a0e-aviso");
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "Idempotency-Key=\"{0}\" -> 422")
    @DisplayName("un alta manual sin clave de idempotencia válida responde 422 y no crea nada")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "corta", "con espacios no", "x';drop--"})
    void createWithoutValidIdempotencyKeyIs422(String key) {
        var request = as("ADMIN").post().uri("/api/v1/notifications");
        if (!key.isEmpty()) {
            request = request.header("Idempotency-Key", key);
        }
        request.contentType(MediaType.APPLICATION_JSON)
                .bodyValue(manualBodyWithoutReference())
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.success").isEqualTo(false);

        verify(createNotification, org.mockito.Mockito.never()).createOnBehalfOf(any(), any(), any());
    }

    private static Map<String, Object> manualBodyWithoutReference() {
        return Map.of(
                "type", "MANUAL",
                "title", "Aviso",
                "message", "Mensaje de prueba",
                "sourceService", "ms-notifications",
                "targetRoles", List.of("ADMIN"));
    }

    @Test
    @DisplayName("un cuerpo inválido responde 422 con el detalle por campo")
    void invalidBodyReturns422() {
        as("ADMIN").post().uri("/api/v1/notifications")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                        "type", "MANUAL",
                        "title", "Aviso",
                        "message", "Mensaje",
                        "severity", "URGENTE",
                        "sourceService", "ms-notifications",
                        "targetRoles", List.of("ADMIN")))
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.success").isEqualTo(false)
                .jsonPath("$.data[0].field").isEqualTo("severidad");
    }

    @Test
    @DisplayName("un ADMIN desactiva una notificación")
    void adminDeactivates() {
        when(deactivateNotification.deactivate(anyString(), any())).thenReturn(Mono.just(stored()));

        as("ADMIN").patch().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111/status")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("status", "INACTIVE"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.message").isEqualTo("Notificación desactivada exitosamente");
    }

    @Test
    @DisplayName("un DOCTOR no puede desactivar notificaciones")
    void doctorCannotDeactivate() {
        as("DOCTOR").patch().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111/status")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("status", "INACTIVE"))
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("una operación no declarada queda denegada por defecto aunque el rol sea ADMIN")
    void undeclaredOperationIsDeniedByDefault() {
        as("ADMIN").delete().uri("/api/v1/notifications/11111111-1111-1111-1111-111111111111")
                .exchange()
                .expectStatus().isForbidden();
    }

    // ── Formato del id (STD-075) ───────────────────────────────────────────

    @Test
    @DisplayName("leer, marcar o desactivar con un id que no es UUID responde 422 sin llegar al caso de uso")
    void malformedIdsAreRejectedAtTheAdapter() {
        as("DOCTOR").get().uri("/api/v1/notifications/no-es-uuid")
                .exchange()
                .expectStatus().isEqualTo(422)
                .expectBody()
                .jsonPath("$.data[0].field").isEqualTo("id")
                .jsonPath("$.data[0].message").isEqualTo("El id no tiene un formato válido");
        as("DOCTOR").patch().uri("/api/v1/notifications/1%27%20OR%201=1/read")
                .exchange()
                .expectStatus().isEqualTo(422);
        as("ADMIN").patch().uri("/api/v1/notifications/123/status")
                .contentType(MediaType.APPLICATION_JSON).bodyValue(Map.of("status", "INACTIVE"))
                .exchange()
                .expectStatus().isEqualTo(422);

        verifyNoInteractions(notificationRepository, deactivateNotification);
    }

    // ── Correo de bienvenida ────────────────────────────────────────────────

    private static final String VALID_SIGN_UP = """
            {"email":"ana@correo.com","fullName":"Ana Quispe Flores",
             "username":"aquispe"}
            """;

    @Test
    @DisplayName("quien crea usuarios puede mandar el correo de bienvenida")
    void welcomeEmailIsSentByAdmin() {
        when(sendWelcomeEmail.send(any(), any())).thenReturn(Mono.just(true));

        as("ADMIN").post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(VALID_SIGN_UP)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.sent").isEqualTo(true)
                .jsonPath("$.data.recipient").isEqualTo("ana@correo.com");

        // La organización y el actor auditado salen del token de quien crea al usuario.
        verify(sendWelcomeEmail).send(argThat(invitation -> "aquispe".equals(invitation.username())),
                argThat(actor -> "org-1".equals(actor.organizationId())));
    }

    @Test
    @DisplayName("el contrato no tiene contraseña: un campo extra de un front anterior no llega al caso de uso (SEC-002)")
    void welcomeEmailNeverReceivesPasswords() {
        when(sendWelcomeEmail.send(any(), any())).thenReturn(Mono.just(true));

        as("ADMIN").post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"email":"ana@correo.com","fullName":"Ana Quispe Flores",
                         "username":"aquispe","password":"CHANGE_ME"}
                        """)
                .exchange()
                .expectStatus().isOk();

        assertThat(Arrays.stream(UserInvitation.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("email", "fullName", "username");
    }

    @Test
    @DisplayName("un doctor no puede mandar correos desde la cuenta del proyecto")
    void welcomeEmailIsForbiddenForOtherRoles() {
        as("DOCTOR").post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(VALID_SIGN_UP)
                .exchange()
                .expectStatus().isForbidden();
    }

    @Test
    @DisplayName("un correo mal escrito se rechaza antes de intentar enviarlo")
    void welcomeEmailValidatesTheAddress() {
        as("ADMIN").post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {"email":"no-es-un-correo","fullName":"Ana","username":"a"}
                        """)
                .exchange()
                .expectStatus().isEqualTo(422);
    }

    @Test
    @DisplayName("sin servidor de correo la respuesta es 200 y lo dice: el usuario ya quedó creado")
    void welcomeEmailWithoutSmtpIsNotAnError() {
        when(sendWelcomeEmail.send(any(), any())).thenReturn(Mono.just(false));

        as("ADMIN").post().uri("/api/v1/notifications/welcome")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(VALID_SIGN_UP)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.data.sent").isEqualTo(false)
                .jsonPath("$.message").isEqualTo("Usuario creado, pero no hay servidor de correo configurado");
    }
}

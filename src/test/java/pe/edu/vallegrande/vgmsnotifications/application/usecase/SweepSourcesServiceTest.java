package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import pe.edu.vallegrande.vgmsnotifications.domain.exception.SourceSweepException;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import pe.edu.vallegrande.vgmsnotifications.domain.model.AppointmentSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.model.ExternalItem;
import pe.edu.vallegrande.vgmsnotifications.domain.model.MedicationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.RegisterSourceNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AppointmentsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.ConsultationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.MedicationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.TherapiesClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.NotificationType;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SweepSourcesServiceTest {

    private static final String MEDICATIONS = SourceService.MEDICATIONS.getCode();

    /** Organización de los tests: las fuentes con tenant se revisan de una en una. */
    private static final String ORGANIZATION = "org-caritas";

    @Mock
    private MedicationsClientPort medicationsClient;
    @Mock
    private TherapiesClientPort therapiesClient;
    @Mock
    private ConsultationsClientPort consultationsClient;
    @Mock
    private AppointmentsClientPort appointmentsClient;
    @Mock
    private NotificationRepositoryPort notificationRepository;
    @Mock
    private RegisterSourceNotificationUseCase registerSourceNotification;

    private SweepSourcesService service;

    private SweepSourcesService serviceWithMinInterval(Duration onDemandMinInterval) {
        SweepSettings settings = new SweepSettings(Duration.ofMinutes(5), onDemandMinInterval, 30);
        return new SweepSourcesService(
                List.of(new MedicationSweepService(medicationsClient, notificationRepository, settings),
                        new TherapySweepService(therapiesClient, settings),
                        new ConsultationSweepService(consultationsClient, settings)),
                new AppointmentSweepService(appointmentsClient, settings),
                registerSourceNotification, settings);
    }

    @BeforeEach
    void setUp() {
        service = serviceWithMinInterval(Duration.ofMinutes(1));

        // Por defecto: ninguna fuente devuelve nada.
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.empty());
        when(therapiesClient.fetchAll(anyString())).thenReturn(Flux.empty());
        when(consultationsClient.fetchAll(anyString())).thenReturn(Flux.empty());
        when(appointmentsClient.fetchAll()).thenReturn(Flux.empty());
        when(registerSourceNotification.createIfNotDuplicate(any())).thenReturn(Mono.empty());
        when(notificationRepository.deactivateByTypeAndReference(anyString(), anyString(), any()))
                .thenReturn(Mono.empty());
    }

    private static RequestIdentity reader(String organizationId) {
        return new RequestIdentity("user-1", List.of("user-1"), List.of("ADMIN"), organizationId,
                "Lucía Torres", "ADMIN");
    }

    private void sweepOrganization() {
        service.sweepForReaderIfDue(reader(ORGANIZATION)).block();
    }

    private MedicationSnapshot medication(Integer stock, Integer minStock, String expiration) {
        return MedicationSnapshot.builder()
                .id("med-1")
                .name("Paracetamol")
                .batchNumber("L-1")
                .stock(stock)
                .minStock(minStock)
                .expirationDate(SourceDate.parseDate(expiration))
                .build();
    }

    private List<Notification> created() {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(registerSourceNotification, atLeastOnce()).createIfNotDuplicate(captor.capture());
        return captor.getAllValues();
    }

    private Notification createdOfType(NotificationType type) {
        return created().stream()
                .filter(notification -> type.getCode().equals(notification.getType()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No se generó una notificación " + type));
    }

    private static String inDays(long days) {
        return LocalDate.now(Constants.SYSTEM_ZONE).plusDays(days).format(DateTimeFormatter.ISO_DATE);
    }

    /** Mismo reloj que usa el servicio: fabricar los items con la hora local los dejaría fuera de la ventana. */
    private static LocalDateTime now() {
        return LocalDateTime.now(Constants.SYSTEM_ZONE);
    }

    // ── Medicamentos ───────────────────────────────────────────────────────

    @Test
    @DisplayName("stock por debajo del mínimo genera alerta WARNING para la audiencia de inventario")
    void lowStockRaisesWarning() {
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.just(medication(2, 5, null)));

        sweepOrganization();

        Notification alert = createdOfType(NotificationType.LOW_STOCK);
        assertThat(alert.getSeverity()).isEqualTo(Severity.WARNING);
        assertThat(alert.getTargetRoles()).containsExactly("ADMIN", "BUYER");
        assertThat(alert.getMessage()).contains("Paracetamol").contains("2").contains("5");
        assertThat(alert.getSourceService()).isEqualTo(MEDICATIONS);
    }

    @Test
    @DisplayName("sin mínimo informado, se asume 10 unidades")
    void lowStockWithoutMinimumAssumesTen() {
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.just(medication(7, null, null)));

        sweepOrganization();

        assertThat(createdOfType(NotificationType.LOW_STOCK).getMessage()).contains("mínimo 10");
    }

    @Test
    @DisplayName("stock por encima del mínimo apaga la alerta de stock bajo en vez de crearla")
    void healthyStockDeactivatesAlert() {
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.just(medication(50, 5, null)));

        sweepOrganization();

        verify(notificationRepository).deactivateByTypeAndReference(eq(NotificationType.LOW_STOCK.getCode()), eq("med-1"), any());
        verify(registerSourceNotification, never()).createIfNotDuplicate(any());
    }

    @Test
    @DisplayName("un medicamento por vencer dentro de la ventana genera WARNING")
    void expiringSoonRaisesWarning() {
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.just(medication(50, 5, inDays(10))));

        sweepOrganization();

        Notification warning = createdOfType(NotificationType.EXPIRING_SOON);
        assertThat(warning.getSeverity()).isEqualTo(Severity.WARNING);
        assertThat(warning.getTitle()).isEqualTo("Medicamento por vencer");
        assertThat(warning.getMessage()).contains("vence el").contains("lote L-1");
    }

    @Test
    @DisplayName("un medicamento ya vencido genera CRITICAL")
    void expiredRaisesCritical() {
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.just(medication(50, 5, inDays(-3))));

        sweepOrganization();

        Notification warning = createdOfType(NotificationType.EXPIRING_SOON);
        assertThat(warning.getSeverity()).isEqualTo(Severity.CRITICAL);
        assertThat(warning.getTitle()).isEqualTo("Medicamento vencido");
        assertThat(warning.getMessage()).contains("venció el");
    }

    @Test
    @DisplayName("un vencimiento lejano o ilegible no genera aviso: apaga el existente")
    void farOrUnreadableExpirationDeactivates() {
        when(medicationsClient.fetchAll(anyString()))
                .thenReturn(Flux.just(medication(50, 5, inDays(200)), medication(50, 5, "31/12/2026")));

        sweepOrganization();

        verify(notificationRepository, atLeastOnce())
                .deactivateByTypeAndReference(eq(NotificationType.EXPIRING_SOON.getCode()), eq("med-1"), any());
        verify(registerSourceNotification, never()).createIfNotDuplicate(any());
    }

    // ── Terapias y consultas ─────────────────────────────────────────────────

    @Test
    @DisplayName("una consulta nueva avisa a la audiencia clínica (ADMIN, DOCTOR y CASHIER)")
    void recentConsultationNotifiesClinicalAudience() {
        when(consultationsClient.fetchAll(anyString())).thenReturn(Flux.just(ExternalItem.builder()
                .id("con-1").label("Ana Pérez · Dr. Ruiz").createdAt(now().minusMinutes(2)).build()));

        sweepOrganization();

        assertThat(createdOfType(NotificationType.NEW_CONSULTATION).getTargetRoles())
                .containsExactly("ADMIN", "DOCTOR", "CASHIER");
    }

    @Test
    @DisplayName("una terapia nueva avisa a la audiencia de catálogo (ADMIN y DOCTOR)")
    void recentTherapyNotifiesCatalogAudience() {
        when(therapiesClient.fetchAll(anyString())).thenReturn(Flux.just(ExternalItem.builder()
                .id("ter-1").label("Ana Pérez · Dr. Ruiz").createdAt(now().minusMinutes(2)).build()));

        sweepOrganization();

        assertThat(createdOfType(NotificationType.NEW_THERAPY).getTargetRoles()).containsExactly("ADMIN", "DOCTOR");
    }

    @Test
    @DisplayName("un registro antiguo no cuenta como novedad")
    void oldItemIsIgnored() {
        when(therapiesClient.fetchAll(anyString())).thenReturn(Flux.just(ExternalItem.builder()
                .id("ter-1").label("Fisioterapia").createdAt(now().minusDays(1)).build()));

        sweepOrganization();

        verify(registerSourceNotification, never()).createIfNotDuplicate(any());
    }

    @Test
    @DisplayName("la organización que informa la fuente manda sobre la que se está revisando")
    void sourceOrganizationWins() {
        when(therapiesClient.fetchAll(anyString())).thenReturn(Flux.just(ExternalItem.builder()
                .id("ter-1").label("Fisioterapia").organizationId("org-propia")
                .createdAt(now().minusMinutes(1)).build()));

        sweepOrganization();

        assertThat(createdOfType(NotificationType.NEW_THERAPY).getOrganizationId()).isEqualTo("org-propia");
    }

    @Test
    @DisplayName("si la fuente no informa organización, la novedad es de la organización revisada")
    void itemWithoutOrganizationBelongsToTheSweptOne() {
        when(therapiesClient.fetchAll(anyString())).thenReturn(Flux.just(ExternalItem.builder()
                .id("ter-1").label("Fisioterapia").createdAt(now().minusMinutes(1)).build()));

        sweepOrganization();

        assertThat(createdOfType(NotificationType.NEW_THERAPY).getOrganizationId()).isEqualTo(ORGANIZATION);
    }

    @Test
    @DisplayName("si una fuente falla, la revisión sigue con las demás y al final informa el error")
    void oneFailingSourceDoesNotStopTheRest() {
        when(medicationsClient.fetchAll(anyString())).thenReturn(Flux.error(new IllegalStateException("gateway caído")));
        when(therapiesClient.fetchAll(anyString())).thenReturn(Flux.just(ExternalItem.builder()
                .id("ter-1").label("Fisioterapia").createdAt(now().minusMinutes(1)).build()));

        StepVerifier.create(service.sweepForReaderIfDue(reader(ORGANIZATION)))
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(SourceSweepException.class)
                        .hasMessageNotContaining("gateway caído")
                        .extracting(failure -> ((SourceSweepException) failure).getSource())
                        .isEqualTo("medicamentos"))
                .verify();

        verify(registerSourceNotification).createIfNotDuplicate(any());
        verify(consultationsClient).fetchAll(ORGANIZATION);
    }

    @Test
    @DisplayName("la revisión consulta las fuentes con la organización de quien lee, y no las citas")
    void everySourceIsAskedForTheReaderOrganization() {
        service.sweepForReaderIfDue(reader("org-pide")).block();

        verify(medicationsClient).fetchAll("org-pide");
        verify(therapiesClient).fetchAll("org-pide");
        verify(consultationsClient).fetchAll("org-pide");
        verify(appointmentsClient, never()).fetchAll();
    }

    // ── Límite por organización ────────────────────────────────────────────

    @Test
    @DisplayName("varias lecturas seguidas no repiten la revisión: el front pregunta cada 30s")
    void repeatedReadsDoNotRepeatTheSweep() {
        sweepOrganization();
        sweepOrganization();
        service.sweepForReaderIfDue(reader(ORGANIZATION)).block();

        verify(medicationsClient, times(1)).fetchAll(ORGANIZATION);
    }

    @Test
    @DisplayName("el límite es por organización: una no frena a la otra")
    void theLimitIsPerOrganization() {
        service.sweepForReaderIfDue(reader("org-1")).block();
        service.sweepForReaderIfDue(reader("org-2")).block();

        verify(medicationsClient).fetchAll("org-1");
        verify(medicationsClient).fetchAll("org-2");
    }

    @Test
    @DisplayName("pasado el intervalo vuelve a revisar")
    void sweepsAgainAfterTheInterval() throws InterruptedException {
        service = serviceWithMinInterval(Duration.ofMillis(50));

        sweepOrganization();
        Thread.sleep(80);
        sweepOrganization();

        verify(medicationsClient, times(2)).fetchAll(ORGANIZATION);
    }

    @Test
    @DisplayName("SUPER_ADMIN no dispara revisiones: no recibe notificaciones")
    void superAdminDoesNotSweep() {
        RequestIdentity superAdmin = new RequestIdentity("root", List.of("root"), List.of(), "org-1",
                "Root", Constants.ROLE_SUPER_ADMIN);

        service.sweepForReaderIfDue(superAdmin).block();

        verify(medicationsClient, never()).fetchAll(anyString());
    }

    @Test
    @DisplayName("sin organización a la que acotar no se revisa nada")
    void withoutOrganizationThereIsNoSweep() {
        service.sweepForReaderIfDue(reader(null)).block();
        service.sweepForReaderIfDue(reader("  ")).block();

        verify(medicationsClient, never()).fetchAll(anyString());
    }

    // ── Citas: dirigidas al doctor asignado ─────────────────────────────────

    private AppointmentSnapshot appointment(String doctorId) {
        return AppointmentSnapshot.builder()
                .id("cita-1")
                .appointmentCode("CIT-ABC12345")
                .organizationId("org-y")
                .doctorId(doctorId)
                .specialtyId("area-odontologia")
                .specialtyName("Odontología")
                .patientName("Ana Pérez")
                .appointmentDate(LocalDate.parse("2026-10-16"))
                .appointmentTime(LocalTime.parse("16:00"))
                .status("PENDIENTE")
                .createdAt(now().minusMinutes(1))
                .build();
    }

    @Test
    @DisplayName("una cita nueva se dirige al doctor asignado, no al rol DOCTOR")
    void recentAppointmentTargetsAssignedDoctor() {
        when(appointmentsClient.fetchAll()).thenReturn(Flux.just(appointment("doc-odonto-1")));

        service.sweepAppointments().block();

        Notification warning = createdOfType(NotificationType.NEW_APPOINTMENT);
        assertThat(warning.getTargetUserId()).isEqualTo("doc-odonto-1");
        assertThat(warning.getTargetRoles()).containsExactly("ADMIN", "CASHIER");
        assertThat(warning.getOrganizationId()).isEqualTo("org-y");
    }

    @Test
    @DisplayName("el mensaje de la cita lleva paciente, especialidad y horario")
    void appointmentMessageCarriesContext() {
        when(appointmentsClient.fetchAll()).thenReturn(Flux.just(appointment("doc-odonto-1")));

        service.sweepAppointments().block();

        assertThat(createdOfType(NotificationType.NEW_APPOINTMENT).getMessage())
                .contains("Ana Pérez")
                .contains("Odontología")
                .contains("2026-10-16 16:00")
                .contains("CIT-ABC12345");
    }

    @Test
    @DisplayName("una cita sin doctor asignado cae a la audiencia clínica")
    void appointmentWithoutDoctorFallsBackToClinicalAudience() {
        when(appointmentsClient.fetchAll()).thenReturn(Flux.just(appointment(null)));

        service.sweepAppointments().block();

        Notification warning = createdOfType(NotificationType.NEW_APPOINTMENT);
        assertThat(warning.getTargetUserId()).isNull();
        assertThat(warning.getTargetRoles()).containsExactly("ADMIN", "DOCTOR", "CASHIER");
    }

    @Test
    @DisplayName("una cita sin organización no se notifica: se vería desde todas")
    void appointmentWithoutOrganizationIsSkipped() {
        AppointmentSnapshot withoutTenant = appointment("doc-1").toBuilder().organizationId(null).build();
        when(appointmentsClient.fetchAll()).thenReturn(Flux.just(withoutTenant));

        service.sweepAppointments().block();

        verify(registerSourceNotification, never()).createIfNotDuplicate(any());
    }

    @Test
    @DisplayName("una cita antigua se ignora")
    void oldAppointmentIsIgnored() {
        AppointmentSnapshot old = appointment("doc-odonto-1").toBuilder().createdAt(now().minusDays(2)).build();
        when(appointmentsClient.fetchAll()).thenReturn(Flux.just(old));

        service.sweepAppointments().block();

        verify(registerSourceNotification, never()).createIfNotDuplicate(any());
    }

    @Test
    @DisplayName("el reloj solo revisa las citas, no las fuentes con tenant")
    void theClockOnlyPollsAppointments() {
        service.sweepAppointments().block();

        verify(appointmentsClient).fetchAll();
        verify(medicationsClient, never()).fetchAll(anyString());
        verify(therapiesClient, never()).fetchAll(anyString());
        verify(consultationsClient, never()).fetchAll(anyString());
    }

    @Test
    @DisplayName("si ms-appointments falla, el error llega al reloj traducido y sin el detalle técnico")
    void failingAppointmentsReachTheClock() {
        when(appointmentsClient.fetchAll()).thenReturn(Flux.error(new IllegalStateException("caído")));

        StepVerifier.create(service.sweepAppointments())
                .expectErrorSatisfies(error -> assertThat(error)
                        .isInstanceOf(SourceSweepException.class)
                        .hasNoCause()
                        .hasMessageContaining("citas"))
                .verify();
    }
}

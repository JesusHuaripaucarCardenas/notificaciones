package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.MedicationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SourceSweepUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.MedicationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.NotificationRepositoryPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.NotificationType;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.LocalDate;

/**
 * Medicamentos: stock bajo y lotes por vencer o vencidos. Cuando la condición
 * ya no se cumple (se repuso el stock, se retiró el lote) apaga el aviso
 * activo en lugar de dejarlo colgado.
 */
@Service
@Order(1)
@RequiredArgsConstructor
public class MedicationSweepService implements SourceSweepUseCase {

    private final MedicationsClientPort medicationsClient;
    private final NotificationRepositoryPort notificationRepository;
    private final SweepSettings settings;

    @Override
    public String sourceName() {
        return "medicamentos";
    }

    @Override
    public Flux<Notification> detect(String organizationId) {
        return medicationsClient.fetchAll(organizationId)
                .flatMap(medication -> Flux.merge(
                        checkLowStock(medication, organizationId),
                        checkExpiration(medication, organizationId)));
    }

    private Mono<Notification> checkLowStock(MedicationSnapshot medication, String organizationId) {
        String organization = Notification.organizationOf(medication.getOrganizationId(), organizationId);
        if (!medication.isLowStock()) {
            return notificationRepository.deactivateByTypeAndReference(
                            NotificationType.LOW_STOCK.getCode(), medication.getId(), organization)
                    .then(Mono.empty());
        }
        int min = medication.getMinStock() != null && medication.getMinStock() > 0
                ? medication.getMinStock()
                : MedicationSnapshot.DEFAULT_MIN_STOCK;
        return Mono.just(Notification.create()
                .type(NotificationType.LOW_STOCK.getCode())
                .title("Stock bajo de medicamento")
                .message("\"" + medication.displayName() + "\" tiene " + medication.getStock()
                        + " unidades (mínimo " + min + ").")
                .severity(Severity.WARNING)
                .sourceService(SourceService.MEDICATIONS.getCode())
                .organizationId(organization)
                .referenceId(medication.getId())
                .targetRoles(Constants.INVENTORY_AUDIENCE)
                .build());
    }

    private Mono<Notification> checkExpiration(MedicationSnapshot medication, String organizationId) {
        String organization = Notification.organizationOf(medication.getOrganizationId(), organizationId);
        LocalDate expiration = medication.getExpirationDate();
        LocalDate today = LocalDate.now(Constants.SYSTEM_ZONE);
        boolean alreadyExpired = expiration != null && expiration.isBefore(today);
        boolean expiringSoon = expiration != null && !alreadyExpired
                && expiration.isBefore(today.plusDays(settings.expirationWarningDays() + 1L));
        if (!expiringSoon && !alreadyExpired) {
            return notificationRepository.deactivateByTypeAndReference(
                            NotificationType.EXPIRING_SOON.getCode(), medication.getId(), organization)
                    .then(Mono.empty());
        }
        String batch = medication.getBatchNumber() != null ? " (lote " + medication.getBatchNumber() + ")" : "";
        return Mono.just(Notification.create()
                .type(NotificationType.EXPIRING_SOON.getCode())
                .title(alreadyExpired ? "Medicamento vencido" : "Medicamento por vencer")
                .message("\"" + medication.displayName() + "\"" + batch
                        + (alreadyExpired ? " venció el " : " vence el ") + expiration + ".")
                .severity(alreadyExpired ? Severity.CRITICAL : Severity.WARNING)
                .sourceService(SourceService.MEDICATIONS.getCode())
                .organizationId(organization)
                .referenceId(medication.getId())
                .targetRoles(Constants.INVENTORY_AUDIENCE)
                .build());
    }
}

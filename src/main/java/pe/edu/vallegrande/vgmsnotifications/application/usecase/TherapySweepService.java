package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SourceSweepUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.TherapiesClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.NotificationType;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import reactor.core.publisher.Flux;

/** Terapias nuevas de la organización, para quienes administran el catálogo. */
@Service
@Order(2)
@RequiredArgsConstructor
public class TherapySweepService implements SourceSweepUseCase {

    private final TherapiesClientPort therapiesClient;
    private final SweepSettings settings;

    @Override
    public String sourceName() {
        return "terapias";
    }

    @Override
    public Flux<Notification> detect(String organizationId) {
        return therapiesClient.fetchAll(organizationId)
                .filter(item -> settings.isRecent(item.getCreatedAt()))
                .map(item -> item.toNewItemNotification(organizationId, NotificationType.NEW_THERAPY,
                        "Nueva terapia registrada", SourceService.THERAPIES, Constants.CATALOG_AUDIENCE));
    }
}

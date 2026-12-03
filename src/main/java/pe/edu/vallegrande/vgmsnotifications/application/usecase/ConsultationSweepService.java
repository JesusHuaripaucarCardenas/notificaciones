package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.RequiredArgsConstructor;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SourceSweepUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.ConsultationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.NotificationType;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SweepSettings;
import reactor.core.publisher.Flux;

/** Consultas nuevas de la organización, para el personal clínico. */
@Service
@Order(3)
@RequiredArgsConstructor
public class ConsultationSweepService implements SourceSweepUseCase {

    private final ConsultationsClientPort consultationsClient;
    private final SweepSettings settings;

    @Override
    public String sourceName() {
        return "consultas";
    }

    @Override
    public Flux<Notification> detect(String organizationId) {
        return consultationsClient.fetchAll(organizationId)
                .filter(item -> settings.isRecent(item.getCreatedAt()))
                .map(item -> item.toNewItemNotification(organizationId, NotificationType.NEW_CONSULTATION,
                        "Nueva consulta registrada", SourceService.CONSULTATIONS, Constants.CLINICAL_AUDIENCE));
    }
}

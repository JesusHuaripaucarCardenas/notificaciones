package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.appointments;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsnotifications.domain.model.AppointmentSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.AppointmentsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.config.SourcePage;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.appointments.mapper.AppointmentClientMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import reactor.core.publisher.Flux;

import java.net.URI;

/**
 * Consulta las citas médicas publicadas por ms-appointments, con la cuenta de
 * servicio del microservicio (el WebClient por defecto adjunta su token).
 */
@Component
public class AppointmentsClientAdapter implements AppointmentsClientPort {

    private final WebClient webClient;
    private final URI appointmentsUrl;
    private final AppointmentClientMapper appointmentMapper;

    public AppointmentsClientAdapter(WebClient.Builder builder,
                                     @Value("${services.appointments.url}") String appointmentsUrl,
                                     AppointmentClientMapper appointmentMapper) {
        this.webClient = builder.build();
        this.appointmentsUrl = SourcePage.firstPageOf(appointmentsUrl);
        this.appointmentMapper = appointmentMapper;
    }

    @Override
    public Flux<AppointmentSnapshot> fetchAll() {
        return webClient.get()
                .uri(appointmentsUrl)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .flatMapIterable(appointmentMapper::toSnapshots)
                .onErrorMap(error -> !(error instanceof ExternalServiceException),
                        error -> new ExternalServiceException(SourceService.APPOINTMENTS.getCode(), error));
    }
}

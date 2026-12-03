package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsnotifications.domain.model.MedicationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.MedicationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications.mapper.MedicationClientMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.CallerToken;
import reactor.core.publisher.Flux;

/**
 * Consulta el inventario de medicamentos con el token de quien lee su bandeja
 * (ver {@link CallerToken}). Sin token en el contexto no se consulta nada.
 */
@Component
public class MedicationsClientAdapter implements MedicationsClientPort {

    private final WebClient webClient;
    private final String medicationsUrl;
    private final MedicationClientMapper medicationMapper;

    public MedicationsClientAdapter(@Qualifier("plainWebClientBuilder") WebClient.Builder builder,
                                    @Value("${services.medications.url}") String medicationsUrl,
                                    MedicationClientMapper medicationMapper) {
        this.webClient = builder.build();
        this.medicationsUrl = medicationsUrl;
        this.medicationMapper = medicationMapper;
    }

    @Override
    public Flux<MedicationSnapshot> fetchAll(String organizationId) {
        return CallerToken.current().flatMapMany(token -> webClient.get()
                .uri(medicationsUrl)
                .headers(headers -> {
                    headers.setBearerAuth(token);
                    if (organizationId != null && !organizationId.isBlank()) {
                        headers.set(Constants.HEADER_ORGANIZATION_ID, organizationId);
                    }
                })
                .retrieve()
                .bodyToMono(JsonNode.class)
                .flatMapIterable(medicationMapper::toSnapshots)
                .onErrorMap(error -> !(error instanceof ExternalServiceException),
                        error -> new ExternalServiceException(SourceService.MEDICATIONS.getCode(), error)));
    }
}

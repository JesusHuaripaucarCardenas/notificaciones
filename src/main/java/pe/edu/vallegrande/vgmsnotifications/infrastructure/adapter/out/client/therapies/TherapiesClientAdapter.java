package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.therapies;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsnotifications.domain.model.ExternalItem;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.TherapiesClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.config.SourcePage;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.therapies.mapper.TherapyClientMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.CallerToken;
import reactor.core.publisher.Flux;

import java.net.URI;

/**
 * Consulta el servicio de terapias con el token de quien lee su bandeja (ver
 * {@link CallerToken}): la fuente acota lo que devuelve al {@code organizationId}
 * de ese token. Sin token en el contexto no se consulta nada.
 */
@Component
public class TherapiesClientAdapter implements TherapiesClientPort {

    private final WebClient webClient;
    private final URI url;
    private final TherapyClientMapper mapper;

    public TherapiesClientAdapter(@Qualifier("plainWebClientBuilder") WebClient.Builder builder,
                                  @Value("${services.therapies.url}") String url,
                                  TherapyClientMapper mapper) {
        this.webClient = builder.build();
        this.url = SourcePage.firstPageOf(url);
        this.mapper = mapper;
    }

    @Override
    public Flux<ExternalItem> fetchAll(String organizationId) {
        return CallerToken.current().flatMapMany(token -> webClient.get()
                .uri(url)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .bodyToMono(JsonNode.class)
                .flatMapIterable(mapper::toItems)
                .onErrorMap(error -> !(error instanceof ExternalServiceException),
                        error -> new ExternalServiceException(SourceService.THERAPIES.getCode(), error)));
    }
}

package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import pe.edu.vallegrande.vgmsnotifications.domain.model.UserAccountSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.UsersClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users.mapper.UserAccountClientMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.CallerToken;
import reactor.core.publisher.Flux;

/**
 * Consulta las cuentas de vg-ms-users con el token de quien pide el correo
 * (ver {@link CallerToken}), así vg-ms-users aplica su propio alcance por
 * organización. Sin token en el contexto no se consulta nada.
 */
@Component
public class UsersClientAdapter implements UsersClientPort {

    static final String SERVICE = "ms-users";

    private final WebClient webClient;
    private final String usersUrl;
    private final UserAccountClientMapper mapper;

    public UsersClientAdapter(@Qualifier("plainWebClientBuilder") WebClient.Builder builder,
                              @Value("${services.users.url}") String usersUrl,
                              UserAccountClientMapper mapper) {
        this.webClient = builder.build();
        this.usersUrl = usersUrl;
        this.mapper = mapper;
    }

    @Override
    public Flux<UserAccountSnapshot> fetchAccounts(String organizationId) {
        return CallerToken.current().flatMapMany(token -> webClient.get()
                .uri(usersUrl)
                .headers(headers -> {
                    headers.setBearerAuth(token);
                    if (organizationId != null && !organizationId.isBlank()) {
                        headers.set(Constants.HEADER_ORGANIZATION_ID, organizationId);
                    }
                })
                .retrieve()
                .bodyToMono(JsonNode.class)
                .flatMapIterable(body -> mapper.toSnapshots(body, organizationId))
                .onErrorMap(error -> !(error instanceof ExternalServiceException),
                        error -> new ExternalServiceException(SERVICE, error)));
    }
}

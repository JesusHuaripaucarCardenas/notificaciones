package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;
import pe.edu.vallegrande.vgmsnotifications.domain.model.OrganizationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.OrganizationsClientPort;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.mapper.KeycloakOrganizationMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.keycloak.dto.KeycloakOrganizationPayload;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import reactor.core.publisher.Flux;

import java.net.URI;

/**
 * Lee el catálogo de organizaciones de la API de administración de Keycloak,
 * con la cuenta de servicio del microservicio. Solo lista: no escribe nada.
 */
@Slf4j
@Component
public class KeycloakClientAdapter implements OrganizationsClientPort {

    private static final String SERVICE = "keycloak";

    private final WebClient webClient;
    private final URI organizationsUri;
    private final KeycloakOrganizationMapper organizationMapper;

    public KeycloakClientAdapter(WebClient.Builder builder,
                                 @Value("${keycloak.base-url}") String baseUrl,
                                 @Value("${keycloak.realm}") String realm,
                                 KeycloakOrganizationMapper organizationMapper) {
        this.webClient = builder.build();
        // briefRepresentation=false trae los atributos sin un GET por organización.
        this.organizationsUri = UriComponentsBuilder.fromUriString(baseUrl)
                .pathSegment("admin", "realms", realm, "organizations")
                .queryParam("briefRepresentation", false)
                .encode()
                .build()
                .toUri();
        this.organizationMapper = organizationMapper;
    }

    @Override
    public Flux<OrganizationSnapshot> fetchAll() {
        return webClient.get()
                .uri(organizationsUri)
                .retrieve()
                .bodyToFlux(KeycloakOrganizationPayload.class)
                .mapNotNull(organizationMapper::toSnapshot)
                .filter(this::isIdentifiable)
                .onErrorMap(error -> !(error instanceof ExternalServiceException),
                        error -> new ExternalServiceException(SERVICE, error));
    }

    private boolean isIdentifiable(OrganizationSnapshot organization) {
        if (!organization.isIdentifiable()) {
            log.warn("Una organización de Keycloak no tiene atributo internalId: "
                    + "no hay forma de cruzarla con las notificaciones");
            return false;
        }
        return true;
    }
}

package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import reactor.core.publisher.Mono;

/** Traduce el id de una organización a su nombre legible. */
public interface FindOrganizationNameUseCase {

    /** Nombre de esa organización, o vacío si no se pudo averiguar. */
    Mono<String> findName(String organizationId);
}

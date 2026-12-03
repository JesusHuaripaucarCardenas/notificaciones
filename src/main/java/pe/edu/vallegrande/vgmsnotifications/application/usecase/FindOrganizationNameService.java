package pe.edu.vallegrande.vgmsnotifications.application.usecase;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import pe.edu.vallegrande.vgmsnotifications.domain.model.OrganizationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindOrganizationNameUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.OrganizationsClientPort;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Traduce el id de una organización a su nombre legible.
 *
 * <p>Lo necesita quien lee notificaciones de varias organizaciones a la vez
 * (SUPER_ADMIN) y el correo de bienvenida. El nombre se consulta en vez de
 * guardarse junto a la notificación a propósito: así un cambio de nombre se
 * refleja en todo el historial. Para que eso no cueste una llamada por
 * notificación, el catálogo entero se cachea unos minutos.</p>
 */
@Slf4j
@Service
public class FindOrganizationNameService implements FindOrganizationNameUseCase {

    /** Cuánto se reutiliza el catálogo antes de volver a pedirlo. */
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    private final OrganizationsClientPort organizationsClient;

    /**
     * El catálogo y su caducidad van juntos en un único {@link AtomicReference}:
     * se reemplazan a la vez y lo que se publica es siempre una instantánea inmutable.
     */
    private final AtomicReference<Catalog> catalog =
            new AtomicReference<>(new Catalog(Map.of(), Instant.EPOCH));

    /** Instantánea del catálogo: los nombres leídos y hasta cuándo valen. */
    private static final class Catalog {

        private final Map<String, String> namesById;
        private final Instant validUntil;

        private Catalog(Map<String, String> namesById, Instant validUntil) {
            this.namesById = namesById;
            this.validUntil = validUntil;
        }

        Map<String, String> namesById() {
            return namesById;
        }

        boolean isValid() {
            return Instant.now().isBefore(validUntil);
        }
    }

    public FindOrganizationNameService(OrganizationsClientPort organizationsClient) {
        this.organizationsClient = organizationsClient;
    }

    /**
     * Vacío significa que no hay nombre que mostrar: la notificación no tiene
     * organización o la organización no figura en el catálogo. Si el catálogo
     * no se puede leer, el error del cliente de organizaciones se propaga.
     */
    @Override
    public Mono<String> findName(String organizationId) {
        if (organizationId == null || organizationId.isBlank()) {
            return Mono.empty();
        }
        return currentCatalog()
                .mapNotNull(names -> names.get(organizationId))
                .filter(name -> !name.isBlank());
    }

    private Mono<Map<String, String>> currentCatalog() {
        Catalog current = catalog.get();
        if (current.isValid()) {
            return Mono.just(current.namesById());
        }
        return organizationsClient.fetchAll()
                .filter(OrganizationSnapshot::isIdentifiable)
                .collectMap(OrganizationSnapshot::getId, FindOrganizationNameService::label, LinkedHashMap::new)
                .map(Map::copyOf)
                .doOnNext(names -> catalog.set(new Catalog(names, Instant.now().plus(CACHE_TTL))))
                .doOnError(error -> log.warn("No se pudo refrescar el catálogo de organizaciones ({})",
                        error.getClass().getSimpleName()));
    }

    /** El nombre legible, con el alias como repliegue cuando la organización no lo tiene. */
    private static String label(OrganizationSnapshot organization) {
        String name = organization.getName();
        if (name != null && !name.isBlank()) {
            return name;
        }
        return organization.getAlias() == null ? "" : organization.getAlias();
    }
}

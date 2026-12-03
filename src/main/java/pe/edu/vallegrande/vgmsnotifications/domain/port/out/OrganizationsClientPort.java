package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.model.OrganizationSnapshot;
import reactor.core.publisher.Flux;

/**
 * Puerto de salida hacia el catálogo de organizaciones.
 *
 * <p>Hoy lo cumple Keycloak y no ms-organization a propósito: ese servicio
 * reserva el listado completo para SUPER_ADMIN, mientras que la cuenta de
 * servicio ya tiene permisos de lectura sobre el realm.</p>
 */
public interface OrganizationsClientPort {

    /** Todas las organizaciones declaradas. */
    Flux<OrganizationSnapshot> fetchAll();
}

package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.model.UserAccountSnapshot;
import reactor.core.publisher.Flux;

/** Cuentas de vg-ms-users, la fuente confiable de quién pertenece a cada organización. */
public interface UsersClientPort {

    /**
     * @param organizationId organización en cuyo nombre se consulta; vg-ms-users
     *                       solo devuelve las cuentas de ese tenant
     */
    Flux<UserAccountSnapshot> fetchAccounts(String organizationId);
}

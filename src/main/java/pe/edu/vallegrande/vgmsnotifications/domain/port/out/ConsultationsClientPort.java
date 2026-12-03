package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.model.ExternalItem;
import reactor.core.publisher.Flux;

/** Puerto de salida hacia ms-consultation. */
public interface ConsultationsClientPort {

    /**
     * @param organizationId organización en cuyo nombre se consulta. El servicio de
     *                       origen filtra por ella, así que cada llamada devuelve
     *                       únicamente los datos de ese tenant.
     */
    Flux<ExternalItem> fetchAll(String organizationId);
}

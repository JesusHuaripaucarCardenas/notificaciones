package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.model.MedicationSnapshot;
import reactor.core.publisher.Flux;

/** Puerto de salida hacia el inventario de medicamentos (ms-inventory / ms-medications). */
public interface MedicationsClientPort {

    /**
     * @param organizationId organización en cuyo nombre se consulta. El servicio de
     *                       origen filtra por ella, así que cada llamada devuelve
     *                       únicamente los datos de ese tenant.
     */
    Flux<MedicationSnapshot> fetchAll(String organizationId);
}

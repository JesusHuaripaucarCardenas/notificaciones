package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Revisiones de fuentes que pidió la lectura de la bandeja y todavía no se
 * hicieron. Guarda una sola por organización (la más reciente, con el token
 * de quien leyó): la bandeja responde sin esperar y {@link SchedulingConfig}
 * las ejecuta en el siguiente ciclo.
 */
@Component
public class PendingReaderSweeps {

    private final Map<String, PendingSweep> byOrganization = new ConcurrentHashMap<>();

    /** Deja pedida la revisión de la organización del lector; sin organización no hay nada que revisar. */
    public void request(RequestIdentity reader, String token, String correlationId) {
        String organizationId = reader.organizationId();
        if (organizationId == null || organizationId.isBlank()) {
            return;
        }
        byOrganization.put(organizationId, new PendingSweep(reader, token, correlationId));
    }

    /** Las revisiones pendientes, que quedan atendidas al tomarlas. */
    public List<PendingSweep> takeAll() {
        List<PendingSweep> taken = new ArrayList<>();
        for (String organizationId : List.copyOf(byOrganization.keySet())) {
            PendingSweep pending = byOrganization.remove(organizationId);
            if (pending != null) {
                taken.add(pending);
            }
        }
        return taken;
    }
}

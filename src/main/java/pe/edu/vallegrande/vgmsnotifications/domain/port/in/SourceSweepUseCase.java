package pe.edu.vallegrande.vgmsnotifications.domain.port.in;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import reactor.core.publisher.Flux;

/**
 * Revisión de una fuente con tenant (medicamentos, terapias, consultas): mira
 * su estado para una organización y devuelve lo que hay que avisar. No guarda
 * los avisos; de eso se encarga {@link SweepSourcesUseCase}.
 */
public interface SourceSweepUseCase {

    /** Nombre de la fuente para el log y los errores ("medicamentos", "terapias"...). */
    String sourceName();

    /** Los avisos que deja el estado actual de la fuente en esa organización. */
    Flux<Notification> detect(String organizationId);
}

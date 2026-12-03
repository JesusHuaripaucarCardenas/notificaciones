package pe.edu.vallegrande.vgmsnotifications.domain.port.out;

import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Puerto de salida hacia el almacén de notificaciones. La aplicación depende de
 * esta interfaz, no del repositorio de Spring Data ni de la entidad SQL.
 */
public interface NotificationRepositoryPort {

    /**
     * Inserta si el id es nulo, actualiza en caso contrario.
     *
     * <p>El alta es idempotente: si ya hay una notificación activa de la misma
     * organización, tipo y referencia (sin actor), no se crea otra y se
     * devuelve la existente. La actualización solo escribe dentro de la
     * organización de la notificación.</p>
     */
    Mono<Notification> persist(Notification notification);

    /** {@code organizationId} nulo o vacío = todas las organizaciones (solo SUPER_ADMIN, lectura). */
    Mono<Notification> findByIdScoped(String id, String organizationId);

    /** Activas de la organización dirigidas a un rol (o a un usuario puntual), más recientes primero. */
    Flux<Notification> findActiveForRole(String role, List<String> targetUserIds, String organizationId, int limit);

    /** Deduplicador del barrido: ¿ya existe en la organización una activa de este tipo para esta referencia? */
    Mono<Boolean> existsActiveByTypeAndReference(String type, String referenceId, String organizationId);

    /** Apaga en la organización una alerta de condición (p. ej. stock bajo) que ya no aplica. */
    Mono<Void> deactivateByTypeAndReference(String type, String referenceId, String organizationId);
}

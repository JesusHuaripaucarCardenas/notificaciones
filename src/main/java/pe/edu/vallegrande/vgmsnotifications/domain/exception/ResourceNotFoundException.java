package pe.edu.vallegrande.vgmsnotifications.domain.exception;

/** El recurso solicitado no existe (o no pertenece a la organización del usuario). */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }

    public static ResourceNotFoundException notification(String id) {
        return new ResourceNotFoundException("Notificación no encontrada con id: " + id);
    }
}

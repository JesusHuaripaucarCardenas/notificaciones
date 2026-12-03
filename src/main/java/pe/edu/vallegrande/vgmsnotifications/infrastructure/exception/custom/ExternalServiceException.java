package pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom;

/**
 * Falla técnica al consultar un microservicio externo (HTTP, red, respuesta
 * ilegible). Los adaptadores de cliente traducen a esta excepción cualquier
 * error de su protocolo, para que el resto del servicio no dependa de tipos
 * de WebClient ni de los DTOs del proveedor.
 */
public class ExternalServiceException extends RuntimeException {

    private final String service;

    public ExternalServiceException(String service, Throwable cause) {
        super("No se pudo consultar " + service, cause);
        this.service = service;
    }

    public String getService() {
        return service;
    }
}

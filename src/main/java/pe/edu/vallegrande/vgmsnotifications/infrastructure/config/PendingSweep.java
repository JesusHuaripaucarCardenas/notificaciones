package pe.edu.vallegrande.vgmsnotifications.infrastructure.config;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;

/**
 * Una revisión de fuentes pendiente: para quién, con qué token y desde qué
 * petición. La guarda {@link PendingReaderSweeps} hasta el siguiente ciclo.
 */
public record PendingSweep(RequestIdentity reader, String token, String correlationId) {
}

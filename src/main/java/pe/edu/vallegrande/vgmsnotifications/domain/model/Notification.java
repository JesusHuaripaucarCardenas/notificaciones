package pe.edu.vallegrande.vgmsnotifications.domain.model;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Status;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Modelo de negocio de una notificación. POJO puro: sin anotaciones de
 * persistencia, sin Jakarta Validation y sin dependencias de Spring.
 *
 * <p>Dos formas de obtener una, separadas a propósito:</p>
 * <ul>
 *   <li>{@link #create()}: una notificación nueva. Al construirla se
 *   completan los valores por defecto y se comprueba la invariante de
 *   audiencia; si nadie podría verla, no llega a existir.</li>
 *   <li>{@link #rehydrate()}: reconstruye lo que ya está guardado, tal cual
 *   se guardó. Solo la usa el adaptador de persistencia.</li>
 * </ul>
 *
 * <p>No tiene setters: las lecturas y la baja cambian con métodos de la propia
 * notificación.</p>
 */
@Getter
@Builder(builderMethodName = "rehydrate", toBuilder = true)
@AllArgsConstructor(access = AccessLevel.PRIVATE)
public class Notification {

    private String id;

    /** Tenant: organización a la que pertenece la notificación. */
    private String organizationId;

    /** LOW_STOCK, NEW_MEDICATION, NEW_SPECIALTY... (ver NotificationType; texto libre en creación manual). */
    private String type;

    private String title;

    private String message;

    private Severity severity;

    /** ms-medications, ms-specialties, ms-therapies, ms-consultation... */
    private String sourceService;

    /** Id de la entidad que la disparó (medicationId, specialtyId...). */
    private String referenceId;

    /** Roles destino: ['ADMIN'], ['ADMIN','DOCTOR']... */
    private List<String> targetRoles;

    /** Opcional: dirige la notificación a un único usuario. */
    private String targetUserId;

    /**
     * Quién hizo lo que se notifica, cuando se sabe.
     *
     * <p>Solo lo traen las notificaciones que reporta el front en cuanto la
     * persona termina la operación: ahí el token de quien actuó está delante y
     * el nombre y el rol salen de sus claims. Las que detecta el barrido
     * automático miran el estado de una fuente, no la acción, y ninguna de esas
     * fuentes publica quién tocó el registro, así que estos tres campos van
     * vacíos y la notificación se lee como siempre.</p>
     */
    private String actorUserId;

    /** Nombre y apellidos de quien actuó: "Geovani Sandoval Rosales". */
    private String actorName;

    /** Rol con el que actuó: DOCTOR, ADMIN, CASHIER... */
    private String actorRole;

    /** userId -> timestamp de lectura (ISO string). */
    private Map<String, String> readBy;

    private Status status;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    /**
     * Alta de una notificación nueva: nace activa, sin lecturas y con la
     * severidad por defecto si no se indicó otra. Sin rol ni usuario destino
     * se rechaza, porque no la podría ver nadie.
     */
    @Builder(builderMethodName = "create", builderClassName = "NewNotificationBuilder")
    private static Notification newNotification(String organizationId, String type, String title, String message,
                                                Severity severity, String sourceService, String referenceId,
                                                List<String> targetRoles, String targetUserId,
                                                String actorUserId, String actorName, String actorRole) {
        Notification notification = new Notification(null, organizationId, type, title, message,
                severity != null ? severity : Severity.DEFAULT, sourceService, referenceId,
                targetRoles == null ? null : List.copyOf(targetRoles), targetUserId,
                actorUserId, actorName, actorRole, Map.of(), Status.ACTIVE, null, null);
        if (!notification.hasAudience()) {
            throw BusinessValidationException.withoutAudience();
        }
        return notification;
    }

    /** Lecturas en solo lectura: se agregan con {@link #markReadBy}. */
    public Map<String, String> getReadBy() {
        return readBy == null ? Map.of() : Map.copyOf(readBy);
    }

    /** Roles destino en solo lectura. */
    public List<String> getTargetRoles() {
        return targetRoles == null ? null : List.copyOf(targetRoles);
    }

    /**
     * Invariante de negocio: una notificación sin rol destino ni usuario destino
     * no la puede ver nadie, así que no tiene sentido persistirla.
     */
    public boolean hasAudience() {
        boolean hasRoles = targetRoles != null && !targetRoles.isEmpty();
        boolean hasUser = targetUserId != null && !targetUserId.isBlank();
        return hasRoles || hasUser;
    }

    /**
     * Pertenencia (SEC-020): la notificación es de esta persona si va dirigida
     * puntualmente a uno de sus identificadores o a alguno de sus roles. Es la
     * misma regla con la que se arma la bandeja, aplicada a un registro suelto.
     */
    public boolean isAddressedTo(List<String> userIds, List<String> roles) {
        boolean toUser = targetUserId != null && userIds != null && userIds.contains(targetUserId);
        boolean toRole = targetRoles != null && roles != null && targetRoles.stream().anyMatch(roles::contains);
        return toUser || toRole;
    }

    /** Si este usuario ya la leyó. */
    public boolean isReadBy(String userId) {
        return userId != null && readBy != null && readBy.containsKey(userId);
    }

    /** Marca la notificación como leída por un usuario, sin perder las lecturas previas. */
    public void markReadBy(String userId, LocalDateTime readAt) {
        Map<String, String> updated = new HashMap<>(readBy != null ? readBy : Map.of());
        updated.put(userId, readAt.toString());
        readBy = updated;
    }

    public void deactivate() {
        status = Status.INACTIVE;
    }

    /**
     * Organización de un aviso que sale de una fuente: la que informa la fuente
     * o, si no la informa, la que se está revisando. {@code null} si no hay
     * ninguna; ese aviso no se guarda.
     */
    public static String organizationOf(String reportedOrganizationId, String sweptOrganizationId) {
        if (reportedOrganizationId != null && !reportedOrganizationId.isBlank()) {
            return reportedOrganizationId;
        }
        return sweptOrganizationId == null || sweptOrganizationId.isBlank() ? null : sweptOrganizationId;
    }
}

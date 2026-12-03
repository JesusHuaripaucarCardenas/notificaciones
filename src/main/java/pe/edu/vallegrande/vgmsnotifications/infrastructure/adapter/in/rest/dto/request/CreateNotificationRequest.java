package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Creación manual de una notificación (solo ADMIN/MANAGER). Aquí solo se valida
 * el formato, con Bean Validation y elemento por elemento en las listas; las
 * reglas de negocio (por ejemplo, que tenga audiencia) las aplica el caso de uso.
 *
 * <p>SUPER_ADMIN no está entre los roles destino: administra la plataforma, no
 * la operación de una sede, así que no se le puede dirigir una notificación.</p>
 */
public record CreateNotificationRequest(

        @NotBlank(message = "El tipo de notificación es requerido")
        @Size(max = 50, message = "El tipo no puede exceder 50 caracteres")
        String type,

        @NotBlank(message = "El título es requerido")
        @Size(max = 200, message = "El título no puede exceder 200 caracteres")
        String title,

        @NotBlank(message = "El mensaje es requerido")
        @Size(max = 1000, message = "El mensaje no puede exceder 1000 caracteres")
        String message,

        @Pattern(regexp = CreateNotificationRequest.SEVERITY_PATTERN,
                message = "La severidad debe ser INFO, WARNING o CRITICAL")
        String severity,

        @NotBlank(message = "El servicio de origen es requerido")
        @Size(max = 50, message = "El servicio de origen no puede exceder 50 caracteres")
        String sourceService,

        @Size(max = 100, message = "La referencia no puede exceder 100 caracteres")
        String referenceId,

        @NotEmpty(message = "Debe indicar al menos un rol destino")
        @Size(max = 5, message = "No puede indicar más de 5 roles destino")
        List<@NotNull(message = "Los roles destino no pueden ser nulos")
             @Pattern(regexp = CreateNotificationRequest.ROLE_PATTERN,
                     message = "Rol destino desconocido: use ADMIN, DOCTOR, MANAGER, CASHIER o BUYER")
             String> targetRoles,

        @Size(max = 100, message = "El usuario destino no puede exceder 100 caracteres")
        String targetUserId

) {

    /** INFO, WARNING o CRITICAL, sin importar mayúsculas; vacío toma el valor por defecto. */
    public static final String SEVERITY_PATTERN = "(?i)^\\s*(INFO|WARNING|CRITICAL)?\\s*$";

    /** Roles de realm que pueden recibir notificaciones, sin importar mayúsculas. */
    public static final String ROLE_PATTERN = "(?i)^\\s*(ADMIN|DOCTOR|MANAGER|CASHIER|BUYER)\\s*$";
}

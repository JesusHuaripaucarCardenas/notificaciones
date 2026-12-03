package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/**
 * Cambio de estado de una notificación. Por ahora solo existe la baja
 * ({@code INACTIVE}): una notificación desactivada no se reactiva.
 */
public record ChangeStatusRestRequest(

        @NotBlank(message = "El estado es requerido")
        @Pattern(regexp = ChangeStatusRestRequest.STATUS_FORMAT, message = "El único estado permitido es INACTIVE")
        String status

) {

    public static final String STATUS_FORMAT = "(?i)^INACTIVE$";
}

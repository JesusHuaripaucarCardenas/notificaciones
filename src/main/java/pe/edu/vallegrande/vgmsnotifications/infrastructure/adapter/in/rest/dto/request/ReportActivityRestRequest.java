package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityAction;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityEntity;

/**
 * Lo que el front reporta en cuanto una operación suya termina bien: qué hizo
 * la persona y sobre qué registro.
 *
 * <p>No lleva quién lo hizo, ni a qué organización pertenece, ni a qué roles
 * avisar. Esos tres datos los pone el servidor a partir del token de quien
 * llama, que es lo que hace imposible firmar una acción con otro nombre o
 * colarla en otra organización.</p>
 *
 * <p>El formato se valida aquí, en el adaptador REST (STD-075); el mapper lo
 * normaliza y lo entrega a la aplicación como {@code ReportActivityRequest}.</p>
 */
public record ReportActivityRestRequest(

        @NotNull(message = "La acción es requerida")
        ActivityAction action,

        @NotNull(message = "El tipo de registro es requerido")
        ActivityEntity entity,

        @Size(max = 100, message = "La referencia no puede exceder 100 caracteres")
        String entityId,

        @NotBlank(message = "El nombre del registro es requerido")
        @Size(max = 200, message = "El nombre del registro no puede exceder 200 caracteres")
        @Pattern(regexp = "^[^\\p{Cntrl}<>]*$",
                message = "El nombre del registro no puede tener caracteres de control ni < >")
        String entityLabel

) {
}

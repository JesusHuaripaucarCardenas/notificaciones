package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Lo que el front manda apenas ms-users confirma el alta de un usuario.
 *
 * <p>La organización no viene aquí: sale del token de quien está creando al
 * usuario, igual que en el reporte de actividades. El cuerpo solo trae lo que
 * el servidor no tiene forma de saber: a quién escribirle y con qué usuario
 * entra. No trae contraseñas (SEC-002): la autenticación es de Keycloak y este
 * servicio no recibe ni transmite credenciales.</p>
 *
 * <p>El formato se valida aquí, en el adaptador REST (STD-075); el mapper lo
 * normaliza y lo entrega a la aplicación como {@code SendWelcomeEmailRequest}.</p>
 */
public record SendWelcomeEmailRestRequest(

        @NotBlank(message = "El correo es requerido")
        @Email(message = "El correo no tiene un formato válido")
        @Size(max = 150, message = "El correo no puede exceder 150 caracteres")
        String email,

        @NotBlank(message = "El nombre es requerido")
        @Size(max = 150, message = "El nombre no puede exceder 150 caracteres")
        String fullName,

        @NotBlank(message = "El usuario es requerido")
        @Size(max = 100, message = "El usuario no puede exceder 100 caracteres")
        String username

) {
}

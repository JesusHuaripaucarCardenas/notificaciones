package pe.edu.vallegrande.vgmsnotifications.application.dto.request;

/**
 * Datos para dar la bienvenida a un usuario recién creado, ya validados en
 * formato y normalizados por el adaptador REST.
 *
 * <p>La organización no viene aquí: sale del token de quien está creando al
 * usuario. No trae contraseñas (SEC-002): la autenticación es de Keycloak y este
 * servicio no recibe ni transmite credenciales.</p>
 *
 * @param email    correo del destinatario
 * @param fullName nombre y apellidos, para el saludo
 * @param username usuario con el que inicia sesión
 */
public record SendWelcomeEmailRequest(String email, String fullName, String username) {
}

package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/**
 * Los datos con los que se le da la bienvenida a alguien que acaba de ser dado
 * de alta: a qué correo escribirle, cómo llamarlo y con qué usuario entra.
 *
 * <p>No lleva contraseña (SEC-002): las credenciales las administra Keycloak y
 * la contraseña temporal se la entrega a la persona quien creó la cuenta. Es un
 * valor de un solo uso, no un modelo de dominio con ciclo de vida.</p>
 *
 * @param email        destinatario, el correo personal de la persona (ya validado)
 * @param fullName     nombre y apellidos, para el saludo
 * @param username     usuario con el que inicia sesión
 */
public record UserInvitation(EmailAddress email, String fullName, String username) {

    /** Nombre de pila para el saludo; si no hay nombre, un "Hola" a secas. */
    public String firstName() {
        if (fullName == null || fullName.isBlank()) {
            return "";
        }
        return fullName.trim().split("\\s+")[0];
    }
}

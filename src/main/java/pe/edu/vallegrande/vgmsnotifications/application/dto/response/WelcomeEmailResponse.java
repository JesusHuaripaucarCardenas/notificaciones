package pe.edu.vallegrande.vgmsnotifications.application.dto.response;

/**
 * Qué pasó con el correo de bienvenida.
 *
 * @param sent        {@code false} cuando el servicio corre sin SMTP configurado;
 *                    el usuario quedó creado igual, solo que nadie le escribió
 * @param recipient   a quién se le escribió
 */
public record WelcomeEmailResponse(boolean sent, String recipient) {
}

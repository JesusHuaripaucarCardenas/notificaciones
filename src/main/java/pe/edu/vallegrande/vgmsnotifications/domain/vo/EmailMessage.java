package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/**
 * Un correo listo para entregar: a quién, con qué asunto y el mismo cuerpo en
 * texto plano y en HTML. El cliente de correo elige cuál mostrar, así que los
 * dos deben decir lo mismo.
 *
 * <p>No sabe nada de SMTP ni de remitentes: eso lo pone el adaptador de
 * correo con su configuración.</p>
 */
public record EmailMessage(EmailAddress recipient, String subject, String textBody, String htmlBody) {
}

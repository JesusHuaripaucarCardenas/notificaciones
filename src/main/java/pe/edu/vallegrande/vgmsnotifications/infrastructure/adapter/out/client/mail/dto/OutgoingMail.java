package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail.dto;

/**
 * Lo que se entrega al servidor SMTP: el mensaje del dominio más el remitente
 * configurado para el despliegue.
 */
public record OutgoingMail(
        String fromAddress,
        String fromName,
        String recipient,
        String subject,
        String textBody,
        String htmlBody
) {
}

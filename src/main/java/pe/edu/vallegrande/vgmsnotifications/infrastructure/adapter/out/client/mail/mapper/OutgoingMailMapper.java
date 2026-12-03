package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail.mapper;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailMessage;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail.dto.OutgoingMail;

/** Completa el mensaje del dominio con el remitente que define la configuración {@code spring.mail.*}. */
@Component
public class OutgoingMailMapper {

    private final String fromAddress;
    private final String fromName;

    public OutgoingMailMapper(@Value("${spring.mail.username:}") String fromAddress,
                              @Value("${app.mail.from-name:SisCáritas}") String fromName) {
        this.fromAddress = fromAddress == null ? "" : fromAddress.trim();
        this.fromName = fromName;
    }

    public OutgoingMail toOutgoingMail(EmailMessage message) {
        return new OutgoingMail(fromAddress, fromName, message.recipient().value(), message.subject(),
                message.textBody(), message.htmlBody());
    }

    /** Sin cuenta remitente no hay con qué autenticarse en el servidor SMTP. */
    public boolean hasSender() {
        return !fromAddress.isBlank();
    }
}

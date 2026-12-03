package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.port.out.MailClientPort;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailMessage;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail.dto.OutgoingMail;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail.mapper.OutgoingMailMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;

/**
 * Entrega los correos por SMTP con el {@code JavaMailSender} que configura
 * Spring a partir de {@code spring.mail.*}.
 *
 * <p>JavaMail es bloqueante, así que el envío corre en {@code boundedElastic}
 * y nunca en el event loop. Los logs no llevan la dirección del destinatario:
 * es un dato personal.</p>
 */
@Slf4j
@Component
public class MailClientAdapter implements MailClientPort {

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final OutgoingMailMapper outgoingMailMapper;

    public MailClientAdapter(ObjectProvider<JavaMailSender> mailSenderProvider,
                             OutgoingMailMapper outgoingMailMapper) {
        this.mailSenderProvider = mailSenderProvider;
        this.outgoingMailMapper = outgoingMailMapper;
    }

    @Override
    public boolean isConfigured() {
        return outgoingMailMapper.hasSender() && mailSenderProvider.getIfAvailable() != null;
    }

    @Override
    public Mono<Void> send(EmailMessage message) {
        return Mono.<Void>fromRunnable(() -> deliver(outgoingMailMapper.toOutgoingMail(message)))
                .subscribeOn(Schedulers.boundedElastic());
    }

    private void deliver(OutgoingMail mail) {
        JavaMailSender sender = mailSenderProvider.getObject();
        try {
            MimeMessage mimeMessage = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            helper.setFrom(new InternetAddress(mail.fromAddress(), mail.fromName(), StandardCharsets.UTF_8.name()));
            helper.setTo(mail.recipient());
            helper.setSubject(mail.subject());
            helper.setText(mail.textBody(), mail.htmlBody());
            sender.send(mimeMessage);
        } catch (Exception error) {
            log.error("El servidor de correo rechazó el mensaje ({})", error.getClass().getSimpleName());
            throw new ExternalServiceException("mail", error);
        }
    }
}

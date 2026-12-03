package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailAddress;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailMessage;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.mail.mapper.OutgoingMailMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import reactor.test.StepVerifier;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * El adaptador de correo: cuándo se considera configurado, qué entrega y qué
 * hace cuando el servidor lo rechaza.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MailClientAdapterTest {

    @Mock
    private ObjectProvider<JavaMailSender> senderProvider;

    @Mock
    private JavaMailSender sender;

    private MailClientAdapter adapter(String fromAddress) {
        return new MailClientAdapter(senderProvider, new OutgoingMailMapper(fromAddress, "SisCáritas"));
    }

    private MimeMessage mensajeVacio() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    @Test
    @DisplayName("sin usuario SMTP el adaptador se declara no configurado")
    void sinUsuarioNoEstaConfigurado() {
        when(senderProvider.getIfAvailable()).thenReturn(sender);

        assertThat(adapter("").isConfigured()).isFalse();
        assertThat(adapter("   ").isConfigured()).isFalse();
        assertThat(adapter(null).isConfigured()).isFalse();
    }

    @Test
    @DisplayName("sin JavaMailSender en el contexto tampoco se declara configurado")
    void sinSenderNoEstaConfigurado() {
        when(senderProvider.getIfAvailable()).thenReturn(null);

        assertThat(adapter("correo@gmail.com").isConfigured()).isFalse();
    }

    @Test
    @DisplayName("con usuario y sender, configurado")
    void conAmbosEstaConfigurado() {
        when(senderProvider.getIfAvailable()).thenReturn(sender);

        assertThat(adapter("correo@gmail.com").isConfigured()).isTrue();
    }

    @Test
    @DisplayName("el mensaje se entrega al servidor con sus dos cuerpos")
    void entregaElMensaje() {
        when(senderProvider.getObject()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(mensajeVacio());

        StepVerifier.create(adapter("correo@gmail.com")
                        .send(new EmailMessage(EmailAddress.of("ana@correo.com"), "Asunto", "texto plano", "<p>html</p>")))
                .verifyComplete();

        verify(sender).send(any(MimeMessage.class));
    }

    @Test
    @DisplayName("si el servidor rechaza el mensaje, el error sale como ExternalServiceException")
    void traduceElFalloDelServidor() {
        when(senderProvider.getObject()).thenReturn(sender);
        when(sender.createMimeMessage()).thenReturn(mensajeVacio());
        doThrow(new MailSendException("conexión rechazada")).when(sender).send(any(MimeMessage.class));

        StepVerifier.create(adapter("correo@gmail.com")
                        .send(new EmailMessage(EmailAddress.of("ana@correo.com"), "Asunto", "texto", "<p>html</p>")))
                .expectError(ExternalServiceException.class)
                .verify();
    }
}

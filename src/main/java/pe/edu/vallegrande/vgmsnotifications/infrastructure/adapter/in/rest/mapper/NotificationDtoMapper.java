package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.mapper;

import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.model.Notification;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.EmailAddress;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.UserInvitation;
import pe.edu.vallegrande.vgmsnotifications.application.dto.request.ReportActivityRequest;
import pe.edu.vallegrande.vgmsnotifications.application.dto.request.SendWelcomeEmailRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.CreateNotificationRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.ReportActivityRestRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.SendWelcomeEmailRestRequest;

import java.util.List;
import java.util.regex.Pattern;

/** Traduce los cuerpos HTTP de entrada, ya validados en formato, a la aplicación y al dominio. */
@Component
public class NotificationDtoMapper {

    private static final Pattern IDEMPOTENCY_KEY_FORMAT = Pattern.compile("^[A-Za-z0-9-]{8,64}$");

    /**
     * Alta manual idempotente (SEC-022): la clave es el {@code referenceId} del
     * cuerpo o, si no viene, el encabezado {@code Idempotency-Key}. Con la clave,
     * el índice único por organización hace que un reintento devuelva la misma
     * notificación en vez de insertar otra. Sin ninguna de las dos se rechaza.
     */
    public Notification toDomain(CreateNotificationRequest request, String organizationId, String idempotencyKey) {
        if (request == null) {
            return null;
        }
        String referenceId = request.referenceId();
        if (referenceId == null || referenceId.isBlank()) {
            if (idempotencyKey == null || !IDEMPOTENCY_KEY_FORMAT.matcher(idempotencyKey).matches()) {
                throw BusinessValidationException.withoutIdempotencyKey();
            }
            referenceId = idempotencyKey;
        }
        return newNotification(request, organizationId, referenceId);
    }

    /**
     * @param organizationId tenant de quien crea la notificación: siempre el de su
     *                       token, nunca algo que mande el cliente
     */
    public Notification toDomain(CreateNotificationRequest request, String organizationId) {
        return request == null ? null : newNotification(request, organizationId, request.referenceId());
    }

    private Notification newNotification(CreateNotificationRequest request, String organizationId,
                                         String referenceId) {
        return Notification.create()
                .organizationId(organizationId)
                .type(request.type())
                .title(request.title())
                .message(request.message())
                .severity(Severity.from(request.severity()))
                .sourceService(request.sourceService())
                .referenceId(referenceId)
                .targetRoles(normalizeRoles(request.targetRoles()))
                .targetUserId(request.targetUserId())
                .build();
    }

    /** Actividad reportada por el front, sin espacios sobrantes; una referencia vacía queda nula. */
    public ReportActivityRequest toApplication(ReportActivityRestRequest request) {
        return new ReportActivityRequest(request.action(), request.entity(),
                blankToNull(request.entityId()), request.entityLabel().strip());
    }

    /** Alta de usuario sin espacios sobrantes en el correo, el nombre ni el usuario. */
    public SendWelcomeEmailRequest toApplication(SendWelcomeEmailRestRequest request) {
        return new SendWelcomeEmailRequest(request.email().strip(),
                request.fullName().strip(), request.username().strip());
    }

    public UserInvitation toInvitation(SendWelcomeEmailRequest request) {
        return new UserInvitation(EmailAddress.of(request.email()), request.fullName(), request.username());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** Los roles se aceptan sin importar mayúsculas ni espacios; se guardan como los nombra el realm. */
    private static List<String> normalizeRoles(List<String> roles) {
        if (roles == null) {
            return List.of();
        }
        return roles.stream().map(role -> role.trim().toUpperCase()).toList();
    }
}

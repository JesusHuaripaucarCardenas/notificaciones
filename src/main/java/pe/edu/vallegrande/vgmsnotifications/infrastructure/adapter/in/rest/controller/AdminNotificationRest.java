package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.NotificationResponse;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.WelcomeEmailResponse;
import pe.edu.vallegrande.vgmsnotifications.application.mapper.NotificationResponseMapper;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.CreateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.DeactivateNotificationUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.SendWelcomeEmailUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.AuditEvent;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.ChangeStatusRestRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.CreateNotificationRequest;
import pe.edu.vallegrande.vgmsnotifications.application.dto.request.SendWelcomeEmailRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.SendWelcomeEmailRestRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ApiResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.mapper.NotificationDtoMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.AuthenticationContext;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.CallerToken;
import reactor.core.publisher.Mono;

/** Endpoints administrativos de notificaciones: creación manual, desactivación y correo de bienvenida. */
@Validated
@RestController
@Tag(name = "Administración de notificaciones", description = "Alta manual, correo de bienvenida y desactivación")
@SecurityRequirement(name = "bearerAuth")
@RequestMapping(Constants.API_NOTIFICATIONS)
@RequiredArgsConstructor
public class AdminNotificationRest {

    private final CreateNotificationUseCase createNotification;
    private final DeactivateNotificationUseCase deactivateNotification;
    private final SendWelcomeEmailUseCase sendWelcomeEmail;
    private final NotificationDtoMapper notificationDtoMapper;
    private final NotificationResponseMapper notificationResponseMapper;
    private final AuthenticationContext authenticationContext;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Crear una notificación manual")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public Mono<ApiResponse<NotificationResponse>> create(
            @Valid @RequestBody CreateNotificationRequest request,
            @RequestHeader(value = Constants.HEADER_IDEMPOTENCY_KEY, required = false) String idempotencyKey) {
        return authenticationContext.resolve(null)
                .flatMap(identity -> Mono.fromCallable(() -> notificationDtoMapper.toDomain(
                                request, identity.organizationId(), idempotencyKey))
                        .flatMap(notification -> createNotification.createOnBehalfOf(
                                notification, identity, AuditEvent.Action.NOTIFICATION_CREATE)))
                .map(notificationResponseMapper::toResponse)
                .map(response -> ApiResponse.success(response, "Notificación creada exitosamente"));
    }

    /**
     * Le escribe al usuario recién creado con sus datos de acceso.
     *
     * <p>Lo llama el front en cuanto ms-users responde que el alta salió bien.
     * Queda restringido a los perfiles que pueden crear usuarios porque manda
     * correo desde la cuenta del proyecto.</p>
     *
     * <p>Si no hay SMTP configurado responde 200 con {@code sent: false} en vez
     * de fallar: el usuario ya quedó creado.</p>
     */
    @PostMapping("/welcome")
    @Operation(summary = "Enviar el correo de bienvenida a un usuario")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'SUPER_ADMIN')")
    public Mono<ApiResponse<WelcomeEmailResponse>> sendWelcomeEmail(
            @Valid @RequestBody SendWelcomeEmailRestRequest body,
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        SendWelcomeEmailRequest request = notificationDtoMapper.toApplication(body);
        // El token de quien llama viaja en el contexto para consultar vg-ms-users
        // con su mismo alcance (ver CallerToken).
        return authenticationContext.currentJwt()
                .flatMap(jwt -> authenticationContext.resolve(organizationHeader)
                        .flatMap(identity -> sendWelcomeEmail.send(
                                notificationDtoMapper.toInvitation(request), identity))
                        .contextWrite(CallerToken.of(jwt.getTokenValue())))
                .map(sent -> ApiResponse.success(
                        new WelcomeEmailResponse(sent, request.email()),
                        Boolean.TRUE.equals(sent) ? "Correo de bienvenida enviado"
                                : "Usuario creado, pero no hay servidor de correo configurado"));
    }

    /** Baja lógica: {@code {"status": "INACTIVE"}}. */
    @PatchMapping("/{id}/status")
    @Operation(summary = "Desactivar una notificación (cambio de estado a INACTIVE)")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    public Mono<ApiResponse<NotificationResponse>> changeStatus(
            @PathVariable @Pattern(regexp = Constants.UUID_PATTERN, message = Constants.INVALID_ID_MESSAGE) String id,
            @Valid @RequestBody ChangeStatusRestRequest body) {
        return authenticationContext.resolve(null)
                .flatMap(identity -> deactivateNotification.deactivate(id, identity))
                .map(notificationResponseMapper::toResponse)
                .map(response -> ApiResponse.success(response, "Notificación desactivada exitosamente"));
    }
}

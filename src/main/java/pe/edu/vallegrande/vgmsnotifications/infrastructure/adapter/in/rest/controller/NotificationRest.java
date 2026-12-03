package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.NotificationResponse;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.ReadStatusResponse;
import pe.edu.vallegrande.vgmsnotifications.application.mapper.NotificationResponseMapper;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationByIdUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.FindNotificationsForRolesUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.MarkNotificationReadUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.RequestIdentity;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ApiResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.config.PendingReaderSweeps;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.AuthenticationContext;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Endpoints que consume el usuario autenticado: cada uno ve las notificaciones de
 * sus propios roles (resueltos desde su JWT), sin que el front indique el rol.
 * Las reglas de quién puede leer qué viven en los casos de uso.
 */
@Validated
@RestController
@Tag(name = "Notificaciones", description = "Bandeja del usuario autenticado")
@SecurityRequirement(name = "bearerAuth")
@RequestMapping(Constants.API_NOTIFICATIONS)
@RequiredArgsConstructor
public class NotificationRest {

    private final FindNotificationsForRolesUseCase findNotificationsForRoles;
    private final FindNotificationByIdUseCase findNotificationById;
    private final MarkNotificationReadUseCase markNotificationRead;
    private final PendingReaderSweeps pendingReaderSweeps;
    /**
     * Roles del realm que usan la campana. Un token válido sin ninguno de ellos
     * (por ejemplo, una cuenta de servicio) recibe 403: no basta con estar
     * autenticado. Lo que ve cada uno lo acotan después su organización y sus roles.
     */
    static final String APP_ROLES = "hasAnyRole('"
            + Constants.ROLE_SUPER_ADMIN + "', '" + Constants.ROLE_ADMIN + "', '" + Constants.ROLE_MANAGER + "', '"
            + Constants.ROLE_DOCTOR + "', '" + Constants.ROLE_CASHIER + "', '" + Constants.ROLE_BUYER + "', '"
            + Constants.ROLE_ACCOUNTANT + "', '" + Constants.ROLE_USER + "')";

    private final NotificationResponseMapper notificationResponseMapper;
    private final AuthenticationContext authenticationContext;

    /**
     * Activas para el usuario autenticado: cualquiera de sus roles, o dirigidas
     * puntualmente a él. A lo sumo {@code limit}, con el mismo sobre que el resto
     * de la API.
     */
    @GetMapping("/mine")
    @Operation(summary = "Listar las notificaciones de los roles de quien llama")
    @PreAuthorize(APP_ROLES)
    public Mono<ApiResponse<List<NotificationResponse>>> findMine(
            @RequestParam(defaultValue = "50")
            @Min(value = 1, message = "La cantidad debe ser al menos 1")
            @Max(value = Constants.MAX_LIMIT, message = "La cantidad supera el máximo permitido") int limit,
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        Flux<NotificationResponse> inbox = authenticationContext.currentJwt()
                .flatMapMany(jwt -> authenticationContext.resolve(organizationHeader)
                        .flatMapMany(identity -> Flux.deferContextual(context -> {
                            // Aprovecha que esta persona está dentro para revisar las fuentes de su
                            // organización con su propio token, sin hacer esperar la respuesta.
                            pendingReaderSweeps.request(identity, jwt.getTokenValue(),
                                    context.getOrDefault(Constants.CORRELATION_ID_CONTEXT_KEY, "sin-correlacion"));
                            return findNotificationsForRoles.findActiveForReader(identity, limit)
                                    .concatMap(notification -> notificationResponseMapper.toReaderResponse(notification, identity));
                        })));
        return inbox.collectList().map(list -> ApiResponse.success(list, "Notificaciones del usuario"));
    }

    /** Para la campana: cuántas de su bandeja no leyó, sin traer la lista. */
    @GetMapping("/mine/unread-count")
    @Operation(summary = "Contar las notificaciones no leídas de quien llama")
    @PreAuthorize(APP_ROLES)
    public Mono<ApiResponse<ReadStatusResponse>> countUnread(
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        return authenticationContext.resolve(organizationHeader)
                .flatMap(findNotificationsForRoles::countUnreadForReader)
                .map(count -> ApiResponse.success(new ReadStatusResponse(count), "Notificaciones sin leer"));
    }

    /** "Marcar todas como leídas" en una sola petición, en vez de una por notificación. */
    @PatchMapping("/mine/read")
    @Operation(summary = "Marcar como leídas todas las notificaciones de quien llama")
    @PreAuthorize(APP_ROLES)
    public Mono<ApiResponse<ReadStatusResponse>> markAllRead(
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        return authenticationContext.resolve(organizationHeader)
                .flatMap(markNotificationRead::markAllRead)
                .map(count -> ApiResponse.success(new ReadStatusResponse(count), "Notificaciones marcadas como leídas"));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener una notificación")
    @PreAuthorize(APP_ROLES)
    public Mono<ApiResponse<NotificationResponse>> findById(
            @PathVariable @Pattern(regexp = Constants.UUID_PATTERN, message = Constants.INVALID_ID_MESSAGE) String id,
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        return authenticationContext.resolve(organizationHeader)
                .flatMap(identity -> findNotificationById.findForReader(id, identity)
                        .flatMap(notification -> notificationResponseMapper.toReaderResponse(notification, identity)))
                .map(response -> ApiResponse.success(response, "Notificación encontrada"));
    }

    @PatchMapping("/{id}/read")
    @Operation(summary = "Marcar una notificación como leída")
    @PreAuthorize(APP_ROLES)
    public Mono<ApiResponse<NotificationResponse>> markRead(
            @PathVariable @Pattern(regexp = Constants.UUID_PATTERN, message = Constants.INVALID_ID_MESSAGE) String id,
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        return authenticationContext.resolve(organizationHeader)
                .flatMap(identity -> markNotificationRead.markRead(id, identity)
                        .flatMap(notification -> notificationResponseMapper.toReaderResponse(notification, identity)))
                .map(response -> ApiResponse.success(response, "Notificación marcada como leída"));
    }

}

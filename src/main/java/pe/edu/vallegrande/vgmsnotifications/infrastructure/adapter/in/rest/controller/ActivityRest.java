package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import pe.edu.vallegrande.vgmsnotifications.application.dto.request.ReportActivityRequest;
import pe.edu.vallegrande.vgmsnotifications.application.dto.response.NotificationResponse;
import pe.edu.vallegrande.vgmsnotifications.application.mapper.NotificationResponseMapper;
import pe.edu.vallegrande.vgmsnotifications.domain.port.in.ReportActivityUseCase;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.ReportActivityRestRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ApiResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.mapper.NotificationDtoMapper;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.security.AuthenticationContext;
import reactor.core.publisher.Mono;

/**
 * Avisos de actividad: lo que acaba de hacer una persona en el front o en otro
 * microservicio (vg-ms-medical-history) queda como notificación para quien
 * corresponde según el tipo de registro.
 */
@Validated
@RestController
@Tag(name = "Actividad", description = "Avisos de actividad del front y de otros microservicios")
@SecurityRequirement(name = "bearerAuth")
@RequestMapping(Constants.API_NOTIFICATIONS + "/activities")
@RequiredArgsConstructor
public class ActivityRest {

    private final ReportActivityUseCase reportActivity;
    private final NotificationResponseMapper notificationResponseMapper;
    private final NotificationDtoMapper notificationDtoMapper;
    private final AuthenticationContext authenticationContext;

    /**
     * Deja constancia de algo que acaba de hacer quien llama. El nombre, el rol
     * y la organización salen de su token, no del cuerpo; a quién avisar lo
     * decide el tipo de registro.
     */
    @PostMapping
    @Operation(summary = "Registrar un aviso de actividad de otro microservicio")
    @PreAuthorize(NotificationRest.APP_ROLES)
    @ResponseStatus(HttpStatus.CREATED)
    public Mono<ApiResponse<NotificationResponse>> reportActivity(
            @Valid @RequestBody ReportActivityRestRequest body,
            @RequestHeader(value = Constants.HEADER_ORGANIZATION_ID, required = false) String organizationHeader) {
        ReportActivityRequest request = notificationDtoMapper.toApplication(body);
        return authenticationContext.resolve(organizationHeader)
                .flatMap(identity -> reportActivity.report(
                        request.action(), request.entity(),
                        request.entityId(), request.entityLabel(), identity))
                .map(notificationResponseMapper::toResponse)
                .map(response -> ApiResponse.success(response, "Actividad registrada"));
    }

}

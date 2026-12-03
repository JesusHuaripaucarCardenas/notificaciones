package pe.edu.vallegrande.vgmsnotifications.infrastructure.exception;

import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.MethodNotAllowedException;
import org.springframework.web.server.ServerWebInputException;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request.CreateNotificationRequest;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ApiResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ErrorResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ValidationErrorResponse;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ResourceNotFoundException;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
class ExceptionHandlerTest {

    /** Un único handler centraliza todos los errores del servicio. */
    private final GlobalExceptionHandler globalHandler = new GlobalExceptionHandler();

    @Test
    @DisplayName("cada excepción de negocio tiene su propio código HTTP, sin mirar el mensaje")
    void businessExceptionsMapToTheirOwnStatus() {
        assertThat(globalHandler.handleBusiness(ResourceNotFoundException.notification("x")).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(globalHandler.handleBusiness(ForbiddenOperationException.withoutOrganization())
                .getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(globalHandler.handleSecurity(new AccessDeniedException("denegado")).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(globalHandler.handleBusiness(BusinessValidationException.withoutAudience())
                .getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(globalHandler.handleInvalidInput(new IllegalArgumentException("uuid inválido"))
                .getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(globalHandler.handleGeneric(new RuntimeException("boom"), null).getStatusCode())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    @DisplayName("sin credenciales responde 401 con el mismo contrato que el 403")
    void missingCredentialsIs401() {
        ResponseEntity<ApiResponse<ErrorResponse>> response = globalHandler.handleSecurity(
                new org.springframework.security.authentication.AuthenticationCredentialsNotFoundException("sin token"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody().data().code()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    @DisplayName("un conflicto de integridad (incluido índice único) responde 409")
    void dataIntegrityConflictIs409() {
        assertThat(globalHandler.handleDataIntegrity(new DataIntegrityViolationException("choque"))
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(globalHandler.handleDataIntegrity(new DuplicateKeyException("duplicado"))
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    @DisplayName("una falla de un microservicio externo responde 502 sin revelar qué servicio interno falló")
    void externalServiceFailureIs502() {
        ResponseEntity<ApiResponse<ErrorResponse>> response = globalHandler.handleExternalService(
                new ExternalServiceException("ms-medications", new RuntimeException("timeout")));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(response.getBody().data().message()).doesNotContain("ms-medications");
    }

    @Test
    @DisplayName("un correo que no sale es una falla externa más: 502 sin detalles del servidor de correo")
    void mailFailureIs502() {
        ResponseEntity<ApiResponse<ErrorResponse>> response = globalHandler.handleExternalService(
                new ExternalServiceException("mail", new RuntimeException("smtp caído")));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(response.getBody().data().message()).doesNotContain("smtp").doesNotContain("mail");
    }

    @Test
    @DisplayName("negocio y operación prohibida responden con mensajes públicos fijos")
    void businessAndForbiddenUseFixedPublicMessages() {
        assertThat(globalHandler.handleBusiness(BusinessValidationException.withoutAudience())
                .getBody().data().message())
                .isEqualTo(BusinessValidationException.Rule.WITHOUT_AUDIENCE.publicMessage());

        String outside = globalHandler.handleBusiness(ForbiddenOperationException.outsideNotifications())
                .getBody().data().message();
        String noOrganization = globalHandler.handleBusiness(ForbiddenOperationException.withoutOrganization())
                .getBody().data().message();
        assertThat(outside).isEqualTo(noOrganization)
                .isEqualTo("No cuenta con los permisos necesarios para esta operación")
                .doesNotContain("SUPER_ADMIN").doesNotContain("token");
    }

    @Test
    @DisplayName("el 404 de negocio no repite el id que se buscó")
    void notFoundDoesNotEchoTheId() {
        ResponseEntity<ApiResponse<ErrorResponse>> response =
                globalHandler.handleBusiness(ResourceNotFoundException.notification("id-secreto"));

        assertThat(response.getBody().data().message()).doesNotContain("id-secreto");
    }

    @Test
    @DisplayName("el fallback registra tipo, causa, operación y correlación, sin el mensaje de la excepción")
    void genericErrorLogsSafeDiagnosticContext(org.springframework.boot.test.system.CapturedOutput output) {
        var exchange = org.springframework.mock.web.server.MockServerWebExchange.from(
                org.springframework.mock.http.server.reactive.MockServerHttpRequest.get("/api/v1/notifications/abc-123"));
        exchange.getResponse().getHeaders().set("X-Correlation-Id", "corr-98765");
        exchange.getAttributes().put(org.springframework.web.reactive.HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,
                new org.springframework.web.util.pattern.PathPatternParser().parse("/api/v1/notifications/{id}"));

        globalHandler.handleGeneric(new IllegalStateException("dato sensible", new java.io.IOException("x")), exchange);

        assertThat(output.getOut())
                .contains("tipo=java.lang.IllegalStateException")
                .contains("causa=java.io.IOException")
                .contains("operacion=GET /api/v1/notifications/{id}")
                .contains("correlationId=corr-98765")
                .doesNotContain("dato sensible")
                .doesNotContain("abc-123");
    }

    @Test
    @DisplayName("el fallback no filtra detalles internos al cliente")
    void genericErrorHidesInternals() {
        ResponseEntity<ApiResponse<ErrorResponse>> response =
                globalHandler.handleGeneric(new RuntimeException("NullPointer en la línea 42"), null);

        assertThat(response.getBody().success()).isFalse();
        assertThat(response.getBody().data().message()).isEqualTo("Ocurrió un error inesperado");
    }

    @Test
    @DisplayName("los errores del protocolo HTTP responden su propio código")
    void restLayerErrors() {
        assertThat(globalHandler.handleProtocol(
                new MethodNotAllowedException("DELETE", List.of())).getStatusCode())
                .isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(globalHandler.handleProtocol(
                new org.springframework.web.server.UnsupportedMediaTypeStatusException("text/plain"))
                .getBody().data().code()).isEqualTo("UNSUPPORTED_MEDIA_TYPE");
        assertThat(globalHandler.handleProtocol(
                new org.springframework.web.server.NotAcceptableStatusException("xml"))
                .getStatusCode()).isEqualTo(HttpStatus.NOT_ACCEPTABLE);
        assertThat(globalHandler.handleProtocol(
                new org.springframework.web.server.ResponseStatusException(HttpStatus.GONE))
                .getBody().data().code()).isEqualTo("HTTP_ERROR");
        assertThat(globalHandler.handleInvalidInput(new ServerWebInputException("cuerpo ilegible")).getStatusCode())
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    @Test
    @DisplayName("la validación del cuerpo responde 422 con el detalle por campo")
    void bodyValidationReturnsFieldDetail() throws Exception {
        Method method = Dummy.class.getDeclaredMethod("create", CreateNotificationRequest.class);
        BindingResult withField =
                new BeanPropertyBindingResult(new Dummy.Payload("  "), "createNotificationRequest");
        withField.rejectValue("title", "NotBlank", "El título es requerido");
        WebExchangeBindException exception = new WebExchangeBindException(
                new org.springframework.core.MethodParameter(method, 0), withField);

        ResponseEntity<ApiResponse<List<ValidationErrorResponse>>> response =
                globalHandler.handleValidation(exception);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody().data()).hasSize(1);
        assertThat(response.getBody().data().get(0).field()).isEqualTo("título");
        assertThat(response.getBody().data().get(0).message()).isEqualTo("El título es requerido");
    }

    @Test
    @DisplayName("un campo fuera del catálogo sale con etiqueta y mensaje genéricos")
    void unknownFieldUsesGenericLabelAndMessage() throws Exception {
        Method method = Dummy.class.getDeclaredMethod("create", CreateNotificationRequest.class);
        BindingResult withField =
                new BeanPropertyBindingResult(new Dummy.Payload("x"), "createNotificationRequest");
        withField.rejectValue("title", "NotBlank", "no se usa");
        withField.reject("global");
        WebExchangeBindException exception = new WebExchangeBindException(
                new org.springframework.core.MethodParameter(method, 0), withField);

        assertThat(GlobalExceptionHandler.PublicValidationCatalog.label("internalKey")).isEqualTo(GlobalExceptionHandler.PublicValidationCatalog.GENERIC_FIELD);
        assertThat(GlobalExceptionHandler.PublicValidationCatalog.message("internalKey", "must not be blank, got 'x'"))
                .isEqualTo(GlobalExceptionHandler.PublicValidationCatalog.GENERIC_MESSAGE);
        assertThat(GlobalExceptionHandler.PublicValidationCatalog.label("targetRoles[3]")).isEqualTo("roles destino");
        assertThat(GlobalExceptionHandler.PublicValidationCatalog.label(null)).isEqualTo(GlobalExceptionHandler.PublicValidationCatalog.GENERIC_FIELD);
        assertThat(globalHandler.handleValidation(exception).getBody().data())
                .extracting(ValidationErrorResponse::field).containsExactly("título");
    }

    @Test
    @DisplayName("la validación de parámetros responde 422")
    void parameterValidationIs422() {
        assertThat(globalHandler.handleValidation(new ConstraintViolationException(Set.of()))
                .getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
    }

    /** Solo para construir un MethodParameter real en la prueba de validación. */
    static class Dummy {
        record Payload(String title) {
        }

        @SuppressWarnings("unused")
        void create(CreateNotificationRequest request) {
        }
    }
}

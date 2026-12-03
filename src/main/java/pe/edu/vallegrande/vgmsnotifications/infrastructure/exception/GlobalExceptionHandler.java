package pe.edu.vallegrande.vgmsnotifications.infrastructure.exception;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.reactive.resource.NoResourceFoundException;
import org.springframework.web.server.MethodNotAllowedException;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.server.NotAcceptableStatusException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.ServerWebInputException;
import org.springframework.web.server.UnsupportedMediaTypeStatusException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.BusinessValidationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ForbiddenOperationException;
import pe.edu.vallegrande.vgmsnotifications.domain.exception.ResourceNotFoundException;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Constants;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ApiResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ErrorResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.response.ValidationErrorResponse;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.exception.custom.ExternalServiceException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Único punto de traducción de errores a HTTP.
 *
 * <p>El código HTTP se decide por el tipo de excepción, nunca leyendo
 * {@code getMessage()}: 401 sin autenticación, 403 sin permiso, 404 recurso
 * inexistente o fuera del contexto autorizado y 422 datos de entrada inválidos
 * (SEC-017). Al log va solo contexto estable (tipo de error, regla, motivo,
 * método), nunca el texto ni el stack trace de la excepción, que pueden traer
 * datos de la petición o de la dependencia (SEC-018). Al cliente le llega un
 * código estable y un mensaje fijo, sin stack traces, nombres de servicios
 * internos, roles ni los valores que envió.</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String UNKNOWN = "-";
    private static final String FORBIDDEN_MESSAGE = "No cuenta con los permisos necesarios para esta operación";

    // ── Negocio ────────────────────────────────────────────────────────────

    /**
     * Las tres excepciones de dominio comparten el mismo contrato de respuesta
     * (código estable y mensaje fijo); solo cambia el estado, que se decide por
     * el tipo de la excepción, nunca por su mensaje.
     */
    @ExceptionHandler({ResourceNotFoundException.class, ForbiddenOperationException.class,
            BusinessValidationException.class})
    public ResponseEntity<ApiResponse<ErrorResponse>> handleBusiness(RuntimeException ex) {
        if (ex instanceof ResourceNotFoundException) {
            log.warn("Recurso no encontrado");
            return error(HttpStatus.NOT_FOUND, "NOT_FOUND", "La notificación solicitada no existe");
        }
        if (ex instanceof ForbiddenOperationException forbidden) {
            log.warn("Operación no permitida: {}", forbidden.getReason());
            return error(HttpStatus.FORBIDDEN, "FORBIDDEN", FORBIDDEN_MESSAGE);
        }
        // El texto sale del catálogo fijo de reglas; al log solo va el nombre de la regla.
        BusinessValidationException business = (BusinessValidationException) ex;
        log.warn("Regla de negocio incumplida: {}", business.getRule());
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "BUSINESS_RULE_VIOLATION", business.getRule().publicMessage());
    }

    // ── Seguridad ──────────────────────────────────────────────────────────

    /** Sin credenciales (401) o sin permiso (403): mismo contrato, estado según el tipo. */
    @ExceptionHandler({AccessDeniedException.class, AuthenticationCredentialsNotFoundException.class})
    public ResponseEntity<ApiResponse<ErrorResponse>> handleSecurity(RuntimeException ex) {
        if (ex instanceof AuthenticationCredentialsNotFoundException) {
            log.warn("Petición sin credenciales");
            return error(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "La petición no está autenticada");
        }
        log.warn("Acceso denegado por la política de seguridad");
        return error(HttpStatus.FORBIDDEN, "ACCESS_DENIED", FORBIDDEN_MESSAGE);
    }

    // ── Formato de entrada ────────────────────────────────────────────────

    /*
     * Validación: al cliente van la etiqueta pública del campo y el mensaje fijo
     * de su anotación (ver la clase anidada PublicValidationCatalog); al log, solo la etiqueta y
     * el tipo de regla (NotBlank, Size...), nunca un mensaje.
     */

    /**
     * Un solo handler para las tres formas en que Spring reporta validación (cuerpo
     * con {@code @Valid}, parámetros del método y restricciones sueltas): todas
     * responden 422 con la misma lista de {@code {field, message}}. Solo cambia
     * cómo se extrae cada error de campo ({@link #violations(Exception)}), que
     * se normaliza a un {@link FieldError} de Spring: campo, mensaje de la
     * anotación y regla, nunca el valor rechazado.
     */
    @ExceptionHandler({WebExchangeBindException.class, HandlerMethodValidationException.class,
            ConstraintViolationException.class})
    public ResponseEntity<ApiResponse<List<ValidationErrorResponse>>> handleValidation(Exception ex) {
        List<FieldError> violations = violations(ex);
        log.warn("Validación rechazada: {}", violations.stream()
                .map(violation -> rule(violation.getField(), violation.getCode())).toList());
        String message = ex instanceof WebExchangeBindException
                ? "La solicitud tiene campos inválidos"
                : "La solicitud tiene parámetros inválidos";
        return validationError(violations.stream()
                .map(violation -> publicError(violation.getField(), violation.getDefaultMessage())).toList(), message);
    }

    private static List<FieldError> violations(Exception ex) {
        if (ex instanceof WebExchangeBindException bind) {
            return bind.getBindingResult().getFieldErrors();
        }
        if (ex instanceof HandlerMethodValidationException method) {
            List<FieldError> result = new ArrayList<>();
            method.getAllValidationResults().forEach(validation -> {
                String parameter = validation.getMethodParameter().getParameterName();
                validation.getResolvableErrors().forEach(resolvable -> result.add(
                        violation(parameter, resolvable.getDefaultMessage(), lastCode(resolvable.getCodes()))));
            });
            return result;
        }
        return ((ConstraintViolationException) ex).getConstraintViolations().stream()
                .map(violation -> violation(fieldName(violation), violation.getMessage(), constraintName(violation)))
                .toList();
    }

    /** Error de campo sin el valor rechazado: solo el campo, la regla y el mensaje de su anotación. */
    private static FieldError violation(String field, String message, String code) {
        return new FieldError("request", field, null, false, new String[]{code}, null, message);
    }

    /**
     * Cuerpo ilegible o un dato que no se pudo convertir (por ejemplo, un id que
     * no es UUID): misma respuesta 422 con mensaje fijo.
     */
    @ExceptionHandler({ServerWebInputException.class, IllegalArgumentException.class})
    public ResponseEntity<ApiResponse<ErrorResponse>> handleInvalidInput(RuntimeException ex) {
        log.warn("Entrada inválida rechazada: {}", ex.getClass().getSimpleName());
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_INPUT",
                "Alguno de los datos enviados no es válido: revise el cuerpo y los parámetros");
    }

    // ── Protocolo HTTP ────────────────────────────────────────────────────

    /**
     * Ruta inexistente, método no soportado y tipos de contenido no soportados o
     * no aceptables: un solo handler, porque todos responden el estado que ya trae
     * la excepción con un mensaje fijo según ese estado.
     */
    @ExceptionHandler({NoResourceFoundException.class, MethodNotAllowedException.class,
            UnsupportedMediaTypeStatusException.class, NotAcceptableStatusException.class})
    public ResponseEntity<ApiResponse<ErrorResponse>> handleProtocol(ResponseStatusException ex) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        log.warn("Petición rechazada por el protocolo HTTP: {}", status.value());
        return error(status, PROTOCOL_CODES.getOrDefault(status, "HTTP_ERROR"),
                PROTOCOL_MESSAGES.getOrDefault(status, status.getReasonPhrase()));
    }

    private static final Map<HttpStatus, String> PROTOCOL_CODES = Map.of(
            HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
            HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
            HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
            HttpStatus.NOT_ACCEPTABLE, "NOT_ACCEPTABLE");

    private static final Map<HttpStatus, String> PROTOCOL_MESSAGES = Map.of(
            HttpStatus.NOT_FOUND, "La ruta solicitada no existe",
            HttpStatus.METHOD_NOT_ALLOWED, "El método no está soportado en esta ruta",
            HttpStatus.UNSUPPORTED_MEDIA_TYPE, "El tipo de contenido enviado no está soportado",
            HttpStatus.NOT_ACCEPTABLE, "No se puede responder en el formato solicitado");

    // ── Infraestructura ───────────────────────────────────────────────────

    /** {@code DuplicateKeyException} hereda de esta, así que el mismo manejador cubre ambas. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiResponse<ErrorResponse>> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Conflicto de integridad en base de datos: {}", ex.getClass().getSimpleName());
        return error(HttpStatus.CONFLICT, "DATA_INTEGRITY_CONFLICT", "El registro entra en conflicto con uno existente");
    }

    @ExceptionHandler(ExternalServiceException.class)
    public ResponseEntity<ApiResponse<ErrorResponse>> handleExternalService(ExternalServiceException ex) {
        log.error("Falla consultando {}: {}", ex.getService(), causeType(ex));
        return error(HttpStatus.BAD_GATEWAY, "EXTERNAL_SERVICE_ERROR",
                "Un servicio del que depende esta operación no respondió; intente nuevamente");
    }


    /**
     * Al log va contexto diagnóstico seguro: tipo de error, tipo de la causa
     * técnica, la operación (método y patrón de ruta, sin ids ni parámetros) y el
     * id de correlación para cruzarlo con el gateway. Al cliente, solo el mensaje
     * fijo y el mismo id de correlación en el encabezado de la respuesta.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<ErrorResponse>> handleGeneric(Exception ex, ServerWebExchange exchange) {
        log.error("Error inesperado: tipo={} causa={} operacion={} {} correlationId={}",
                ex.getClass().getName(), causeType(ex), method(exchange), routePattern(exchange),
                correlationId(exchange));
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", "Ocurrió un error inesperado");
    }

    private static String method(ServerWebExchange exchange) {
        return exchange != null && exchange.getRequest().getMethod() != null
                ? exchange.getRequest().getMethod().name() : UNKNOWN;
    }

    /** El patrón ({@code /api/v1/notifications/{id}}), no la ruta real: así no se registran ids. */
    private static String routePattern(ServerWebExchange exchange) {
        Object pattern = exchange != null ? exchange.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) : null;
        return pattern != null ? pattern.toString() : UNKNOWN;
    }

    /** Lo pone {@code CorrelationIdFilter} en la respuesta, ya validado. */
    private static String correlationId(ServerWebExchange exchange) {
        String value = exchange != null
                ? exchange.getResponse().getHeaders().getFirst(Constants.HEADER_CORRELATION_ID) : null;
        return value != null ? value : UNKNOWN;
    }

    /**
     * Tipo de la causa técnica, sin su mensaje ni su stack trace: estos pueden
     * traer URLs con parámetros, cabeceras o datos de la petición (SEC-018).
     */
    private static String causeType(Throwable ex) {
        Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
        return cause.getClass().getName();
    }

    private static ResponseEntity<ApiResponse<ErrorResponse>> error(HttpStatus status, String code, String message) {
        String safeMessage = message != null && !message.isBlank() ? message : status.getReasonPhrase();
        return ResponseEntity.status(status)
                .body(ApiResponse.error(new ErrorResponse(code, safeMessage), safeMessage));
    }

    private static ResponseEntity<ApiResponse<List<ValidationErrorResponse>>> validationError(
            List<ValidationErrorResponse> errors, String message) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(ApiResponse.error(errors, message));
    }

    private static ValidationErrorResponse publicError(String field, String annotationMessage) {
        return new ValidationErrorResponse(PublicValidationCatalog.label(field),
                PublicValidationCatalog.message(field, annotationMessage));
    }

    private static String rule(String field, String code) {
        return PublicValidationCatalog.label(field) + ":" + (code != null ? code : "invalid");
    }

    /** Spring ordena los códigos de lo más específico a lo más general; el último es la regla sola. */
    private static String lastCode(String[] codes) {
        return codes != null && codes.length > 0 ? codes[codes.length - 1] : null;
    }

    private static String constraintName(ConstraintViolation<?> violation) {
        return violation.getConstraintDescriptor() != null
                ? violation.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName()
                : null;
    }

    /** Solo el nombre del campo: la ruta completa ({@code findMine.limit}) revela nombres de métodos. */
    private static String fieldName(ConstraintViolation<?> violation) {
        String field = null;
        if (violation.getPropertyPath() != null) {
            for (Path.Node node : violation.getPropertyPath()) {
                field = node.getName();
            }
        }
        return field;
    }

    /**
     * Traduce los errores de Bean Validation a lo que puede ver el cliente.
     *
     * <p>Cada campo que se valida tiene una etiqueta pública (no sale el nombre
     * técnico de la propiedad ni la ruta del parámetro) y sus mensajes son los
     * textos fijos escritos en las anotaciones de los DTO. Un campo que no está en
     * el catálogo sale con una etiqueta y un mensaje genéricos, así que ningún
     * texto armado por el framework, que podría incluir el valor recibido, llega a
     * la respuesta.</p>
     */
    static final class PublicValidationCatalog {

        static final String GENERIC_FIELD = "dato";
        static final String GENERIC_MESSAGE = "El dato enviado no es válido";

        /** Propiedad o parámetro validado → etiqueta pública. */
        private static final Map<String, String> LABELS = Map.ofEntries(
                // Crear notificación
                Map.entry("type", "tipo"),
                Map.entry("title", "título"),
                Map.entry("message", "mensaje"),
                Map.entry("severity", "severidad"),
                Map.entry("sourceService", "servicio de origen"),
                Map.entry("referenceId", "referencia"),
                Map.entry("targetRoles", "roles destino"),
                Map.entry("targetUserId", "usuario destino"),
                // Reportar actividad
                Map.entry("action", "acción"),
                Map.entry("entity", "tipo de registro"),
                Map.entry("entityId", "referencia del registro"),
                Map.entry("entityLabel", "nombre del registro"),
                // Correo de bienvenida
                Map.entry("email", "correo"),
                Map.entry("fullName", "nombre"),
                Map.entry("username", "usuario"),
                // Parámetros de consulta
                Map.entry("limit", "cantidad"),
                Map.entry("id", "id"));

        private PublicValidationCatalog() {
        }

        /** Etiqueta pública del campo; {@code targetRoles[2]} se trata como {@code targetRoles}. */
        static String label(String field) {
            String key = propertyName(field);
            return key == null ? GENERIC_FIELD : LABELS.getOrDefault(key, GENERIC_FIELD);
        }

        /**
         * El mensaje de la anotación solo sale si el campo es del catálogo, cuyos
         * DTO declaran todos un {@code message} fijo; si no, el genérico.
         */
        static String message(String field, String annotationMessage) {
            String key = propertyName(field);
            boolean known = key != null && LABELS.containsKey(key);
            return known && annotationMessage != null && !annotationMessage.isBlank()
                    ? annotationMessage
                    : GENERIC_MESSAGE;
        }

        private static String propertyName(String field) {
            if (field == null || field.isBlank()) {
                return null;
            }
            int bracket = field.indexOf('[');
            return bracket >= 0 ? field.substring(0, bracket) : field;
        }
    }
}

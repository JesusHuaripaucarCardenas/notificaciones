package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.in.rest.dto.request;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class CreateNotificationRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private static CreateNotificationRequest request(String severity, List<String> roles) {
        return new CreateNotificationRequest(
                "MANUAL", "Aviso", "Mensaje", severity, "ms-notifications", "ref-1", roles, null);
    }

    private static String onlyField(Set<ConstraintViolation<CreateNotificationRequest>> violations) {
        assertThat(violations).hasSize(1);
        return violations.iterator().next().getPropertyPath().toString();
    }

    @Test
    @DisplayName("un request válido no produce violaciones")
    void validRequest() {
        assertThat(validator.validate(request("WARNING", List.of("ADMIN")))).isEmpty();
    }

    @Test
    @DisplayName("severity nula o vacía es válida: el caso de uso aplica INFO")
    void blankSeverityIsValid() {
        assertThat(validator.validate(request(null, List.of("ADMIN")))).isEmpty();
        assertThat(validator.validate(request(" ", List.of("ADMIN")))).isEmpty();
    }

    @Test
    @DisplayName("severity se acepta sin distinguir mayúsculas")
    void severityIsCaseInsensitive() {
        assertThat(validator.validate(request("critical", List.of("ADMIN")))).isEmpty();
    }

    @Test
    @DisplayName("severity desconocida se rechaza")
    void unknownSeverityIsRejected() {
        assertThat(onlyField(validator.validate(request("URGENTE", List.of("ADMIN"))))).isEqualTo("severity");
    }

    @Test
    @DisplayName("cada rol de la lista se valida por separado y el error dice cuál")
    void unknownRoleIsRejectedElementByElement() {
        String field = onlyField(validator.validate(request("INFO", List.of("ADMIN", "ENFERMERO"))));

        assertThat(field).startsWith("targetRoles[1]");
    }

    @Test
    @DisplayName("un rol nulo dentro de la lista se rechaza")
    void nullRoleIsRejected() {
        assertThat(validator.validate(request("INFO", Arrays.asList("ADMIN", null)))).isNotEmpty();
    }

    @Test
    @DisplayName("SUPER_ADMIN no es un rol destino: administra la plataforma, no una sede")
    void superAdminIsNotATarget() {
        assertThat(validator.validate(request("INFO", List.of("SUPER_ADMIN")))).hasSize(1);
    }

    @Test
    @DisplayName("los roles se aceptan sin distinguir mayúsculas ni espacios")
    void rolesAreCaseInsensitive() {
        assertThat(validator.validate(request("INFO", List.of(" admin ", "Doctor")))).isEmpty();
    }

    @Test
    @DisplayName("la lista de roles vacía la rechaza @NotEmpty")
    void emptyRolesRejected() {
        assertThat(validator.validate(request("INFO", List.of()))).hasSize(1);
    }

    @Test
    @DisplayName("faltar título, mensaje, tipo u origen produce una violación por campo")
    void missingMandatoryFields() {
        CreateNotificationRequest incomplete =
                new CreateNotificationRequest(" ", " ", " ", "INFO", " ", null, List.of("ADMIN"), null);

        assertThat(validator.validate(incomplete)).hasSize(4);
    }
}

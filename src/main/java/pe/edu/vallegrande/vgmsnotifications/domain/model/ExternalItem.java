package pe.edu.vallegrande.vgmsnotifications.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.NotificationType;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.Severity;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceService;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Item genérico traído de otro microservicio (specialties/therapies/consultations)
 * para detectar novedades por fecha de creación.
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class ExternalItem {

    private final String id;

    /** organizationId que informe el microservicio de origen (puede venir nulo). */
    private final String organizationId;

    private final String label;

    private final LocalDateTime createdAt;

    /** Lo que se muestra cuando una atención no informa el paciente. */
    public static final String UNKNOWN_PATIENT = "Paciente";
    /** Lo que se muestra cuando una atención no tiene médico asignado. */
    public static final String NO_DOCTOR_ASSIGNED = "Sin médico asignado";
    private static final String LABEL_SEPARATOR = " · ";

    /**
     * Etiqueta de una atención (terapia o consulta): "paciente · médico",
     * completando el que falte. Si no llega ninguno de los dos, la frase
     * genérica que indique la fuente.
     */
    public static String attentionLabel(String patientName, String doctorName, String fallback) {
        boolean noPatient = isBlank(patientName);
        boolean noDoctor = isBlank(doctorName);
        if (noPatient && noDoctor) {
            return fallback;
        }
        return (noPatient ? UNKNOWN_PATIENT : patientName) + LABEL_SEPARATOR
                + (noDoctor ? NO_DOCTOR_ASSIGNED : doctorName);
    }

    /** Aviso informativo de un item nuevo de la fuente, para la audiencia indicada. */
    public Notification toNewItemNotification(String sweptOrganizationId, NotificationType type, String title,
                                              SourceService source, List<String> audience) {
        return Notification.create()
                .type(type.getCode())
                .title(title)
                .message(label + ".")
                .severity(Severity.INFO)
                .sourceService(source.getCode())
                .organizationId(Notification.organizationOf(organizationId, sweptOrganizationId))
                .referenceId(id)
                .targetRoles(audience)
                .build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

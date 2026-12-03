package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.appointments.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.model.AppointmentSnapshot;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceDate;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.appointments.dto.AppointmentPayload;

import java.util.ArrayList;
import java.util.List;

/** Traduce la respuesta de ms-appointments a citas del dominio. */
@Slf4j
@Component
@RequiredArgsConstructor
public class AppointmentClientMapper {

    /** Campo con la lista en una respuesta paginada de Spring ({@code Page}). */
    private static final String PAGE_FIELD = "content";
    /** Campo con la lista en una respuesta envuelta ({@code {data: [...]}}). */
    private static final String WRAPPER_FIELD = "data";

    private final ObjectMapper objectMapper;

    /**
     * Acepta las tres formas de respuesta vistas en la plataforma: paginada
     * ({@code content}), envuelta ({@code data}) o el arreglo pelado. Una cita
     * con formato inesperado se descarta sin perder el resto del lote.
     */
    public List<AppointmentSnapshot> toSnapshots(JsonNode body) {
        JsonNode items = body == null ? null
                : body.has(PAGE_FIELD) ? body.get(PAGE_FIELD)
                : body.has(WRAPPER_FIELD) ? body.get(WRAPPER_FIELD)
                : body;
        List<AppointmentSnapshot> snapshots = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return snapshots;
        }
        for (JsonNode item : items) {
            try {
                AppointmentSnapshot snapshot = toSnapshot(objectMapper.treeToValue(item, AppointmentPayload.class));
                if (snapshot != null) {
                    snapshots.add(snapshot);
                }
            } catch (Exception error) {
                log.warn("Cita descartada por formato inesperado: {}", error.getClass().getSimpleName());
            }
        }
        return snapshots;
    }

    /** @return la cita, o {@code null} si la carga no trae un id utilizable. */
    public AppointmentSnapshot toSnapshot(AppointmentPayload payload) {
        if (payload == null || payload.id() == null || payload.id().isBlank()) {
            return null;
        }
        return AppointmentSnapshot.builder()
                .id(payload.id())
                .appointmentCode(payload.appointmentCode())
                .organizationId(payload.organizationId())
                .doctorId(payload.doctorId())
                .doctorName(payload.doctorName())
                .specialtyId(payload.specialtyId())
                .specialtyName(payload.specialtyName())
                .patientName(payload.patientName())
                .appointmentDate(SourceDate.parseDate(payload.appointmentDate()))
                .appointmentTime(SourceDate.parseTime(payload.appointmentTime()))
                .status(payload.status())
                .createdAt(SourceDate.parseDateTime(payload.createdAt()))
                .build();
    }
}

package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.consultations.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.model.ExternalItem;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceDate;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.consultations.dto.ConsultationPayload;

import java.util.ArrayList;
import java.util.List;

/** Traduce la respuesta del servicio de consultas a items del dominio. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConsultationClientMapper {

    /** Campo con la lista en una respuesta paginada de Spring ({@code Page}). */
    private static final String PAGE_FIELD = "content";
    /** Campo con la lista en una respuesta envuelta ({@code {data: [...]}}). */
    private static final String WRAPPER_FIELD = "data";

    private static final String FALLBACK_LABEL = "Nueva consulta registrada";

    private final ObjectMapper objectMapper;

    /**
     * Acepta la respuesta paginada ({@code content}), envuelta ({@code data}) o
     * el arreglo pelado. Un registro con formato inesperado se descarta sin
     * perder el resto del lote.
     */
    public List<ExternalItem> toItems(JsonNode body) {
        JsonNode items = body == null ? null
                : body.has(PAGE_FIELD) ? body.get(PAGE_FIELD)
                : body.has(WRAPPER_FIELD) ? body.get(WRAPPER_FIELD)
                : body;
        List<ExternalItem> result = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return result;
        }
        for (JsonNode item : items) {
            try {
                ExternalItem externalItem = toItem(objectMapper.treeToValue(item, ConsultationPayload.class));
                if (externalItem != null) {
                    result.add(externalItem);
                }
            } catch (Exception error) {
                log.warn("Registro de consultas descartado por formato inesperado: {}", error.getClass().getSimpleName());
            }
        }
        return result;
    }

    /** @return el item, o {@code null} si la carga no trae un id utilizable. */
    public ExternalItem toItem(ConsultationPayload payload) {
        if (payload == null || isBlank(payload.id())) {
            return null;
        }
        return ExternalItem.builder()
                .id(payload.id())
                .organizationId(isBlank(payload.organizationId()) ? null : payload.organizationId())
                .label(ExternalItem.attentionLabel(payload.patientName(), payload.medicName(), FALLBACK_LABEL))
                .createdAt(SourceDate.parseDateTime(payload.createdAt()))
                .build();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

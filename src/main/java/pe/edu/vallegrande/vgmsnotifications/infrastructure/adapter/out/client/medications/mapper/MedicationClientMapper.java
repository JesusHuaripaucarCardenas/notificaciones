package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.model.MedicationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications.dto.MedicationPayload;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.SourceDate;

import java.util.ArrayList;
import java.util.List;

/**
 * Traduce la respuesta del inventario a fotos de stock del dominio. Entiende
 * los dos contratos que conviven: el de ms-inventory ({@code /overview}, con el
 * stock y el lote FEFO anidados) y el plano de ms-medications.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MedicationClientMapper {

    /** Campo con la lista en una respuesta paginada de Spring ({@code Page}). */
    private static final String PAGE_FIELD = "content";
    /** Campo con la lista en una respuesta envuelta ({@code {data: [...]}}). */
    private static final String WRAPPER_FIELD = "data";

    private final ObjectMapper objectMapper;

    /**
     * Acepta la respuesta paginada ({@code content}), envuelta ({@code data}) o
     * el arreglo pelado; descarta lo que no se pueda leer sin perder el lote.
     */
    public List<MedicationSnapshot> toSnapshots(JsonNode body) {
        JsonNode items = body == null ? null
                : body.has(PAGE_FIELD) ? body.get(PAGE_FIELD)
                : body.has(WRAPPER_FIELD) ? body.get(WRAPPER_FIELD)
                : body;
        List<MedicationSnapshot> snapshots = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return snapshots;
        }
        for (JsonNode item : items) {
            MedicationSnapshot snapshot = toSnapshot(item);
            if (snapshot != null) {
                snapshots.add(snapshot);
            }
        }
        return snapshots;
    }

    /** @return la foto de stock, o {@code null} si la carga no es utilizable. */
    public MedicationSnapshot toSnapshot(MedicationPayload payload) {
        if (payload == null || isBlank(payload.id())) {
            return null;
        }
        return MedicationSnapshot.builder()
                .id(payload.id())
                .organizationId(blankToNull(payload.organizationId()))
                .name(payload.resolvedName())
                .stock(payload.stock())
                .minStock(payload.minStock())
                .expirationDate(SourceDate.parseDate(payload.expirationDate()))
                .batchNumber(blankToNull(payload.batchNumber()))
                .status(blankToNull(payload.status()))
                .build();
    }

    /** Convierte un JsonNode proveniente de ms-inventory (/overview) o ms-medications plano. */
    public MedicationSnapshot toSnapshot(JsonNode node) {
        if (node == null) {
            return null;
        }
        if (node.has("stock") && node.get("stock").isObject()) {
            JsonNode stockObj = node.get("stock");
            JsonNode itemObj = stockObj.has("item") ? stockObj.get("item") : null;
            String id = itemObj != null && itemObj.hasNonNull("id") ? itemObj.get("id").asText() : null;
            if (isBlank(id) && itemObj != null && itemObj.hasNonNull("itemId")) {
                id = itemObj.get("itemId").asText();
            }
            if (isBlank(id)) {
                return null;
            }
            String orgId = itemObj != null && itemObj.hasNonNull("organizationId") ? itemObj.get("organizationId").asText() : null;
            String name = itemObj != null && itemObj.hasNonNull("name") ? itemObj.get("name").asText() : null;
            Integer minStock = itemObj != null && itemObj.hasNonNull("minStock") ? itemObj.get("minStock").asInt() : null;
            Integer stock = stockObj.hasNonNull("availableStock") ? stockObj.get("availableStock").asInt()
                    : stockObj.hasNonNull("totalStock") ? stockObj.get("totalStock").asInt() : null;

            JsonNode fefo = stockObj.has("fefoLot") ? stockObj.get("fefoLot") : null;
            String expDate = fefo != null && fefo.hasNonNull("expirationDate") ? fefo.get("expirationDate").asText() : null;
            String batch = fefo != null && fefo.hasNonNull("lotNumber") ? fefo.get("lotNumber").asText() : null;

            return MedicationSnapshot.builder()
                    .id(id)
                    .organizationId(blankToNull(orgId))
                    .name(name)
                    .stock(stock)
                    .minStock(minStock)
                    .expirationDate(SourceDate.parseDate(expDate))
                    .batchNumber(blankToNull(batch))
                    .status("active")
                    .build();
        }
        try {
            MedicationPayload payload = objectMapper.treeToValue(node, MedicationPayload.class);
            return toSnapshot(payload);
        } catch (Exception error) {
            log.warn("Medicamento descartado por formato desconocido: {}", error.getClass().getSimpleName());
            return null;
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private String blankToNull(String value) {
        return isBlank(value) ? null : value;
    }
}

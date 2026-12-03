package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.consultations.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.model.ExternalItem;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.consultations.dto.ConsultationPayload;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ConsultationClientMapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ConsultationClientMapper mapper = new ConsultationClientMapper(objectMapper);

    private JsonNode json(String raw) throws Exception {
        return objectMapper.readTree(raw);
    }

    @Test
    @DisplayName("lee la respuesta paginada, envuelta o pelada, e ignora campos desconocidos")
    void readsEveryEnvelope() throws Exception {
        String item = "{\"id\":\"1\",\"organizationId\":\"org-1\",\"campoNuevo\":\"x\","
                + "\"createdAt\":\"2026-03-01T10:15:30\"}";

        assertThat(mapper.toItems(json("{\"content\":[" + item + "]}"))).hasSize(1);
        assertThat(mapper.toItems(json("{\"data\":[" + item + "]}"))).hasSize(1);
        assertThat(mapper.toItems(json("[" + item + "]"))).hasSize(1);
        assertThat(mapper.toItems(null)).isEmpty();
        assertThat(mapper.toItems(json("{\"data\":null}"))).isEmpty();
    }

    @Test
    @DisplayName("el item conserva organización y fecha de creación")
    void keepsOrganizationAndDate() throws Exception {
        List<ExternalItem> items = mapper.toItems(json(
                "[{\"id\":\"1\",\"organizationId\":\"org-1\",\"createdAt\":\"2026-03-01T10:15:30\"}]"));

        assertThat(items.get(0).getOrganizationId()).isEqualTo("org-1");
        assertThat(items.get(0).getCreatedAt()).isNotNull();
    }

    @Test
    @DisplayName("la etiqueta es paciente · médico, con repliegues cuando falta alguno")
    void personLabel() {
        assertThat(mapper.toItem(new ConsultationPayload("1", null, "Ana Pérez", "Dr. Ruiz", null)).getLabel())
                .isEqualTo("Ana Pérez · Dr. Ruiz");
        assertThat(mapper.toItem(new ConsultationPayload("1", null, "Ana Pérez", null, null)).getLabel())
                .isEqualTo("Ana Pérez · Sin médico asignado");
        assertThat(mapper.toItem(new ConsultationPayload("1", null, null, null, null)).getLabel())
                .startsWith("Nueva");
    }

    @Test
    @DisplayName("un registro sin id se descarta")
    void itemWithoutIdIsDiscarded() {
        assertThat(mapper.toItem(new ConsultationPayload(" ", null, null, null, null))).isNull();
        assertThat(mapper.toItem(null)).isNull();
    }
}

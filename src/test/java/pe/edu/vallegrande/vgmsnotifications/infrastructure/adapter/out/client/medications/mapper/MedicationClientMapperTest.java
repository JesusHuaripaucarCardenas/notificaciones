package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.model.MedicationSnapshot;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.medications.dto.MedicationPayload;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MedicationClientMapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final MedicationClientMapper mapper = new MedicationClientMapper(objectMapper);

    private JsonNode json(String raw) throws Exception {
        return objectMapper.readTree(raw);
    }

    @Test
    @DisplayName("lee el contrato plano de ms-medications en sus tres envolturas")
    void readsFlatContractInEveryEnvelope() throws Exception {
        String item = "{\"id\":\"1\",\"commercialName\":\"Paracetamol\",\"stock\":3,\"minStock\":5}";

        assertThat(mapper.toSnapshots(json("{\"content\":[" + item + "]}"))).hasSize(1);
        assertThat(mapper.toSnapshots(json("{\"data\":[" + item + "]}"))).hasSize(1);
        assertThat(mapper.toSnapshots(json("[" + item + "]"))).hasSize(1);
    }

    @Test
    @DisplayName("lee el contrato /overview de ms-inventory, con stock y lote FEFO anidados")
    void readsInventoryOverview() throws Exception {
        List<MedicationSnapshot> snapshots = mapper.toSnapshots(json("""
                [{"stock":{"item":{"id":"m-1","organizationId":"org-1","name":"Amoxicilina","minStock":4},
                           "availableStock":2,
                           "fefoLot":{"expirationDate":"2026-12-31","lotNumber":"L-9"}}}]
                """));

        assertThat(snapshots).hasSize(1);
        MedicationSnapshot snapshot = snapshots.get(0);
        assertThat(snapshot.getId()).isEqualTo("m-1");
        assertThat(snapshot.getOrganizationId()).isEqualTo("org-1");
        assertThat(snapshot.getStock()).isEqualTo(2);
        assertThat(snapshot.getBatchNumber()).isEqualTo("L-9");
        assertThat(snapshot.isLowStock()).isTrue();
    }

    @Test
    @DisplayName("una respuesta sin lista, o items sin id, devuelven vacío en vez de reventar")
    void emptyWhenNothingUsable() throws Exception {
        assertThat(mapper.toSnapshots(null)).isEmpty();
        assertThat(mapper.toSnapshots(json("{\"total\":0}"))).isEmpty();
        assertThat(mapper.toSnapshots(json("[{\"stock\":{\"item\":{}}}]"))).isEmpty();
        assertThat(mapper.toSnapshot(new MedicationPayload(null, null, "X", null, 1, 2, null, null, null))).isNull();
    }

    @Test
    @DisplayName("el nombre comercial manda sobre el genérico, y sin ninguno se usa el texto por defecto")
    void nameFallbacks() {
        MedicationSnapshot commercial = mapper.toSnapshot(
                new MedicationPayload("1", "org-1", "Panadol", "Paracetamol", 3, 5, "2026-12-31", "L1", "ACTIVE"));
        MedicationSnapshot generic = mapper.toSnapshot(
                new MedicationPayload("1", null, " ", "Paracetamol", 9, 5, null, null, null));
        MedicationSnapshot unnamed = mapper.toSnapshot(
                new MedicationPayload("1", null, null, null, 9, 5, null, null, null));

        assertThat(commercial.getName()).isEqualTo("Panadol");
        assertThat(generic.getName()).isEqualTo("Paracetamol");
        assertThat(unnamed.displayName()).isEqualTo("medicamento sin nombre");
    }
}

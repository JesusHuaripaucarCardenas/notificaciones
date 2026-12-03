package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.appointments.mapper;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import pe.edu.vallegrande.vgmsnotifications.domain.model.AppointmentSnapshot;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AppointmentClientMapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AppointmentClientMapper mapper = new AppointmentClientMapper(objectMapper);

    @Test
    @DisplayName("traduce la cita paginada con su doctor, su organización y su fecha en UTC")
    void readsPagedAppointments() throws Exception {
        List<AppointmentSnapshot> appointments = mapper.toSnapshots(objectMapper.readTree("""
                {"content":[{"id":"c-1","appointmentCode":"CIT-1","organizationId":"org-1","doctorId":"d-1",
                             "patientName":"Ana","createdAt":"2026-03-01T10:15:30-05:00"},
                            {"id":" "}]}
                """));

        assertThat(appointments).hasSize(1);
        AppointmentSnapshot appointment = appointments.get(0);
        assertThat(appointment.getDoctorId()).isEqualTo("d-1");
        assertThat(appointment.getOrganizationId()).isEqualTo("org-1");
        assertThat(appointment.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 3, 1, 15, 15, 30));
    }

    @Test
    @DisplayName("una respuesta vacía o nula no revienta")
    void emptyResponses() throws Exception {
        assertThat(mapper.toSnapshots(null)).isEmpty();
        assertThat(mapper.toSnapshots(objectMapper.readTree("{}"))).isEmpty();
        assertThat(mapper.toSnapshot(null)).isNull();
    }
}

package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ActivityEntityTest {

    @Test
    @DisplayName("el título concuerda en género con el registro")
    void titleAgreesInGender() {
        assertThat(ActivityAction.CREATED.title(ActivityEntity.MEDICATION)).isEqualTo("Nuevo medicamento");
        assertThat(ActivityAction.CREATED.title(ActivityEntity.SPECIALTY)).isEqualTo("Nueva especialidad");
        assertThat(ActivityAction.UPDATED.title(ActivityEntity.THERAPY)).isEqualTo("Terapia actualizada");
        assertThat(ActivityAction.DEACTIVATED.title(ActivityEntity.PRODUCT)).isEqualTo("Producto dado de baja");
        assertThat(ActivityAction.RESTORED.title(ActivityEntity.APPOINTMENT)).isEqualTo("Cita reactivada");
    }

    @Test
    @DisplayName("el tipo guardado combina registro y acción")
    void typeCombinesEntityAndAction() {
        assertThat(ActivityEntity.MEDICATION.typeFor(ActivityAction.CREATED)).isEqualTo("ACTIVITY_MEDICATION_CREATED");
    }

    @Test
    @DisplayName("cada registro sabe su artículo, su origen y su audiencia")
    void entityKnowsArticleSourceAndAudience() {
        assertThat(ActivityEntity.SPECIALTY.getArticle()).isEqualTo("la");
        assertThat(ActivityEntity.MEDICATION.getArticle()).isEqualTo("el");
        assertThat(ActivityEntity.TREATMENT.getSource()).isEqualTo(SourceService.SPECIALTIES);
        assertThat(ActivityEntity.APPOINTMENT.getAudience()).isEqualTo(Constants.SCHEDULE_AUDIENCE);
        assertThat(ActivityEntity.DONATION.getAudience())
                .containsExactlyInAnyOrder(Constants.ROLE_MANAGER, Constants.ROLE_ADMIN, Constants.ROLE_CASHIER);
        assertThat(ActivityEntity.DONATION.getSource()).isEqualTo(SourceService.DONATIONS);
        assertThat(ActivityEntity.PRODUCT.getSource()).isEqualTo(SourceService.PRODUCTS);
        assertThat(ActivityAction.CREATED.title(ActivityEntity.DONATION)).isEqualTo("Nueva donación");
        assertThat(ActivityAction.REVOKED.title(ActivityEntity.DONATION)).isEqualTo("Donación revocada");
    }
}

package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import java.util.List;

/**
 * Sobre qué registro se actuó. Cada entrada sabe cómo se nombra en castellano,
 * de qué microservicio viene y a quién le interesa enterarse.
 *
 * <p>La audiencia es la misma que usa el barrido automático (ver
 * {@link Constants}): quien recibe el aviso es quien puede entrar al módulo
 * donde se actúa sobre ese registro.</p>
 */
public enum ActivityEntity {

    MEDICATION(SourceService.MEDICATIONS, "medicamento", false, Constants.INVENTORY_AUDIENCE),
    MEDICATION_BATCH(SourceService.MEDICATIONS, "lote", false, Constants.INVENTORY_AUDIENCE),
    PRODUCT(SourceService.PRODUCTS, "producto", false, Constants.PRODUCTS_AUDIENCE),
    /** Donación de productos o medicamentos a un paciente; se nombra por su ticket, no por el paciente. */
    DONATION(SourceService.DONATIONS, "donación", true, Constants.DONATIONS_AUDIENCE),
    SPECIALTY(SourceService.SPECIALTIES, "especialidad", true, Constants.CATALOG_AUDIENCE),
    /** Los tratamientos los publica ms-specialties, bajo /api/v1/specialties/treatments. */
    TREATMENT(SourceService.SPECIALTIES, "tratamiento", false, Constants.CATALOG_AUDIENCE),
    THERAPY(SourceService.THERAPIES, "terapia", true, Constants.CATALOG_AUDIENCE),
    CONSULTATION(SourceService.CONSULTATIONS, "consulta", true, Constants.CLINICAL_AUDIENCE),
    APPOINTMENT(SourceService.APPOINTMENTS, "cita", true, Constants.SCHEDULE_AUDIENCE),
    PATIENT(SourceService.CONSULTATIONS, "paciente", false, Constants.CLINICAL_AUDIENCE),
    /**
     * Historia clínica. La reporta el backend de historia médica (no el front)
     * en cuanto se guarda, con el token de quien la hizo; se nombra por su
     * número (HC-00000012), nunca por el paciente.
     */
    MEDICAL_HISTORY(SourceService.MEDICAL_HISTORY, "historia médica", true, Constants.MEDICAL_HISTORY_AUDIENCE);

    private final SourceService source;
    private final String label;
    private final boolean feminine;
    private final List<String> audience;

    ActivityEntity(SourceService source, String label, boolean feminine, List<String> audience) {
        this.source = source;
        this.label = label;
        this.feminine = feminine;
        this.audience = audience;
    }

    public SourceService getSource() {
        return source;
    }

    /** Cómo se llama en castellano, en minúscula y singular: "medicamento". */
    public String getLabel() {
        return label;
    }

    /** Para concordar los textos: "Nueva especialidad" frente a "Nuevo medicamento". */
    public boolean isFeminine() {
        return feminine;
    }

    /** Roles a los que se dirige el aviso. */
    public List<String> getAudience() {
        return audience;
    }

    /** Artículo determinado que le corresponde: "el medicamento", "la especialidad". */
    public String getArticle() {
        return feminine ? "la" : "el";
    }

    /** Valor que se guarda en la columna {@code type}: ACTIVITY_MEDICATION_CREATED. */
    public String typeFor(ActivityAction action) {
        return "ACTIVITY_" + name() + "_" + action.name();
    }
}

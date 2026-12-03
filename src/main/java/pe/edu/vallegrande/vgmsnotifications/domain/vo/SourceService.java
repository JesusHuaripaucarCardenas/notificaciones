package pe.edu.vallegrande.vgmsnotifications.domain.vo;

/** Microservicios de los que puede venir una notificación. */
public enum SourceService {

    MEDICATIONS("ms-medications"),
    SPECIALTIES("ms-specialties"),
    THERAPIES("ms-therapies"),
    CONSULTATIONS("ms-consultation"),
    APPOINTMENTS("ms-appointments"),
    PRODUCTS("ms-products"),
    DONATIONS("ms-donation"),
    /** Historias clínicas: las avisa el propio vg-ms-medical-history en cuanto cambian. */
    MEDICAL_HISTORY("ms-medical-history");

    private final String code;

    SourceService(String code) {
        this.code = code;
    }

    /** Valor que se guarda en la columna {@code source_service}. */
    public String getCode() {
        return code;
    }
}

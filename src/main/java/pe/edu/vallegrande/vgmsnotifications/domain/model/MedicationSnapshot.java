package pe.edu.vallegrande.vgmsnotifications.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import java.time.LocalDate;

/** Foto del stock de un medicamento tal como lo informa ms-medications. */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class MedicationSnapshot {

    /** Mínimo de stock que se asume cuando la fuente no informa uno. */
    public static final int DEFAULT_MIN_STOCK = 10;

    private final String id;

    /** organizationId que informe ms-medications (puede venir nulo). */
    private final String organizationId;

    private final String name;

    private final Integer stock;

    private final Integer minStock;

    /** Formato "yyyy-MM-dd". */
    private final LocalDate expirationDate;

    private final String batchNumber;

    private final String status;

    public boolean isLowStock() {
        if (stock == null) {
            return false;
        }
        if (minStock != null && minStock > 0) {
            return stock <= minStock;
        }
        return stock <= DEFAULT_MIN_STOCK;
    }

    public String displayName() {
        return name != null && !name.isBlank() ? name : "medicamento sin nombre";
    }
}

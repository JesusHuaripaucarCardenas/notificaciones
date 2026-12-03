package pe.edu.vallegrande.vgmsnotifications.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

/**
 * Una organización (tenant) tal como la declara Keycloak.
 *
 * <p>El identificador que importa aquí no es el de Keycloak sino el de la
 * aplicación: Keycloak lo guarda como atributo {@code internalId} de la
 * organización, y es el mismo valor que viaja en el claim
 * {@code organizationId} de cada usuario y en la columna
 * {@code organization_id} de las notificaciones.</p>
 */
@Getter
@Builder(toBuilder = true)
@AllArgsConstructor
public class OrganizationSnapshot {

    /** Id de la organización en la aplicación (atributo {@code internalId} en Keycloak). */
    private final String id;

    /** Alias corto, útil para los logs. */
    private final String alias;

    /** Nombre legible. */
    private final String name;

    /** Sin {@code internalId} no hay forma de cruzarla con las notificaciones. */
    public boolean isIdentifiable() {
        return id != null && !id.isBlank();
    }

    /** Etiqueta para los mensajes del log. */
    public String describe() {
        return (name == null || name.isBlank() ? alias : name) + " (" + id + ")";
    }
}

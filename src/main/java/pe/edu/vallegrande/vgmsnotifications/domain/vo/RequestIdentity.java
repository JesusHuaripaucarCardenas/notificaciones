package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import java.util.List;

/**
 * Identidad resuelta desde el JWT de la petición.
 *
 * @param userId            subject del token (id del usuario en Keycloak). Es la
 *                          clave con la que se guarda "leído por" en {@code read_by},
 *                          y la que usa el front para saber si ya leyó algo.
 * @param targetUserIds     todos los identificadores con los que otro microservicio
 *                          puede haber dirigido una notificación a esta persona: el
 *                          {@code sub} de Keycloak y el {@code userId} de vg-ms-users.
 *                          Son distintos y conviven: ms-appointments guarda el segundo
 *                          en {@code doctorId}, mientras que vg-ms-users no expone la
 *                          equivalencia en su API ({@code keycloakUserId} va
 *                          {@code @JsonIgnore}). Aceptar ambos evita depender de esa
 *                          traducción.
 * @param notificationRoles roles por los que este usuario recibe notificaciones;
 *                          vacío = no recibe ninguna (SUPER_ADMIN)
 * @param organizationId    tenant al que queda acotada la petición ({@code null} = todas, solo SUPER_ADMIN)
 * @param displayName       nombre y apellidos con los que se le atribuye una acción
 *                          ("Geovani Sandoval Rosales"), tomado de los claims del
 *                          token y nunca del cuerpo de la petición: así nadie puede
 *                          reportar una acción firmándola con otro nombre.
 * @param mainRole          rol con el que se muestra ("con el rol DOCTOR"). Uno solo,
 *                          el de mayor alcance de los que tenga.
 */
public record RequestIdentity(
        String userId,
        List<String> targetUserIds,
        List<String> notificationRoles,
        String organizationId,
        String displayName,
        String mainRole) {

    /**
     * Si esta persona participa de las notificaciones. Falso solo para
     * SUPER_ADMIN, que no recibe ni lee ninguna (ver
     * {@code AuthenticationContext#notificationRoles}).
     */
    public boolean receivesNotifications() {
        return notificationRoles != null && !notificationRoles.isEmpty();
    }

    /**
     * Si actúa sobre toda la plataforma y no sobre una organización: solo
     * SUPER_ADMIN, que es el único que llega sin {@code organizationId}.
     */
    public boolean actsOnWholePlatform() {
        return organizationId == null && Constants.ROLE_SUPER_ADMIN.equals(mainRole);
    }
}

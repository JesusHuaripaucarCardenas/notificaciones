package pe.edu.vallegrande.vgmsnotifications.application.dto.request;

import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityAction;
import pe.edu.vallegrande.vgmsnotifications.domain.vo.ActivityEntity;

/**
 * Actividad que la aplicación registra: qué hizo la persona y sobre qué
 * registro, ya validada en formato y normalizada por el adaptador REST.
 *
 * <p>No lleva quién lo hizo, ni a qué organización pertenece, ni a qué roles
 * avisar. Esos tres datos los pone el servidor a partir del token de quien
 * llama, que es lo que hace imposible firmar una acción con otro nombre o
 * colarla en otra organización.</p>
 *
 * @param action      acción realizada
 * @param entity      tipo de registro afectado
 * @param entityId    referencia del registro, o {@code null} si no se envió
 * @param entityLabel nombre visible del registro
 */
public record ReportActivityRequest(ActivityAction action, ActivityEntity entity,
                                    String entityId, String entityLabel) {
}

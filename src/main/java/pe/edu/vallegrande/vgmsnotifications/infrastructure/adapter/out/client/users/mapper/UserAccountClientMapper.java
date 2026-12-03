package pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users.mapper;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pe.edu.vallegrande.vgmsnotifications.domain.model.UserAccountSnapshot;
import pe.edu.vallegrande.vgmsnotifications.infrastructure.adapter.out.client.users.dto.UserAccountPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * Traduce la respuesta de vg-ms-users a cuentas del dominio. Acepta la lista
 * envuelta en {@code data}, paginada en {@code content} o el arreglo plano, y
 * descarta los elementos sin usuario o sin correo.
 *
 * <p>La organización de cada cuenta es la que informa vg-ms-users; si no la
 * informa, la de la consulta, que se pidió acotada a esa organización con el
 * token de quien envía. Sin ninguna de las dos la cuenta queda sin
 * organización y el dominio la rechaza.</p>
 */
@Component
@RequiredArgsConstructor
public class UserAccountClientMapper {

    /** Campo con la lista en una respuesta paginada de Spring ({@code Page}). */
    private static final String PAGE_FIELD = "content";
    /** Campo con la lista en una respuesta envuelta ({@code {data: [...]}}). */
    private static final String WRAPPER_FIELD = "data";

    private final ObjectMapper objectMapper;

    public List<UserAccountSnapshot> toSnapshots(JsonNode body, String scopedOrganizationId) {
        JsonNode items = body == null ? null
                : body.has(WRAPPER_FIELD) ? body.get(WRAPPER_FIELD)
                : body.has(PAGE_FIELD) ? body.get(PAGE_FIELD)
                : body;
        if (items != null && items.has(PAGE_FIELD)) {
            items = items.get(PAGE_FIELD);
        }
        List<UserAccountSnapshot> accounts = new ArrayList<>();
        if (items == null || !items.isArray()) {
            return accounts;
        }
        for (JsonNode item : items) {
            UserAccountPayload payload = objectMapper.convertValue(item, UserAccountPayload.class);
            if (payload != null && notBlank(payload.username()) && notBlank(payload.email())) {
                accounts.add(new UserAccountSnapshot(payload.username(), payload.email(),
                        notBlank(payload.organizationId()) ? payload.organizationId()
                                : notBlank(scopedOrganizationId) ? scopedOrganizationId : null));
            }
        }
        return accounts;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}

package pe.edu.vallegrande.vgmsnotifications.domain.vo;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/** Constantes de dominio compartidas por los servicios y la capa de infraestructura. */
public final class Constants {

    private Constants() {
    }

    /**
     * Zona en la que este servicio sella y compara todos los instantes: UTC.
     *
     * <p>Los microservicios de origen sellan sus fechas en UTC (corren en
     * contenedores sin zona configurada), mientras que una JVM de escritorio
     * usa la zona local. Comparar ambas cosas hacía que un item recién creado
     * pareciera venir del futuro y que la ventana de novedad nunca descartara
     * nada. Fijando UTC en los dos extremos, dev y producción se comportan
     * igual.</p>
     *
     * <p>La conversión a la hora del usuario se hace en el front, que recibe
     * las fechas con offset explícito.</p>
     */
    public static final ZoneId SYSTEM_ZONE = ZoneOffset.UTC;

    /** Formato de los ids de notificación (UUID); un id fuera de este formato se rechaza en la entrada. */
    public static final String UUID_PATTERN =
            "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$";

    /** Mensaje público cuando el id de la ruta no es un UUID. */
    public static final String INVALID_ID_MESSAGE = "El id no tiene un formato válido";

    /** Ruta base de los endpoints de notificaciones. */
    public static final String API_NOTIFICATIONS = "/api/v1/notifications";

    /** Header con el que SUPER_ADMIN elige la organización a consultar. */
    public static final String HEADER_ORGANIZATION_ID = "X-Organization-Id";

    /** Header con el que el gateway propaga el id de correlación de la petición. */
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    public static final String HEADER_IDEMPOTENCY_KEY = "Idempotency-Key";

    /** Clave del id de correlación en el contexto reactivo, para la auditoría. */
    public static final String CORRELATION_ID_CONTEXT_KEY = "correlationId";

    /** Cantidad de notificaciones devueltas cuando el cliente no indica límite. */
    public static final int DEFAULT_LIMIT = 50;

    /** Límite máximo de notificaciones por consulta de la bandeja. */
    public static final int MAX_LIMIT = 200;

    /** Rol que puede consultar cualquier organización. */
    public static final String ROLE_SUPER_ADMIN = "SUPER_ADMIN";

    /** Rol de jefatura: ve además todo lo dirigido a ADMIN. */
    public static final String ROLE_MANAGER = "MANAGER";

    public static final String ROLE_ADMIN = "ADMIN";

    public static final String ROLE_DOCTOR = "DOCTOR";

    /** Caja y ventas. */
    public static final String ROLE_CASHIER = "CASHIER";

    /** Compras y proveedores. */
    public static final String ROLE_BUYER = "BUYER";

    /**
     * Contabilidad. El valor {@code "CONTADOR"} es el nombre con el que el rol
     * existe en el realm de Keycloak y llega en {@code realm_access.roles}: es una
     * clave externa del contrato de autenticación (la comparten el front y los
     * demás microservicios), no un nombre elegido en este código, así que no se
     * traduce. En el código se usa siempre a través de esta constante.
     */
    public static final String ROLE_ACCOUNTANT = "CONTADOR";

    /** Usuario básico del realm, sin funciones administrativas. */
    public static final String ROLE_USER = "USER";

    /**
     * Roles de la aplicación, de mayor a menor alcance.
     *
     * <p>Una persona puede tener varios a la vez, pero la notificación muestra
     * uno solo ("con el rol X"), así que se elige el primero de esta lista que
     * tenga. El orden también sirve para descartar los roles internos de
     * Keycloak ({@code default-roles-prs04}, {@code offline_access},
     * {@code uma_authorization}), que no dicen nada a quien lee.</p>
     */
    public static final List<String> APP_ROLES = List.of(
            ROLE_SUPER_ADMIN, ROLE_MANAGER, ROLE_ADMIN, ROLE_DOCTOR, ROLE_CASHIER, ROLE_BUYER);

    // ── Audiencias por dominio ──────────────────────────────────────────────
    // Derivadas de MODULE_ROLES del front (core/utils/module-roles.ts): quien
    // recibe la notificación es quien puede entrar al módulo donde se actúa
    // sobre ella. Antes se repartía a mano y quedaba al revés en dos casos:
    // el inventario avisaba a DOCTOR (que no accede a Medicamentos) y el
    // catálogo no avisaba a DOCTOR (que sí accede a Especialidades).

    /** Stock bajo, por vencer y altas de medicamentos: módulo MEDICATIONS. */
    public static final List<String> INVENTORY_AUDIENCE =
            List.of(ROLE_ADMIN, ROLE_BUYER);

    /**
     * Catálogo de productos: módulo PRODUCTS, al que entran ADMIN (y MANAGER,
     * que recibe lo dirigido a ADMIN), caja y compras.
     */
    public static final List<String> PRODUCTS_AUDIENCE =
            List.of(ROLE_ADMIN, ROLE_CASHIER, ROLE_BUYER);

    /**
     * Donaciones: solo jefatura, administración y caja, que es quien las
     * registra. Se nombra a MANAGER aunque ya reciba lo dirigido a ADMIN para
     * que la audiencia quede explícita y no dependa de esa regla.
     */
    public static final List<String> DONATIONS_AUDIENCE =
            List.of(ROLE_MANAGER, ROLE_ADMIN, ROLE_CASHIER);

    /** Especialidades y terapias: módulo SPECIALTIES. */
    public static final List<String> CATALOG_AUDIENCE =
            List.of(ROLE_ADMIN, ROLE_DOCTOR);

    /** Consultas y atenciones: módulo ENCOUNTERS. */
    public static final List<String> CLINICAL_AUDIENCE =
            List.of(ROLE_ADMIN, ROLE_DOCTOR, ROLE_CASHIER);

    /**
     * Agenda de citas. NO incluye DOCTOR a propósito: la cita ya viene asignada
     * a un doctor concreto, así que el aviso se dirige a esa persona con
     * {@code targetUserId} y no se difunde al rol. Quedan aquí los perfiles que
     * sí necesitan ver la agenda completa.
     */
    public static final List<String> SCHEDULE_AUDIENCE =
            List.of(ROLE_ADMIN, ROLE_CASHIER);

    /**
     * Historias clínicas: quienes pueden crearlas o darlas de baja en el módulo
     * MEDICAL_HISTORY (médico, administración y gerencia).
     */
    public static final List<String> MEDICAL_HISTORY_AUDIENCE =
            List.of(ROLE_MANAGER, ROLE_ADMIN, ROLE_DOCTOR);

    /** Claim del JWT que trae la organización del usuario. */
    public static final String CLAIM_ORGANIZATION_ID = "organizationId";

    public static final String CLAIM_REALM_ACCESS = "realm_access";

    public static final String CLAIM_ROLES = "roles";

    /** Claim con el id del usuario en vg-ms-users (Mongo), distinto del {@code sub}. */
    public static final String CLAIM_USER_ID = "userId";

    /** Nombre de pila en Keycloak ({@code firstName}): "Geovani". */
    public static final String CLAIM_GIVEN_NAME = "given_name";

    /** Apellidos en Keycloak ({@code lastName}), los dos en el mismo campo: "Sandoval Rosales". */
    public static final String CLAIM_FAMILY_NAME = "family_name";

    /** Nombre completo ya compuesto por Keycloak, por si falta alguno de los dos anteriores. */
    public static final String CLAIM_NAME = "name";

    /** Último recurso para nombrar a alguien: su usuario. */
    public static final String CLAIM_PREFERRED_USERNAME = "preferred_username";
}

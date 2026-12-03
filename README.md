# vg-ms-notifications

Microservicio de notificaciones de SisCáritas — **Arquitectura Hexagonal simplificada por capas**
según el estándar `PRS241_standards` (rama `ProjectArchitecture`), Spring WebFlux + R2DBC
(PostgreSQL/Supabase, mismo `appdb` compartido que ms-medical-history).

Reemplaza a `vg-ms-doctors` (retirado: toda la gestión de doctores/horarios pasó a `vg-ms-users`),
por eso el repositorio todavía se llama así.

## Qué hace

Revisa periódicamente (barrido cada `notifications.poll-interval-ms`) otros microservicios **sin
modificarlos**, solo consultando su API pública, y genera notificaciones dirigidas por rol:

| Origen | Notificación | Audiencia | Roles destino |
|---|---|---|---|
| ms-inventory / ms-medications | Stock bajo (`stock <= minStock`) | `INVENTORY_AUDIENCE` | ADMIN, BUYER |
| ms-inventory / ms-medications | Por vencer / vencido | `INVENTORY_AUDIENCE` | ADMIN, BUYER |
| ms-therapies | Nueva terapia | `CATALOG_AUDIENCE` | ADMIN, DOCTOR |
| ms-consultation | Nueva consulta | `CLINICAL_AUDIENCE` | ADMIN, DOCTOR, CASHIER |
| ms-appointments | Nueva cita | `SCHEDULE_AUDIENCE` + `targetUserId` | ADMIN, CASHIER **y solo el doctor asignado** |
| el front | Altas, ediciones y bajas, firmadas (`ACTIVITY_*`) | según el registro tocado | ver "Quién hizo cada cosa" |
| el front (ms-products) | Producto nuevo, actualizado, dado de baja o reactivado | `PRODUCTS_AUDIENCE` | ADMIN, CASHIER, BUYER |
| el front (ms-donation) | Donación registrada o revocada (se nombra por su ticket, nunca por el paciente) | `DONATIONS_AUDIENCE` | MANAGER, ADMIN, CASHIER |

Las altas de **medicamentos y especialidades ya no las detecta el barrido**: las reporta el
front firmadas con quien las hizo. Cuando hacía las dos cosas llegaban dos avisos por cada
alta, y el del barrido era el peor de los dos porque no sabe decir quién fue.

Las audiencias viven en `domain/vo/Constants.java` y se derivan de `MODULE_ROLES` del front
(`core/utils/module-roles.ts`): **recibe la notificación quien puede entrar al módulo donde se
actúa sobre ella**. Antes el reparto se escribía a mano en cada builder del barrido y quedaba
invertido en dos casos — el inventario avisaba a DOCTOR, que no accede a Medicamentos, y el
catálogo no avisaba a DOCTOR, que sí accede a Especialidades.

`MANAGER` ve además todo lo dirigido a `ADMIN` (ver `AuthenticationContext`).

`SUPER_ADMIN` **no recibe ninguna notificación**: administra la plataforma —organizaciones y
usuarios— y no la operación de ninguna sede, así que su bandeja llega vacía, no puede abrir una
notificación por su id y nadie puede dirigirle una a mano (`SUPER_ADMIN` no está entre los roles
válidos de `targetRoles`). En el código es una sola decisión: `notificationRoles` devuelve la
lista vacía para ese rol, y `RequestIdentity#receivesNotifications()` es lo que miran los
casos de uso de lectura (`FindNotificationsForRolesService`, `FindNotificationByIdService`,
`MarkNotificationReadService`) y el barrido. Los controllers no deciden nada de esto.

### Por qué las citas no se difunden al rol DOCTOR

Una cita **nace ya asignada**: en ms-appointments, `doctorId` y `specialtyId` son obligatorios, y
el formulario del front solo ofrece las franjas horarias libres del doctor elegido
(`/shifts/available`). Es decir, el filtro por área y por horario **ya se aplicó en el origen**:
una cita de odontología a las 16:00 solo pudo asignarse a un odontólogo que trabaja a esa hora.

Por eso el aviso no se difunde al rol `DOCTOR` —eso le llegaría también al ginecólogo y al
odontólogo del turno de mañana— sino que se dirige con `targetUserId` al doctor asignado, más
`SCHEDULE_AUDIENCE` (ADMIN y CASHIER) para quienes necesitan ver la agenda completa. Como la
consulta del repositorio une ambas condiciones (`rol = ANY(target_roles) OR target_user_id =
usuario`), **una sola fila** cubre a los tres destinatarios. Si una cita llegara sin doctor, se
cae a `CLINICAL_AUDIENCE` para no perder el aviso.

### Dos identificadores para la misma persona

Keycloak y vg-ms-users nombran distinto al mismo usuario: el `sub` del token y el `userId` de
Mongo, que es el que ms-appointments guarda en `doctorId`. vg-ms-users **no publica la
equivalencia** (su `keycloakUserId` va `@JsonIgnore`), así que no hay forma de traducir uno al
otro por API. En vez de depender de esa traducción, `AuthenticationContext.targetUserIds()`
devuelve ambos y la consulta acepta cualquiera de los dos (`target_user_id = ANY(:targetUserIds)`).
El `read_by` sigue usando solo el `sub`, que es lo que el front ya lee.

## Endpoints

Usuario autenticado (`NotificationRest`):

- `GET /api/v1/notifications/mine?limit=50` — activas para los roles del usuario autenticado
  (resueltos desde su JWT), como mucho `limit` (máximo 100). Como el resto de la API, la lista
  viaja en `ApiResponse.data`.
- `GET /api/v1/notifications/{id}` — envuelto en `ApiResponse`.
- `PATCH /api/v1/notifications/{id}/read` — marca leída por el usuario actual.
- `GET /api/v1/notifications/mine/unread-count` — cuántas de su bandeja no leyó (`data.count`), para
  la campana sin traer la lista.
- `PATCH /api/v1/notifications/mine/read` — marca leídas de una vez todas las de su bandeja y
  devuelve cuántas eran (`data.count`). Reemplaza una petición por notificación; sale de la misma
  bandeja, así que no toca avisos de otra organización ni de otros roles.

Actividad (`ActivityRest`):

- `POST /api/v1/notifications/activities` — deja constancia de lo que acaba de hacer quien llama
  (ver "Quién hizo cada cosa"). Cualquier usuario autenticado.

Administrativos (`AdminNotificationRest`):

- `POST /api/v1/notifications` — creación manual (ADMIN/MANAGER).
- `PATCH /api/v1/notifications/{id}/status` con `{"status": "INACTIVE"}` — baja lógica (ADMIN/MANAGER).
- `POST /api/v1/notifications/welcome` — le manda por correo sus datos de acceso al usuario
  recién creado (ADMIN/MANAGER/SUPER_ADMIN; ver "Correo de bienvenida").

### Alcance por organización

Cada consulta se acota a la organización del token (claim `organizationId`, o `org.id`); si el
token no trae ninguna, la respuesta es **403**. `SUPER_ADMIN` es la excepción: su token no trae
organización, así que indica con el header `X-Organization-Id` en cuál está actuando cuando
reporta una actividad o manda el correo de bienvenida. Leer no le hace falta: no recibe
notificaciones.

El filtro no tiene excepciones. Antes dejaba pasar también las notificaciones **sin
organización** (`organization_id IS NULL`), porque ms-therapies no publica
`organizationId` en su listado; eso abría una fuga entre tenants —una especialidad creada en la
organización X le aparecía al doctor de la organización Y—, así que se quitó. La consecuencia es
que una notificación que el barrido no pueda atribuir a una organización ya no se guarda
(`SweepSourcesService#register`), en vez de guardarse y verse desde todas. Lo que devuelve una
fuente consultada con el token de una organización se atribuye a esa organización aunque el
item no lo informe; no hay una organización "por defecto" configurable.

Formato de respuesta:

```json
{ "success": true, "data": { }, "message": "Notificación encontrada", "timestamp": "2026-10-14T18:00:00Z" }
```

Los errores usan el mismo sobre con `success: false` y `data` como `ErrorResponse`
(`{code, message}`) o, en validación, como lista de `ValidationErrorResponse`
(`{field, message}`). Las tres formas de validación de Spring (cuerpo, parámetros del método y restricciones) pasan por un solo handler, `handleValidation`. El valor rechazado no se devuelve (puede ser un correo),
y los mensajes no revelan ids, nombres de servicios internos ni rutas de métodos. Un id que no
es UUID se rechaza en la entrada con **422** (`@Pattern` con `Constants.UUID_PATTERN` en el adaptador REST).

## Estructura (estándar PRS241 `ProjectArchitecture` — puertos y adaptadores)

```
src/main/java/pe/edu/vallegrande/vgmsnotifications/
├── NotificationsApplication.java
├── domain/                        # Sin Spring, HTTP ni base de datos
│   ├── model/                     # Notification y las fotos de las fuentes (Medication/Appointment/
│   │                              #   OrganizationSnapshot, ExternalItem)
│   ├── vo/                        # Status, Severity, NotificationType, SourceService, Constants
│   │                              #   (audiencias), RequestIdentity, ActivityAction/Entity,
│   │                              #   UserInvitation, EmailMessage, EmailAddress, SourceDate, SweepSettings
│   ├── exception/                 # BusinessValidation, ForbiddenOperation, ResourceNotFound, SourceSweep
│   └── port/
│       ├── in/                    # Un {Acción}{Entidad}UseCase por acción de negocio
│       └── out/                   # NotificationRepositoryPort y un {Cliente}ClientPort por
│                                  #   fuente: Medications, Therapies, Consultations,
│                                  #   Appointments, Organizations, Mail
├── application/
│   ├── usecase/                   # Un {Acción}{Entidad}Service por puerto de entrada, incluido
│   │                              #   SweepSourcesService (coordina el barrido), un {Fuente}SweepService
│   │                              #   por fuente (medicamentos, terapias, consultas, citas)
│   │                              #   y FindOrganizationNameService
│   ├── dto/request/               # ReportActivityRequest, SendWelcomeEmailRequest (entrada ya validada y normalizada)
│   ├── dto/response/              # NotificationResponse, WelcomeEmailResponse
│   └── mapper/                    # NotificationResponseMapper (dominio → respuesta)
└── infrastructure/
    ├── adapter/
    │   ├── in/rest/
    │   │   ├── controller/        # NotificationRest, ActivityRest, AdminNotificationRest
    │   │   ├── dto/request/       # CreateNotificationRequest, ReportActivityRestRequest, SendWelcomeEmailRestRequest:
    │   │   │                  #   el formato de entrada se valida aquí (STD-075)
    │   │   ├── dto/response/      # ApiResponse, ErrorResponse, ValidationErrorResponse
    │   │   └── mapper/            # NotificationDtoMapper (request REST → aplicación y dominio)
    │   └── out/
    │       ├── persistence/postgres/
    │       │   ├── entity/        # BaseEntity, NotificationEntity
    │       │   ├── repository/    # NotificationRepository (Spring Data)
    │       │   ├── mapper/        # NotificationMapper (dominio ↔ entity)
    │       │   └── NotificationPersistenceAdapter.java   # + SQL explícito (arrays, jsonb)
    │       └── client/            # Cada fuente con su {Cliente}ClientAdapter, dto/ y mapper/:
    │           ├── medications/   #   inventario (contrato /overview y plano)
    │           ├── therapies/
    │           ├── consultations/
    │           ├── appointments/
    │           ├── keycloak/      #   catálogo de organizaciones
    │           └── mail/          #   SMTP (OutgoingMail = mensaje + remitente)
    ├── security/                  # SecurityConfig, AuthenticationContext, CallerToken
    ├── exception/                 # GlobalExceptionHandler (único)
    │   └── custom/                # ExternalServiceException (también para el correo)
    └── config/                    # WebClientConfig, SchedulingConfig (reloj del barrido), SourcePage (página de los listados)
```

Las pruebas siguen las mismas capas en `src/test/java/.../notifications/{domain,application,infrastructure}`.
Las de dominio y aplicación no levantan Spring: usan dobles de los puertos.

Los adaptadores de cliente traducen cualquier error técnico (HTTP, red, respuesta ilegible) a
`ExternalServiceException`. El barrido sigue con la fuente siguiente, así que una fuente caída no
frena a las demás, y al terminar devuelve el error como `SourceSweepException` (con el nombre de la
fuente y el tipo de la falla): el planificador de Spring lo deja en el log y la siguiente vuelta
corre igual. Ningún error se convierte en un resultado vacío.

```
src/main/resources/
├── application.yml          # Base; todo parametrizado por variables de entorno
├── application-dev.yml      # SPRING_PROFILES_ACTIVE=dev — barrido cada minuto, log en DEBUG
├── application-prod.yml     # SPRING_PROFILES_ACTIVE=prod — logging acotado, health restringido
└── doc/
    ├── notifications-collection.json   # Colección Postman de los 5 endpoints
    └── keycloak-client-vg-ms-notifications.json  # Client y service account en Keycloak (SEC-003)
```

El repositorio no versiona scripts de esquema: la base `appdb` se administra por fuera del
servicio (DataGrip) y el microservicio **no crea ni modifica tablas al arrancar**.

### Motor de base de datos

PostgreSQL (sección 7: "relacional con integridad referencial fuerte"). Las notificaciones se
consultan por rol con `TEXT[] + GIN`, se deduplican por `(organization_id, type, reference_id)` y sus
lecturas son filas de `notification_reads` con FK a la notificación, así que el modelo relacional es el
que corresponde. El servicio tiene su **propio cluster** de Supabase (`ms-notifications`): no comparte
base con ningún otro microservicio. Ver [Base de datos](#base-de-datos).

### Desviaciones documentadas frente al estándar

| Punto | Desviación | Motivo |
|---|---|---|
| Sección 7 — códigos de estado | `status` guarda `ACTIVE`/`INACTIVE` en vez de `A`/`I`/`S`/`P` | La tabla ya existe con `CHECK (status IN ('ACTIVE','INACTIVE'))` y el front lee ese texto. `domain.vo.Status` ya expone el código corto (`getCode()`) para cuando se pueda migrar. |
| Sección 7 — auditoría | `createdBy`/`updatedBy` van `@Transient` en `BaseEntity` | Esas columnas todavía no existen en `notifications`; quién hizo cada acción queda en `actor_*` y en el log `AUDIT`. |
| Persistencia — SQL explícito | Además de `NotificationRepository` (Spring Data R2DBC, reactivo), `NotificationPersistenceAdapter` usa `DatabaseClient` para el alta, la actualización y las lecturas por rol | El UUID se genera en código (`save()` haría un UPDATE de 0 filas) y las consultas usan `target_roles @> ARRAY[...]` y arman las lecturas desde `notification_reads`, que no se expresan con métodos derivados. Es un detalle interno del adaptador. |
| Configuración — secretos (STD-054) | `application.yml` no trae ningún secreto ni credencial: la base y Keycloak tienen por defecto valores de desarrollo local | La imagen corre con el perfil `prod`, que exige `DB_R2DBC_URL`, `DB_USERNAME`, `DB_PASSWORD`, `KEYCLOAK_BASE_URL`, `KEYCLOAK_CLIENT_SECRET`, `GATEWAY_URL` y `APP_BASE_URL` y no arranca sin ellas (ver [Seguridad](#seguridad)). `.env.example` lista las claves vacías y `.env` está en `.gitignore` (STD-079). |
| Sección 8 — `standards-check` | El bloque `include:` está en `.gitlab-ci.yml` **comentado** | El repo del checker todavía no está publicado (el propio estándar lo lista como pendiente) y un `include:` a un proyecto inexistente impide que el pipeline se genere. Hay que descomentarlo con la ruta real del grupo. |

## Varias organizaciones

Los microservicios de origen acotan lo que devuelven al claim `organizationId`
del token de quien llama, y ese claim es de **un solo valor**. Con una única
cuenta de servicio el barrido solo podía ver una organización: las demás no
recibían ninguna notificación, y lo hacían en silencio, porque nadie recibe un
error por lo que nunca se pidió.

La salida es la misma que ya usan los roles ADMIN del front: **no inventarle una
identidad al servicio, usar la de quien está usando la aplicación**.

- **La revisión la dispara la lectura de la bandeja.** Cuando alguien pide
  `GET /notifications/mine`, `SweepSourcesService#sweepForReaderIfDue` revisa las
  fuentes con tenant (medications, therapies, consultations) con el token de
  esa misma persona, que ya trae su `organizationId`. `CallerToken` lleva ese
  token por el contexto de Reactor, así que ningún puerto del dominio cambió de
  firma: los adaptadores no tienen que saber de dónde salió la identidad.
- **No hace esperar a quien pide su bandeja.** La lectura solo deja pedida la revisión
  (`PendingReaderSweeps`, una por organización) y `SchedulingConfig#sweepPendingReaders` la
  ejecuta en el siguiente segundo (`notifications.reader-sweep-delay-ms`). Lo que encuentre
  aparece en el siguiente sondeo del front. Los métodos `@Scheduled` devuelven `Mono` y es
  Spring quien se suscribe: ningún servicio, controlador ni adaptador llama a `subscribe()`.
- **Como máximo una revisión por organización cada `notifications.on-demand-min-interval-ms`**
  (`notifications.on-demand-min-interval-ms`). El front pregunta cada 30
  segundos y puede haber varias personas dentro: sin ese límite las fuentes se
  consultarían sin parar.
- **El reloj (`SchedulingConfig`) se queda con las citas**: se consultan con la
  cuenta de servicio del propio microservicio y una sola vez, para no duplicar
  la misma cita N veces. Cada cita toma la organización que informa ms-appointments;
  la que llega sin ella no se notifica.
- **Una organización nueva queda cubierta en cuanto entra su primer usuario**,
  sin que nadie cree nada en Keycloak.
- **SUPER_ADMIN no dispara ninguna revisión**: no recibe notificaciones, y el
  caso de uso lo descarta antes de consultar nada.

El catálogo de organizaciones se sigue leyendo de la API admin de Keycloak y no
de ms-organization, que reserva el listado completo para SUPER_ADMIN. El
atributo `internalId` de cada organización en Keycloak es el mismo id que usa la
aplicación. Para eso basta con que la cuenta de servicio conserve `view-realm`.

### Lo que esto sustituyó

Antes cada organización tenía su propio cliente en Keycloak
(`sigrc-notifications-<alias>`, con cuenta de servicio, rol `ADMIN` y su
`organizationId`), que un `OrganizationClientProvisioner` creaba y mantenía
detrás de una bandera. Funcionaba, pero llenaba de clientes un realm compartido
—uno más por cada organización que naciera— y obligaba a vigilar la cobertura:
al final de cada ciclo se comparaba el catálogo con las organizaciones para las
que se había conseguido token, porque la que se quedaba sin identidad dejaba de
recibir avisos sin que nada lo delatara.

Con el token de quien lee no hay nada que aprovisionar ni cobertura que vigilar.
El efecto secundario es que una organización donde nadie entra no genera
notificaciones, que es justamente cuando no hacen falta.

Si specialties y medications llegaran a exponer un canal de servicio a servicio
(como el `X-Internal-Api-Key` que ya usan ms-organization y ms-users entre sí),
el reloj podría volver a revisarlas sin nadie detrás.

## Quién hizo cada cosa

Una notificación puede decir **quién** la provocó: "Geovani Sandoval Rosales
registró el medicamento «Paracetamol 500mg»", con su rol encima del nombre.

Ese dato no se puede deducir del barrido automático. El barrido mira el *estado*
de las fuentes —cuánto stock queda, qué lote vence— y ninguna de ellas publica
quién tocó el registro: ms-medications no expone ni `createdAt` ni `createdBy`, y
ms-specialties tampoco. El único que sabe quién hizo qué es el cliente que acaba
de hacerlo.

Por eso lo reporta el front, con el token de quien está dentro:

```
POST /api/v1/notifications/activities
{ "action": "CREATED", "entity": "MEDICATION",
  "entityId": "6ad0e9ee...", "entityLabel": "Paracetamol 500mg" }
```

El cuerpo solo dice **qué** pasó. El nombre (`given_name` + `family_name` del
JWT), el rol y la organización los pone el servidor leyendo el token, y el texto
y la audiencia los decide este servicio (`ActivityAction`, `ActivityEntity`). De
ahí salen las tres garantías: nadie puede firmar una acción con otro nombre,
meterla en otra organización ni dirigirla a roles que no le tocan.

Queda en tres columnas nuevas, las tres NULL-ables: `actor_user_id`,
`actor_name`, `actor_role`. Lo que detecta el barrido las deja vacías y se sigue
leyendo como siempre.

El esquema de `appdb` se administra aparte (DataGrip), no desde este repo. Dos
cosas tienen que estar en la tabla para que esto funcione: esas tres columnas, y
que `uq_notifications_active_reference` sea `(organization_id, type, reference_id)`
solo para las activas **sin actor** —ese índice evita que el barrido repita un
aviso de *estado* dentro de una organización, pero una actividad es un evento:
que alguien actualizara el medicamento X en enero no puede impedir registrar que
otra persona lo actualizó en marzo. Ver [Seguridad](#seguridad).

**Lo que esto no resuelve.** Una acción hecha fuera del front —por Postman,
por otro servicio, por un script— no genera notificación, porque el barrido ya
no detecta esas altas y nadie las reporta. Es el precio de no duplicar el aviso,
y se paga a gusto: lo que el barrido producía era anónimo. Si algún día
ms-medications o ms-specialties publican un `createdBy`, el barrido podría
volver a detectarlas rellenando estos mismos campos.

## Correo de bienvenida

Cuando se da de alta un usuario, el front llama a `POST /api/v1/notifications/welcome` en cuanto
ms-users confirma el alta, y este servicio le escribe a la persona con su usuario, el nombre de la
organización y un enlace a la aplicación. **No hubo que tocar ms-users ni vg-ms-authentication**:
es el mismo modelo de empuje que el reporte de actividades.

### Sin contraseñas (SEC-002)

La autenticación es de Keycloak (OIDC): este servicio **no recibe, guarda ni envía contraseñas**.
El cuerpo del endpoint solo trae correo, nombre y usuario (`SendWelcomeEmailRestRequest`); si un front
anterior manda un campo `password`, se descarta al leer el JSON y nunca llega al caso de uso
(`UserInvitation` no tiene ese campo, y una prueba lo verifica). La contraseña temporal se la
entrega a la persona quien creó la cuenta, y el correo le indica cambiarla desde **Mi perfil** al
entrar: ms-users reenvía la nueva a Keycloak (`reset-password`).

No se usa `UPDATE_PASSWORD` de Keycloak porque `vg-ms-authentication` inicia sesión con *direct
access grant* (`grant_type=password`), y en ese flujo Keycloak **rechaza** las cuentas con
acciones pendientes (`invalid_grant`, "Account is not fully set up").

El enlace del correo apunta a `<APP_BASE_URL>/login?perfil=1`; ese parámetro hace que el front, una
vez dentro, abra directamente Mi perfil.

### Sin servidor de correo configurado

Si faltan `MAIL_USERNAME`/`MAIL_PASSWORD`, el servicio arranca igual y el endpoint responde **200**
con `sent: false` en vez de fallar: el usuario ya quedó creado y quien lo creó solo necesita saber
que tendrá que avisarle a mano. Por la misma razón el chequeo de salud del correo está
apagado (`management.health.mail.enabled: false`): abre una conexión SMTP en cada
`/actuator/health`, y un Gmail lento dejaría el contenedor en `unhealthy` y Docker lo reiniciaría.

## Zonas horarias

Todo el servicio trabaja en **UTC**, definido en un único sitio: `Constants.SYSTEM_ZONE`.

- **Al sellar.** Cada `LocalDateTime.now(...)` usa esa zona. Antes usaba la zona de la JVM, así que un portátil en Lima guardaba `01:38` y un contenedor guardaba `06:38` para el mismo instante.
- **Al leer de otros microservicios.** `SourceDate.parseDateTime` (dominio) convierte a UTC lo que venga con offset y asume UTC lo que venga sin él, que es lo que publican los servicios de origen (sellan con `LocalDateTime.now()` dentro de contenedores sin zona configurada).
- **Al responder.** `NotificationResponse` expone `createdAt` y `updatedAt` como `OffsetDateTime`, o sea con la `Z` final. Sin ese offset el navegador interpretaba la fecha como hora local y las notificaciones aparecían corridas cinco horas.

La traducción a la hora de cada persona ocurre en el front, que ya agrupa por día de calendario local (`notification-date.util.ts`).

El síntoma que destapó esto: la ventana de novedad (3× el intervalo de sondeo) no descartaba nada, porque los items de otros servicios parecían venir del futuro y siempre resultaban "recientes".

## Pruebas

```bash
mvn verify                                      # unitarias + integración + cobertura JaCoCo (sin red ni base)
RUN_DB_TESTS=true mvn test -Dtest=NotificationRestIT   # extremo a extremo contra la base real (solo lecturas)
mvn verify -Pe2e                                # funcionales con Selenium (servicio y front levantados)
src/test/owasp/zap-local.sh                     # seguridad OWASP ZAP (servicio levantado, Docker)
mvn org.owasp:dependency-check-maven:check      # seguridad OWASP Dependency-Check
```

### Pipeline de GitLab (CI/CD)

`.gitlab-ci.yml` corre las pruebas en cada push. Los stages van en este orden:

1. `test`: compila, corre las pruebas y calcula la cobertura. GitLab muestra el detalle en la pestaña Tests y el % de cobertura junto al job.
2. `quality`: análisis estático en SonarQube Cloud y OWASP Dependency-Check (la primera prueba OWASP).
3. `docker`: construye y publica la imagen; sobre esa misma imagen corren OWASP ZAP (la segunda prueba OWASP) y la prueba de carga JMeter.
4. `deploy`: despliegue al VPS.
5. `notify`: aviso a Slack de cómo terminó el pipeline.

El orden real lo marcan los `needs` de cada job: Dependency-Check arranca junto con las pruebas, y ZAP, JMeter y el despliegue arrancan apenas está la imagen.

Si una prueba unitaria falla, el pipeline se corta y no se publica ni se despliega nada.

### Pruebas unitarias (JUnit 5 + Mockito + StepVerifier)

Están en `src/test/java` y cubren el dominio, los casos de uso, los mappers, los adaptadores y la seguridad. Anotaciones que usan:

- `@Test` marca cada prueba.
- `@DisplayName` explica en español qué se comprueba; ese texto se ve en el reporte.
- `@BeforeEach` / `@BeforeAll` preparan los datos o los mocks.
- `@ExtendWith(MockitoExtension.class)`, `@Mock` e `@InjectMocks` reemplazan los puertos (base de datos, otros microservicios, correo) por dobles controlados.
- `@EnabledIfEnvironmentVariable` activa `NotificationRestIT` solo cuando hay base de datos.

Ejemplo: `NotificationServicesTest` comprueba con `StepVerifier` tres cosas:

- Al crear una notificación se aplican por defecto la severidad INFO y el estado ACTIVE.
- Se respeta la severidad que ya traía.
- Se rechaza una notificación sin rol ni usuario destino.

### SonarQube Cloud y cobertura

JaCoCo mide la cobertura durante `mvn verify` (`target/site/jacoco/index.html`). El job `sonarqube` sube ese informe a SonarQube Cloud y espera el Quality Gate.

`lombok.config` marca el código que genera Lombok como `@Generated`, y así JaCoCo y Sonar miden solo el código escrito a mano. Hoy la cobertura es de 94% de líneas y 82% de ramas, unos 90% en la métrica combinada de Sonar. El mínimo pedido es 80%.

Lo que queda fuera es casi todo el SQL del repositorio. Eso sí lo cubre `NotificationRestIT`, que está desactivada en el pipeline porque necesita credenciales y salida a la base.

El job necesita estas variables en Settings > CI/CD > Variables: `SONAR_TOKEN`, `SONAR_PROJECT_KEY` y `SONAR_ORGANIZATION`.

### Pruebas funcionales con Selenium (local)

Están en `src/test/java/.../e2e` con `@Tag("e2e")`. Quedan fuera de `mvn verify` y del pipeline porque necesitan el navegador, el servicio y el front corriendo. Se corren así:

```bash
SPRING_PROFILES_ACTIVE=dev MANAGEMENT_HEALTH_R2DBC_ENABLED=false mvn spring-boot:run   # terminal 1
npm start   # terminal 2, en vg-web-sigrc
E2E_USERNAME=... E2E_PASSWORD=... mvn verify -Pe2e                                      # terminal 3
```

- `SwaggerUiSeleniumTest` no necesita credenciales. Abre el Swagger UI del servicio y comprueba:
  - El título y la versión de la API.
  - Que aparecen la bandeja y las operaciones de administración.
  - Que al consultar la bandeja sin token la respuesta es 401.
  - Que el health responde UP.
- `NotificationCenterSeleniumTest` recorre el front:
  - Sin sesión, el panel principal manda al login.
  - Con un usuario de prueba entra por Keycloak, abre la campana de notificaciones recientes y luego el historial de reportes.

Las credenciales salen solo de variables de entorno; sin ellas, esas pruebas se saltan. `E2E_HEADLESS=false` muestra el navegador mientras corre. `E2E_API_URL` y `E2E_WEB_URL` cambian las direcciones.

### Pruebas de seguridad con OWASP

1. **OWASP ZAP (DAST, ataque a la aplicación en ejecución).** ZAP lee el contrato `/v3/api-docs` y prueba cada endpoint en busca de:
   - Inyecciones.
   - Cabeceras de seguridad que falten.
   - Mensajes de error que filtren detalles.
   - Rutas que respondan sin autenticación.

   En el pipeline lo hace el job `owasp_zap`, contra la imagen recién construida. En local se usa `src/test/owasp/zap-local.sh`. El reporte queda en `zap/` (pipeline) o en `target/zap/` (local).
2. **OWASP Dependency-Check (SCA, componentes con vulnerabilidades conocidas, OWASP A06).** Compara cada librería del `pom.xml` con la base de CVE del NVD. Marca el resultado si alguna tiene CVSS de 7 o más.

   En el pipeline es el job `owasp_dependency_check`. Conviene cargar la variable `NVD_API_KEY` para que la base baje rápido. Los falsos positivos aceptados se documentan en `owasp-suppressions.xml`.

Las dos pruebas informan sin bloquear el despliegue. Los reportes HTML quedan como artefactos del job.

### Documentación de la API

La documentación está en `/v3/api-docs` y en el Swagger UI (`/swagger-ui.html`), y solo existe fuera de producción: el perfil prod la apaga.

## Calidad: pruebas de carga, SonarQube y avisos en Slack

Todo corre en el pipeline de GitLab CI/CD, en contenedores: no hace falta
instalar JMeter, SonarQube ni nada más en la máquina de quien lo ejecuta.

### Pruebas de carga (JMeter)

El plan está en `src/test/jmeter/notifications-load.jmx` y mide dos caminos que
no necesitan un token de usuario:

| Petición | Qué comprueba |
|---|---|
| `GET /actuator/health` | que el servicio y su base respondan, en menos de 3 s |
| `GET /api/v1/notifications/mine` sin token | que devuelva **401**, recorriendo la cadena de seguridad entera |

El segundo lleva `assume_success`: para JMeter cualquier 4xx es un fallo, y aquí
el 401 es justo lo que se espera. Si ese endpoint dejara de pedir token, el 200
haría fallar la prueba.

En cualquier máquina con Docker:

```bash
./src/test/jmeter/run-local.sh                    # levanta la imagen de Docker Hub y le mete carga
THREADS=50 LOOPS=20 ./src/test/jmeter/run-local.sh
```

El informe navegable queda en `target/jmeter/html/index.html`.

En el pipeline lo hace el job `jmeter`, que levanta **la imagen recién
construida** como contenedor de servicio y le mete carga desde el contenedor de
JMeter: no toca el servicio desplegado ni depende de la máquina de nadie. Está
con `allow_failure: true` a propósito —la carga informa, no bloquea un
despliegue— y deja el informe HTML como artefacto.

### Análisis de código (SonarQube Cloud)

El job `sonarqube` sube el análisis a SonarQube Cloud
(proyecto `jesushuaripaucar-sigrc_vg-ms-notifications`, público). No vuelve a
correr las pruebas: toma las clases compiladas y el `jacoco.xml` que deja el job
`test`, y espera el veredicto del Quality Gate (`sonar.qualitygate.wait`) para
que el resultado se vea en el propio pipeline. Está con `allow_failure: true`:
informa, no bloquea el despliegue. Solo corre si existe la variable `SONAR_TOKEN`.

Dos hallazgos de Sonar ya están corregidos en el código: un regex `"/+$"`
vulnerable a *backtracking* (se reemplazó por un recorrido explícito) y la
publicación de un mapa mutable por un campo `volatile` en `FindOrganizationNameService`,
ahora una instantánea inmutable dentro de un `AtomicReference`.

### Avisos en Slack

Los jobs `slack_ok` y `slack_fail` publican el resultado en un webhook entrante
de Slack, con la rama, el commit, el autor y el enlace al pipeline. Son dos
porque GitLab no le pasa a un job el resultado global del pipeline: lo que sí
distingue es `on_success` de `on_failure`. Necesitan `SLACK_WEBHOOK_URL`; sin
esa variable se saltan los dos.

### Variables del pipeline

| Variable | Para qué | Dónde se crea |
|---|---|---|
| `SONAR_TOKEN` | análisis de código | Settings → CI/CD → Variables, enmascarada |
| `SONAR_PROJECT_KEY`, `SONAR_ORGANIZATION` | análisis de código | ídem |
| `SLACK_WEBHOOK_URL` | avisos del pipeline | ídem, enmascarada |
| `DOCKERHUB_USER`, `DOCKERHUB_TOKEN` | publicar la imagen | ya existen |
| `DEPLOY_WEBHOOK_URL` | redesplegar en el VPS | ya existe |

## Cuenta de servicio (SEC-003)

El microservicio usa un client **propio y exclusivo**, `vg-ms-notifications`; no comparte
`sigrc-backend` con `vg-ms-authentication` ni con nadie. Su configuración en el realm:

| Ajuste | Valor |
|---|---|
| Client ID | `vg-ms-notifications` |
| Client authentication | On (confidencial) |
| Flujos | Solo *Service accounts roles* (`client_credentials`); sin standard flow, implicit ni direct access grants |
| Roles del service account | Solo `realm-management` → `view-realm`, que exige la API admin para listar organizaciones. Ningún rol de aplicación (`ADMIN`, `DOCTOR`...) |
| Secreto | Fuera del repositorio: `KEYCLOAK_CLIENT_SECRET` en el VPS. Se rota desde Keycloak sin cambiar código |

La misma configuración, en formato de exportación parcial del realm (se puede importar con
*Realm settings → Partial import* y comparar con el realm real), está en
[`src/main/resources/doc/keycloak-client-vg-ms-notifications.json`](src/main/resources/doc/keycloak-client-vg-ms-notifications.json):
el client sin ningún flujo de usuario y su service account con `view-realm` como único rol. No
lleva el secreto.

Lo usa solo para lo que no tiene un usuario detrás: leer el catálogo de organizaciones y consultar
ms-appointments. Las fuentes con tenant se consultan con el token de quien lee su bandeja.
En producción `KEYCLOAK_CLIENT_ID` y `KEYCLOAK_CLIENT_SECRET` son obligatorias: sin ellas el
servicio no arranca.

## Seguridad

Controles del *Estándar de Seguridad* (rama `security` de PRS241_standards) y dónde viven:

| Control | Implementación |
|---|---|
| Configuración por ambiente (SEC-001) | La imagen activa `SPRING_PROFILES_ACTIVE=prod`. `application-prod.yml` no tiene valores de respaldo y `ProductionConfigGuard` detiene el arranque si falta una variable, quedó un `${...}` sin resolver o el issuer, la base, el gateway o la web apuntan a `localhost`. En local se usa `dev`. |
| Validación del JWT (SEC-004) | Resource server con firma RSA del realm, `iss` y `exp`. `JwtValidationSecurityTest` lo prueba con un decoder real: token vencido, de otro issuer, firmado con otra clave o malformado → 401. |
| Identidad (SEC-004) | Quién es la persona sale solo del token: `sub` y, como alias, el claim `userId` firmado por Keycloak, aceptado únicamente si es un valor único con formato de id (`AuthenticationContext#linkedUserId`). Nunca de headers, query ni cuerpo. |
| Denegación por defecto (SEC-007, SEC-025) | `SecurityConfig` autoriza cada ruta con sus roles y termina en `anyExchange().denyAll()`; además cada endpoint lleva `@PreAuthorize`. Solo `/actuator/health` y `/actuator/info` son públicos. |
| Tenant (SEC-008 a SEC-010) | Lecturas **y escrituras** llevan `organization_id = :organizationId` (también el `UPDATE` y la baja del barrido). Otro tenant recibe 404 sin datos. `TenantAndOwnershipSecurityTest` lo prueba con dos organizaciones y el estado guardado. |
| Pertenencia (SEC-020) | Leer o marcar por id exige que la notificación vaya dirigida a uno de los ids o roles de quien pide (`Notification#isAddressedTo`); si no, 404 y el registro queda intacto. |
| Idempotencia (SEC-022) | El alta usa `INSERT ... ON CONFLICT DO NOTHING` sobre el índice único de activas por `(organization_id, type, reference_id)` y, si choca, devuelve la existente. El alta manual exige `referenceId` o el encabezado `Idempotency-Key` (si no, 422), que se guarda como referencia. Probado con reintentos y barridos concurrentes. |
| Errores (SEC-017) | 401 sin token o token inválido, 403 sin rol, 404 inexistente o ajeno, **422** datos inválidos. Mensajes fijos, sin valores enviados ni detalles internos. |
| Logs (SEC-018) | Ningún log imprime excepciones completas, stack traces, tokens, nombres, correos ni identificadores de organización: solo el tipo de error y el id de correlación (también en el barrido en segundo plano). |
| Pertenencia del destinatario (SEC-020) | Antes de enviar el correo de bienvenida se consulta vg-ms-users (`services.users.url`, por defecto `GATEWAY_URL/api/v1/users`) con el token de quien lo pide: debe existir una cuenta con ese usuario y ese correo en su organización. Si no, 403 sin enviar nada, y queda auditado como `DENIED`. |
| Texto del cliente (SEC-016) | El nombre del registro de un reporte de actividad rechaza caracteres de control y `< >` (422) y, además, se normaliza (`DisplayText`) antes de entrar al mensaje. El mensaje manual admite hasta 1000 caracteres. |
| Secretos (SEC-014) | Ningún secreto ni host del despliegue en el repositorio: `.env` está en `.gitignore`, `.env.example` lleva solo nombres y la colección de `src/main/resources/doc` usa el marcador `CHANGE_ME` en cada contraseña de ejemplo. |
| Auditoría (SEC-019) | Crear, desactivar, marcar como leída, reportar actividad y enviar el correo de bienvenida (actor, organización y usuario destino; nunca el correo; resultado enviado, omitido sin SMTP o fallido) escriben en el logger `AUDIT` una línea `action, result, actor (sub), organization, resource, correlationId, at`, también cuando fallan. `CorrelationIdFilter` toma `X-Correlation-Id` del gateway (validado) o genera uno y lo devuelve. |
| Audiencia del JWT (SEC-004-D) | La audiencia del contrato son los clientes de `security.jwt.allowed-clients` (por defecto `sigrc-backend`, el client con el que el front inicia sesión; `JWT_ALLOWED_CLIENTS` la cambia). `JwtAudienceValidator` exige que el token traiga uno de ellos en `aud` o que haya sido emitido para él (`azp`, OIDC Core §2): Keycloak solo pone en `aud` los clientes con audience mapper o con roles de cliente, pero siempre informa `azp`. El decoder (`SecurityConfig#jwtDecoder`) valida firma, issuer, vencimiento y audiencia; un token del mismo realm emitido para otro cliente, o sin `aud` ni `azp`, responde **401**. `JwtValidationSecurityTest` lo prueba con el mismo validador de producción (otro cliente, sin audiencia, la cuenta de servicio propia, el cliente en `aud`), y `JwtAudienceValidatorTest` la regla por separado. |
| Exposición (SEC-012) | `docker-compose.yml` no publica el puerto (`expose`, sin `ports`): solo es alcanzable dentro de `sigrc-network`, la red bridge privada del VPS que comparte con el gateway. El gateway es el único servicio con puerto publicado y enruta `/api/v1/notifications/**` a `http://vg-ms-sigrc-notifications:8084`, el nombre anterior del contenedor, que se conserva como alias de red (el servicio y el contenedor se llaman `vg-ms-notifications`, como el proyecto de GitLab). Controles equivalentes si alguien llegara directo al contenedor: toda ruta exige JWT válido del realm y el rol de la operación (`denyAll()` por defecto) y del actuator solo responden `health` e `info`, sin detalles. `DeploymentExposureTest` lee el `docker-compose.yml` versionado y falla si el servicio publica un puerto (`ports` o `network_mode`), si expone otro que no sea 8084, si sale de `sigrc-network`, si el actuator expone algo más que `health` e `info` o si el contenedor deja de correr con `cap_drop: ALL` y `no-new-privileges`. La red se crea con `scripts/setup-network.sh`. Es una bridge de scope local, que solo existe en el host. El script explica por qué no es `internal`: el servicio necesita salida hacia la base, Keycloak y SMTP, y la entrada ya está cerrada porque no publica puertos. En el VPS, `scripts/setup-network.sh --verify` comprueba la red real sin mostrar IPs. Falla si la red no es bridge local, si este servicio publica un puerto o está en otra red, o si más de un contenedor de la red publica puertos (solo puede hacerlo el gateway). |
| Pruebas de autorización (SEC-023) | `NotificationRestSecurityTest` levanta la aplicación con su cadena de seguridad real: sin token responde **401** en cada endpoint, y con un token válido pero sin el rol responde **403** (DOCTOR que crea una notificación manual o manda el correo de bienvenida, CASHIER que desactiva, un rol ajeno a la aplicación que lee la bandeja o reporta actividad). `TenantAndOwnershipSecurityTest` cubre otra organización y otro destinatario. |

## Base de datos

El servicio usa su propio cluster de Supabase, `ms-notifications` (PostgreSQL 17, esquema `public`),
con la cuenta `ms_notifications_app`: puede leer, crear y actualizar `notifications` y leer y crear
`notification_reads`, nada más (no borra, no es superusuario, no salta RLS). La API pública de
Supabase no ve las tablas: tienen RLS activo, sin permisos para `anon` ni `authenticated`, y una sola
política para esa cuenta. El esquema se administra desde DataGrip; el servicio no crea ni modifica
tablas al arrancar.

### Fechas y horas

`created_at`, `updated_at` y `read_at` son **instantes en UTC** guardados como `timestamp` sin
zona: el servicio los sella con `Constants.SYSTEM_ZONE` (ver [Zonas horarias](#zonas-horarias)) y la
API los devuelve con offset `Z`. Los comentarios de cada columna en la base dicen lo mismo.

### Diccionario de datos

**`notifications`**: una notificación por fila; baja lógica por `status`.

| Columna | Tipo | Nulo | Regla |
|---|---|---|---|
| `id` | uuid | no | PK `pk_notifications`, generado por el servicio |
| `organization_id` | varchar(100) | no | tenant del JWT; `ck_notifications_organization_not_blank` |
| `type` | varchar(50) | no | `LOW_STOCK`, `EXPIRING_SOON`, `NEW_*`, `ACTIVITY_<ENTIDAD>_<ACCION>`; no vacío |
| `title` | varchar(200) | no | no vacío |
| `message` | text | no | no vacío y hasta 1000 caracteres (`ck_notifications_message_length`) |
| `severity` | varchar(20) | no | `INFO`, `WARNING` o `CRITICAL` (`ck_notifications_severity`) |
| `source_service` | varchar(50) | no | servicio de origen; no vacío |
| `reference_id` | varchar(100) | sí | recurso de origen; deduplica con `type` y `organization_id` |
| `target_roles` | text[] | no | roles destino; con `target_user_id`, al menos un destinatario (`ck_notifications_audience`) |
| `target_user_id` | varchar(100) | sí | destinatario directo |
| `actor_user_id`, `actor_name`, `actor_role` | varchar(100/200/50) | sí | quién hizo la acción reportada por el front |
| `status` | varchar(20) | no | `ACTIVE` o `INACTIVE` (`ck_notifications_status`) |
| `created_at`, `updated_at` | timestamp | no | UTC; `updated_at >= created_at` (`ck_notifications_dates`) |

**`notification_reads`**: una lectura por usuario y notificación (antes era un JSONB `read_by` en
`notifications`; se normalizó para no guardar una colección en una columna).

| Columna | Tipo | Nulo | Regla |
|---|---|---|---|
| `notification_id` | uuid | no | FK `fk_notification_reads_notification` a `notifications.id`, `ON DELETE CASCADE` (las notificaciones solo se dan de baja lógica, así que en la práctica no se borra nada) |
| `user_id` | varchar(100) | no | usuario que leyó (claim `userId`); no vacío |
| `read_at` | timestamp | no | UTC, primera lectura |

PK `pk_notification_reads (notification_id, user_id)`: evita lecturas duplicadas y, al empezar por
`notification_id`, sirve también de índice de la relación. La API sigue devolviendo `readBy` como
objeto `{userId: instante}`: el adaptador lo arma con `jsonb_object_agg` sobre esta tabla, y marcar
como leída inserta la fila con `ON CONFLICT DO NOTHING` (solo si la notificación es de la organización).

### Índices

| Índice | Consulta que atiende |
|---|---|
| `uq_notifications_active_reference` (único, parcial: `status = 'ACTIVE' AND reference_id IS NOT NULL AND actor_user_id IS NULL`) | deduplicación del barrido: `INSERT ... ON CONFLICT` y `existsBy...`. `UniqueIndexGuard` lo verifica en el health de producción, sin bloquear: si falta, `/actuator/health` responde DOWN y el contenedor queda `unhealthy` (SEC-009-C) |
| `ix_notifications_org_status_created (organization_id, status, created_at DESC)` | bandeja: `WHERE organization_id = ? AND status = 'ACTIVE' ORDER BY created_at DESC LIMIT ?` |
| `ix_notifications_target_roles` (GIN sobre `target_roles`) | filtro por rol de la bandeja, `target_roles @> ARRAY[rol]` |
| `ix_notifications_target_user (target_user_id)`, parcial `WHERE target_user_id IS NOT NULL` | avisos dirigidos a una persona, `target_user_id = ANY(?)` |

Volumen previsto: unas decenas de notificaciones activas por organización y día (el barrido cada
5 minutos deduplica por referencia y las alertas de condición se apagan solas). La bandeja siempre
filtra por organización y estado y corta en `LIMIT` (50 por defecto, 200 como máximo), así que con el
índice compuesto basta; el GIN de roles queda para cuando una organización acumule muchas activas
dirigidas a roles distintos.

## Variables de entorno relevantes

En producción (imagen Docker) son **obligatorias**: `DB_R2DBC_URL`, `DB_USERNAME`, `DB_PASSWORD`,
`KEYCLOAK_BASE_URL`, `KEYCLOAK_CLIENT_ID`, `KEYCLOAK_CLIENT_SECRET`, `GATEWAY_URL` y `APP_BASE_URL`. Los valores por
defecto de abajo son los de desarrollo local.

- `DB_R2DBC_URL` (default `r2dbc:postgresql://localhost:5432/postgres`), `DB_USERNAME` (default `postgres`), `DB_PASSWORD`. En el despliegue apuntan al cluster `ms-notifications`
  por su pooler, con la cuenta `ms_notifications_app` (en el pooler de Supabase el usuario se escribe
  `ms_notifications_app.<ref-del-proyecto>`); los valores solo viven en el VPS.

- `SERVER_PORT` (default 8084)
- `KEYCLOAK_BASE_URL` (default `http://localhost:8080`) y `KEYCLOAK_REALM` (default `PRS04`): con ellos se
  arman el `issuer-uri` y el `token-uri`; `KEYCLOAK_ISSUER_URI` los reemplaza si hace falta.
  `KEYCLOAK_CLIENT_ID` (default `vg-ms-notifications`) y `KEYCLOAK_CLIENT_SECRET`: cuenta de servicio propia (ver "Cuenta de servicio")
- `JWT_ALLOWED_CLIENTS` (default `sigrc-backend`): clientes del realm para los que debe haberse emitido
  el token entrante (`aud` o `azp`), separados por coma (SEC-004-D). Solo hace falta definirla si cambia.
- `GATEWAY_URL` (default `http://localhost:8083`): base de las cuatro fuentes. `SERVICES_MEDICATIONS_URL`,
  `SERVICES_THERAPIES_URL`, `SERVICES_CONSULTATIONS_URL` y `SERVICES_APPOINTMENTS_URL` cambian una sola.

Ningún host del despliegue está escrito en el repositorio (STD-079): los valores por defecto
son los de desarrollo local, y en el VPS se definen `KEYCLOAK_BASE_URL`, `GATEWAY_URL` y
`APP_BASE_URL` en la copia real de `docker-compose.yml` (o en su `.env`).
- `NOTIFICATIONS_POLL_INTERVAL_MS` (default 300000 = 5 min; también define la ventana de "novedad")
- `NOTIFICATIONS_POLL_INITIAL_DELAY_MS` (default 60000)
- `NOTIFICATIONS_ON_DEMAND_MIN_INTERVAL_MS` (default 3000; mínimo entre dos revisiones de la misma organización disparadas al leer la bandeja)
- `NOTIFICATIONS_EXPIRATION_WARNING_DAYS` (default 30)
- `MAIL_HOST` (default `smtp.gmail.com`), `MAIL_PORT` (default 587), `MAIL_USERNAME`, `MAIL_PASSWORD`,
  `MAIL_FROM_NAME` (default `SisCáritas`) — correo de bienvenida. Con Gmail, `MAIL_PASSWORD` es una
  **contraseña de aplicación** de 16 caracteres, no la contraseña de la cuenta; vacío = no se envía.
- `APP_BASE_URL` (default `http://localhost:4200`) — a dónde apunta el enlace
  del correo; es la URL de la web, con el prefijo del `<base href>` del front, no la del gateway.
  Es un valor único: es el enlace que viaja dentro del mensaje.

No hay variables de CORS: el navegador no llama a este servicio directamente. El front pide a
`<gateway>/api/v1/notifications` y el gateway responde el preflight y pone los encabezados de
origen.

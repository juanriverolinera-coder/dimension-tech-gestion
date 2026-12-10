# Contrato Maestro Consolidado (v3) — Dimensión Tech
**Rama activa de C2:** `feature/c2-android-release-version` (base del PR #57, `a84309e`) | **Sucursal:** Caseros, Buenos Aires.
**Estados permitidos:** `PENDIENTE`, `IMPLEMENTADO SIN VALIDAR`, `VALIDADO AUTOMÁTICAMENTE`, `VALIDADO EN EQUIPOS REALES`.

## 1. Reglas de Jerarquía y Arquitectura (Inmutables)
1. **Prioridad absoluta:** Las decisiones operativas del propietario (Sección 2) prevalecen sobre pantallas previas o referencias externas (Odoo, Tango, El Monitor). No inventar funciones no pedidas.
2. **Stack técnico fijo:** PostgreSQL 16 (sin borrar datos ni migraciones), Backend Java 21 Spring Boot (`-Xmx1536m`), Frontend Web React/TypeScript (Propuesta A oficial, fondo claro y barra negra), Android nativo Kotlin + Jetpack Compose (Propuesta C oficial, tema oscuro). Verde para éxito y demo oculta en producción.
3. **Infraestructura cerrada:** Servidor Ubuntu 4 GB RAM (`192.168.0.31` / `dimensiontech.lan` ya resuelto por `dnsmasq`), Nginx HTTPS local, `systemd`, ARCA y Point apagados hasta homologación.
4. **Privacidad:** Tarifas reales privadas fuera de GitHub (`database/seeds/` y `.csv`/`.xlsx` en `.gitignore`). No fusionar `main` ni desplegar en producción sin aceptación integral.
5. **Referencias técnicas base (R01–R18):** Se mantienen vigentes las definiciones de datos, auditoría, seguridad, inventario doble (repuestos/accesorios), etiqueta solo con N° de orden (sin PIN ni datos personales) y trazabilidad documentadas en `docs/`.

## 2. Decisiones Operativas Prioritarias del Propietario (v2/v3)
Estas reglas corrigen defectos detectados en pruebas reales y habilitan modificar las pantallas necesarias:
- **[UX-01] Fichas interactivas en todos los listados:** Al buscar o hacer clic en un empleado, dispositivo, cliente o equipo (en Administración o Recepción), debe abrirse su ficha de detalle con datos completos y acciones permitidas (editar, vincular/revocar terminal, desbloquear cuenta `423` y resetear intentos fallidos).
- **[UX-02] Terminal autorizada una sola vez:** El Administrador vincula cada notebook o celular del taller UNA ÚNICA VEZ a la sucursal `CASEROS`, independientemente de qué empleado la use. Si la terminal ya es reconocida por navegador o Android, el Login oculta el campo "Código de vinculación" y permite ingresar solo con correo y contraseña. Mostrar errores claros en español (*"DNI ya registrado"*, *"Dispositivo no autorizado"*, *"Cuenta bloqueada"*).
- **[UX-03] Recepción continua en 1 sola pantalla (Web y Android):** Buscador universal por DNI, teléfono, nombre o IMEI. Si el cliente existe, mostrar ficha y equipos asignados para elegir uno en 1 clic o agregar nuevo equipo; si no existe, alta rápida de Cliente + Equipo en el mismo paso y salto directo al formulario de Orden de Reparación con ambos precargados.

### Identidad visual oficial

- La Propuesta A Web y la Propuesta C Android usan Exo 2 para encabezados y cifras y Montserrat para texto y controles. Paleta oficial `#0A84FF`, `#00C8FF`, `#000000`, `#0B111E`, `#FFFFFF` y `#F4F7FB`.
- Los logotipos oficiales son archivos suministrados por Administración. Mientras no estén cargados, se usa el nombre comercial como fallback. Las interfaces preservan la proporción del archivo.
- Administración edita el nombre, eslogan, pie y ambas variantes. El logo oscuro se usa en acceso y navegación y el claro en documentos Web, impresión y PDF del navegador. La etiqueta del equipo sigue usando únicamente el número de orden.

## 3. Cola Única de Ejecución Atómica (1 Subtarea por Corrida Horaria)
El agente autónomo debe ejecutar esta lista en orden estricto sin detenerse ni repetir auditorías generales:

| Orden | ID | Subtarea concreta a implementar y probar | Estado |
| :--- | :--- | :--- | :--- |
| **1** | **A1 (UX-01)** | Fichas interactivas de empleados, dispositivos, clientes y equipos con acciones de edición y desbloqueo `423`. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **1.1** | **A1.1 (UX-01)** | Desbloqueo administrativo de la cuenta desde la ficha del empleado. Restablece los intentos fallidos y las marcas temporales del bloqueo, conserva la contraseña y la vinculación y registra la auditoría. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **1.2** | **A1.2 (UX-01)** | Ficha de la terminal vinculada con revocación, reactivación y código temporal de reemplazo para la misma sucursal y puesto. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **1.3** | **A1.3 (UX-01)** | Ficha de clientes con contacto, observaciones, equipos y órdenes de sucursales autorizadas. Edición confirmada del perfil y mensaje claro para documentos duplicados. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **1.4** | **A1.4 (UX-01)** | Ficha de equipos con búsqueda por marca, modelo, IMEI o serie, último estado visible, clientes e historial autorizado. Edición confirmada y aviso de identificador duplicado. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **2** | **A2 (UX-02)** | Autorización única de terminal por sucursal, ocultamiento de código de equipo en login reconocido y mensajes de error claros en español. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **3** | **A3 (UX-03)** | Circuito continuo de Recepción en 1 pantalla (buscador universal + equipos del cliente + alta rápida + salto a orden precargada) en Web y Android. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **4** | **B1 (Analítica)** | Completar en Panel Gerencial: presentación ARS/USD en rankings, comparación contra período anterior y alertas/sugerencias de reposición por mínimo. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **5** | **B2 (Inventario)** | Gestión completa de cuarentena/devoluciones y generación/impresión de etiquetas QR gráficas escaneables (sucursal + SKU). | `VALIDADO AUTOMÁTICAMENTE` (local, backend y Web) |
| **5.1** | **B2, paso 1** | Clasificación del catálogo y servicios transaccionales para alta, cuarentena, devolución, reingreso y baja RMA. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **5.2** | **B2, paso 2** | API de altas, catálogo y cuarentena, historial auditable, etiquetas QR y resolución por sucursal. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **5.3** | **B2, paso 3** | Interfaz web de altas separadas, catálogo, devoluciones, cuarentena y etiquetas QR térmicas o A4. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **6** | **B3 (RRHH/Demo)** | Ficha laboral completa (legajo, historial, licencias, adjuntos) y panel demo con métricas iniciales en cero sin datos ficticios. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **6.1** | **B3, paso 1** | Migración y API de legajo, historial, licencias y adjuntos privados. Demo inicial sin datos simulados. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **6.2** | **B3, paso 2** | RRHH Web para Administración y Gerencia y vista Mi Legajo de solo lectura para empleados. | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **7** | **C1 (Infra)** | Optimización CI (sin duplicados, `npm ci`, descubrimiento SQL `LC_ALL=C`) y `scripts/deploy-linux.sh` + `init-db-prod.sh` idempotentes para Ubuntu 4GB RAM (`dimensiontech.lan`). | `VALIDADO AUTOMÁTICAMENTE` (local) |
| **8** | **C2 (Android)** | Compilación APK release firmado con descarga en CI y endpoint seguro `/api/v1/app/version` para actualización sin desinstalar. | `VALIDADO AUTOMÁTICAMENTE` (local) |

### Evidencia de A1.1

- Backend: `POST /api/v1/admin/employees/{employeeId}/unlock` responde `204` al administrador, `403` a una cuenta autenticada sin rol de administrador y `401` sin sesión. `AdministrationControllerTest` cubre además el caso sin cuenta de acceso. `AuthServiceIntegrationTest` comprueba el desbloqueo de otro empleado en PostgreSQL, la conservación de la credencial y la vinculación, y la auditoría con actor y legajo.
- Web: `AdminPage.test.tsx` verifica la visibilidad según el rol, la cancelación, el envío de la acción independiente y el mensaje de éxito.
- Validación local: `/workspace/.dimension-tech-tools/run-dev test-backend` (238 pruebas) y, en `frontend/`, `npm run lint && npm test && npm run build` (30 pruebas). La prueba en equipos reales sigue pendiente.

### Evidencia de A1.2

- Backend: `AdministrationControllerTest` comprueba que la revocación y la reactivación rechazan a una cuenta sin rol de administrador. `AuthServiceIntegrationTest` verifica en PostgreSQL los datos de la ficha, el cierre de sesiones al revocar, la auditoría y el nuevo ingreso tras reactivar la misma terminal.
- Web: `AdminPage.test.tsx` comprueba apertura, detalle, cierre y permisos de la ficha, cancelación de la revocación, cambio de estado y solicitud de un código para un equipo de reemplazo en la misma sucursal y puesto.
- Validación local: `/workspace/.dimension-tech-tools/run-dev test-backend` (239 pruebas) y, en `frontend/`, `npm run lint && npm test && npm run build` (32 pruebas). La prueba en equipos reales sigue pendiente.

### Evidencia de A1.3

- Web: `CustomerPage.test.tsx` cubre apertura de la ficha, permisos de edición, confirmación y cancelación, guardado y mensaje de conflicto sin perder los datos ingresados.
- Backend: `AuthServiceIntegrationTest` cubre la respuesta HTTP 409 con mensaje en español, el acceso al historial por sucursal, el rechazo de la edición sin permiso y la persistencia del perfil conservando el documento.
- Validación local: `/workspace/.dimension-tech-tools/run-dev test-backend` (240 pruebas) y, en `frontend/`, `npm run lint && npm test && npm run build` (35 pruebas). Prueba en equipos reales pendiente.

### Evidencia de A1.4

- Web: `EquipmentPage.test.tsx` comprueba la búsqueda por IMEI, apertura de la ficha, acceso de solo lectura, confirmación de la edición y respuesta a un identificador duplicado.
- Backend: `AuthServiceIntegrationTest` verifica búsqueda por IMEI con y sin separadores, edición autorizada, conflicto de IMEI o serie y visibilidad por sucursal. El estado y la relación con clientes se derivan de las órdenes autorizadas. Los nombres de clientes requieren permiso adicional de consulta.
- La migración `0078_equipment_catalog_permissions.sql` habilita consulta, alta y edición en Recepción y consulta en Taller. Se aplicaron las 78 migraciones sobre PostgreSQL vacío y se reaplicó la última para comprobar sus permisos e idempotencia.
- Validación local: `/workspace/.dimension-tech-tools/run-dev test-backend` (241 pruebas) y `npm run lint && npm test && npm run build` en `frontend/` (38 pruebas). Prueba en equipos reales pendiente.

### Evidencia de A2

- Backend: `AuthServiceIntegrationTest` comprueba que dos empleados de la misma sucursal con puestos distintos usan la misma terminal, que la revocación invalida las sesiones y que el endpoint de reconocimiento deja de reconocerla. El puesto físico es informativo y cada sesión conserva los permisos del puesto laboral.
- Web: `App.test.tsx` cubre el campo oculto en una terminal reconocida, su apertura manual y la solicitud del código en una terminal sin autorización.
- Android: `AccessErrorsTest` cubre los mensajes de acceso y `TerminalLoginScreenTest` comprueba la visibilidad del código en Compose.
- Validación local: `/workspace/.dimension-tech-tools/run-dev test-backend` (241 pruebas), `npm run lint && npm test && npm run build` en `frontend/` (40 pruebas) y `gradle :app:testDebugUnitTest :app:assembleDebug` en `android/` (15 pruebas unitarias y APK debug). El APK de pruebas de interfaz se compiló inicialmente con una selección local. Identidad oficial y C1 verifican la compilación del conjunto completo. La ejecución en equipo o emulador sigue pendiente.

### Evidencia de B1

- Los informes conservan los filtros por sucursal y fechas. La facturación y los rankings de ventas netas separan ARS y USD. Los importes se mantienen en la moneda de origen.
- La comparativa muestra período actual, anterior y variaciones absolutas y porcentuales. Los rangos mensuales usan el mes calendario previo y los demás rangos el tramo inmediatamente anterior de igual duración. Una actividad nueva frente a una base cero se presenta como «Sin base anterior».
- Las alertas ordenan los faltantes por criticidad y se pueden filtrar por depósito, tipo de inventario y ausencia de stock. El disponible incorpora el efecto de reservas y bloqueos. La sugerencia muestra las unidades que faltan para llegar al mínimo y es informativa.
- Administración central puede consultar el consolidado. Los roles con alcance de sucursal, incluida Gerencia, quedan limitados a sus sucursales autorizadas. Los perfiles operativos quedan fuera de los informes gerenciales.

- `mvn test` pasó 255 pruebas sin omisiones sobre PostgreSQL 16.16 con las 81 migraciones. `ManagementReportsPostgresIntegrationTest` cubre ARS/USD, consolidación, comparación y permisos por sucursal, y alertas al mínimo y sin stock. `npm run lint && npm test && npm run build` pasó con 51 pruebas web.

### Evidencia de B2, paso 1

- La migración `0079_inventory_item_classification_quarantine.sql` clasifica el catálogo existente sin cambiar `tipo_producto`. Conserva el SKU global y añade índices por sucursal. El saldo de cuarentena de este paso se lleva por depósito como parte del stock bloqueado.
- Los movimientos nuevos conservan el tipo histórico y registran su clasificación de negocio en `tipo_movimiento_b2`. Los casos antiguos de cuarentena de taller y proveedor conservan su circuito. Para ítems con varios depósitos, el servicio exige indicar el depósito de origen.
- `InventarioB2Test` e `InventarioB2IntegrationTest` cubren clasificación, SKU, saldos, permisos, trazabilidad y errores en PostgreSQL. Se aplicaron las 79 migraciones sobre una base PostgreSQL 16 vacía y `mvn test` ejecutó 244 pruebas con cero fallos, errores u omisiones.

### Evidencia de B2, paso 2

- API bajo `/api/v1/inventario` con alta de repuestos y productos, catálogo e historial paginados, envío a cuarentena, devolución de cliente y resolución. Las consultas aplican permisos por sucursal y depósito. El costo unitario es visible únicamente para administración.
- La migración `0080_inventory_b2_sale_prices.sql` agrega precios de venta simultáneos en ARS y USD. El precio histórico sigue disponible para los consumidores existentes.
- Las etiquetas contienen un PNG de 256 × 256 px y metadatos de impresión térmica de 50 × 25 mm y de plancha A4. Formato exacto: `DT-INV|SUC:<UUID de sucursal>|SKU:<SKU codificado por porcentaje en UTF-8>`. Los espacios se codifican como `%20`. El escáner debe enviar el texto completo como valor del parámetro `codigo` y la sucursal operativa como `sucursalId`.
- `InventarioB2ControllerIntegrationTest` cubre altas, filtros, precios, permisos, ciclo de cuarentena, historial, decodificación del PNG con ZXing y escaneo en la sucursal correcta. Se aplicaron las 80 migraciones en PostgreSQL 16 y `mvn test` completó 248 pruebas sin fallos, errores ni omisiones. La impresión física y el escaneo desde dispositivos siguen pendientes.

### Evidencia de B2, paso 3

- Inventario Web ofrece altas separadas para Taller y Mostrador, impresión del SKU recién generado, catálogo filtrable, validación de códigos con entrada manual o lector USB y movimientos de cuarentena con historial. Administración puede ingresar costos. Las reservas, ubicaciones y devoluciones a proveedor siguen disponibles desde Inventario.
- `EtiquetaQrPrintModal` consume el PNG del backend y prepara etiquetas de 50 × 25 mm o planchas A4 de 44 etiquetas por hoja, con cantidad configurable y estilos de impresión aislados.
- La API de alta acepta la descripción y `GET /api/v1/inventario/categorias?sucursalId=…` permite a Administración elegir una categoría activa.
- `InventarioB2Panel.test.tsx` cubre altas, permisos de costo, cuarentena, devoluciones, resoluciones, errores de escaneo y ambos formatos. `npm run lint && npm test && npm run build` pasó con 45 pruebas. `mvn test` pasó con 248 pruebas sobre PostgreSQL 16 con las 80 migraciones. La impresión física y la lectura desde dispositivos siguen pendientes.

### Evidencia de B3, paso 1

- `0081_rrhh_ficha_laboral_completa.sql` crea cuatro tablas aditivas con claves foráneas al personal y usuarios existentes. Incorpora el rol `GERENCIA`, disponible para la gestión de puestos de Administración, sin asignarlo a cuentas existentes. La migración se aplicó y reaplicó en una base de prueba sobre el esquema 0080 con Caseros y dos cuentas activas. Las filas preexistentes quedaron intactas.
- `/api/v1/rrhh` permite listar empleados por sucursal, leer la ficha, guardar el legajo, registrar historial, crear y resolver licencias y gestionar adjuntos. Administración global conserva el alcance entre sucursales. Los roles acotados respetan la sucursal y los empleados activos pueden leer su propia ficha y descargar sus adjuntos.
- Los adjuntos PDF, JPG y PNG tienen un límite de 10 MB y se comprueba su integridad por SHA-256 al descargar. El directorio privado se configura mediante `DIMENSION_TECH_RRHH_STORAGE_ROOT`. Los cambios en RRHH se auditan con actor e identificador del registro.
- La demo web de desarrollo parte de colecciones vacías y muestra conteos e importes en cero. Los informes gerenciales filtrados por sucursal excluyen productos de catálogo sin vinculación ni actividad en esa sucursal.
- `RrhhB3IntegrationTest` verifica persistencia, permisos propios y entre sucursales, descarga, borrado, integridad, límite de tamaño por HTTP e informes vacíos. `mvn test` completó 252 pruebas sin fallos, errores ni omisiones sobre PostgreSQL 16.16 con las 81 migraciones. `npm run lint && npm test && npm run build` pasó con 45 pruebas web.

### Evidencia de B3, paso 2

- `RrhhPage` abre la ficha desde el listado de la sucursal. Administración central puede seleccionar una sucursal activa y Gerencia trabaja con la asignada. `MiLegajoPage` comparte con RRHH las cuatro secciones de `FichaLaboral` y habilita la descarga de adjuntos propios.
- `rrhhApi.ts` usa la sesión autenticada de A2 y los endpoints de B3 para datos, historial, licencias y archivos. Al volver a cargar el listado, la API devuelve los campos operativos de empleados. La ficha consulta los datos guardados en RRHH.
- `RrhhPage.test.tsx` y `App.test.tsx` verifican el acceso según rol, la apertura y edición, el conflicto de legajo, historial, licencias, adjuntos, descarga autenticada y ausencia de escritura en Mi Legajo. `npm run lint && npm test && npm run build` pasó con 49 pruebas web. La validación local del backend y la demo corresponde al paso 1.

### Incidente de CI de backend del PR #56

- La reproducción de `849350e` con las tres bases limpias y los pasos de `backend-ci.yml` llegó a Maven. La prueba concurrente de Tesorería dejó un rol `ADMIN` en la base de esquema completo. Cuando se ejecutó antes de tres pruebas de conciliación de Mercado Pago, sus fixtures chocaron con la restricción única `uq_roles_codigo_21`. El resultado fue 252 pruebas, con tres errores.
- Los cuatro fixtures reutilizan `ADMIN_PRINCIPAL` del catálogo inicial y crean únicamente sus asignaciones de prueba. El workflow publica anotaciones y reportes Surefire cuando falla Maven. La repetición desde un checkout sin artefactos y tres bases PostgreSQL 16 nuevas pasó todas las verificaciones SQL y `mvn -B -f backend/pom.xml test` con 252 pruebas, cero fallos, errores u omisiones. Las 49 pruebas web, lint y compilación también pasaron.

### Evidencia de identidad oficial

- `0082_company_branding.sql` y `/api/config/branding` guardan y distribuyen la configuración. Las escrituras requieren sesión A2 de Administración. Los archivos PNG, WebP y SVG estático se guardan bajo el almacenamiento persistente y los reemplazos tienen trazabilidad.
- `0083_internal_assets.sql` separa por sucursal el registro de mobiliario y equipos de uso interno de las órdenes de clientes. La API y la pestaña de activos requieren Administración.
- Web usa los logotipos por variante en el acceso, barra lateral y documentos. Android carga el logo principal de la misma API y lo ajusta con `ContentScale.Fit`. Los tipos oficiales se empaquetan localmente con sus licencias OFL.

- Validación automática local: `mvn test` pasó 257 pruebas con las 83 migraciones y Maven generó el JAR. Web pasó lint, 53 pruebas y build. Android pasó `lintDebug`, 16 pruebas unitarias y compilación de APK de aplicación y de pruebas instrumentadas. Queda pendiente ejecutar las pruebas de interfaz en un dispositivo o emulador.

### Evidencia de A3 (UX-03)

- `GET /api/v1/reception/search` busca por DNI, teléfono, nombre, apellido o IMEI/serie con normalización de espacios y guiones. Devuelve la ficha básica, los equipos asociados en la sucursal consultada y hasta cinco órdenes recientes de esa sucursal.
- `POST /api/v1/reception/registrations` registra cliente y equipo, o agrega un equipo a un cliente activo, en una sola transacción. Ambos endpoints verifican la sesión y los permisos de sucursal de A2. La migración `0084_recepcion_continua.sql` guarda la relación antes de la primera orden. Los duplicados de documento o IMEI devuelven un conflicto en español y revierten el alta.
- Web y Android abren la orden con cliente, equipo y sucursal precargados. Android utiliza el lector de cámara para códigos e IMEI.
- Validación local: `mvn test` pasó 259 pruebas sobre PostgreSQL 16 con las 84 migraciones. Web pasó `npm run lint`, `npm test` (55 pruebas) y `npm run build`. Android pasó `testDebugUnitTest` (18 pruebas), `lintDebug`, `assembleDebug` y `assembleDebugAndroidTest`. Queda pendiente la prueba física en oficina, incluido el escaneo en un dispositivo Android.

### Evidencia de C2

- `GET /api/v1/app/version` devuelve los metadatos vigentes y marca la obligatoriedad. `POST /api/v1/app/releases` exige `configuracion.administrar` y verifica la firma, el paquete y los metadatos de un APK de hasta 150 MB. `GET /api/v1/app/download` exige una sesión activa o una terminal Android autorizada por A2.
- Configuración reúne razón social, CUIT de la empresa, contactos por sucursal, identidad y App Móvil. La migración `0085_android_releases_and_commerce.sql` agrega los datos comerciales, versiones auditables y el permiso asignado a roles administrativos. Los APK se conservan en `android-releases/` dentro del almacén persistente incluido en los respaldos.
- Android usa `keystore.properties` o credenciales de entorno para firmar release. Al iniciar consulta la versión, comprueba el tamaño y SHA-256 de la descarga y abre el instalador con `FileProvider`. CI conserva un APK firmado con su clave efímera para validación.
- Validación local: `mvn test` pasó 261 pruebas sobre PostgreSQL 16 con las 85 migraciones. Web pasó lint, 56 pruebas y build. Android pasó 20 pruebas unitarias, lint y compilación de APK debug, de pruebas instrumentadas y release. Se verificaron localmente firma y manifiesto con un APK firmado usando una clave temporal. Nginx pasó la prueba TLS con el límite ampliado exclusivo de publicación.
- Quedan la provisión del certificado de distribución en la configuración de oficina y la prueba física de actualización sin desinstalar en una terminal A2, con verificación de la vinculación después de instalar.

### Auditoría de cierre C1

| Bloque y alcance | Resultado local | Pendiente |
| --- | --- | --- |
| A1.1–A1.4 · Fichas Web y API | Flujos y permisos validados; se corrigió el estado global de A1. Android conserva sus pantallas operativas de clientes y equipos. | Aceptación de uso en oficina. |
| A2 · Vinculación y acceso Web/Android | Backend, Web y compilación de las pruebas instrumentadas validados. La CA instalada por el usuario se limita al host exacto `dimensiontech.lan`. | Reconocimiento, revocación y TLS en terminales reales. |
| B1 · Panel gerencial Web y API | Cálculos ARS/USD, comparativas, alertas y alcance por sucursal validados. | Aceptación de uso en oficina. |
| B2 · Pasos 1–3 de backend y Web | Clasificación, saldos, devoluciones, cuarentena, PNG QR, impresión Web y estados validados. Android conserva el flujo operativo de inventario existente. | Impresión térmica y A4, y lectura de las etiquetas en oficina. |
| B3 · Legajos Web y API, demo Web/Android | Permisos, descargas privadas y demo Web validados. Se retiraron las operaciones ficticias que quedaban en la demo Android y se añadió una prueba Compose de los estados en cero. | Ejecución de UI Android en dispositivo o emulador. |
| Identidad visual y activos internos | Marca dinámica Web/Android, archivos por variante y registro Web de activos por sucursal validados en el alcance acordado. | Prueba con los logos oficiales, comprobantes impresos y verificación de la UI Android. |
| A3 · Recepción continua | `VALIDADO AUTOMÁTICAMENTE` (local). Búsqueda, alta rápida y orden precargada en Web y Android. | Aceptación del circuito en oficina, incluida la lectura por cámara Android. |
| C2 · Distribución Android | `VALIDADO AUTOMÁTICAMENTE` (local). Publicación y descarga protegidas, validación de APK y compilación release firmada. | Probar en oficina la actualización con el certificado de distribución y comprobar que conserva la vinculación A2. |

### Evidencia de C1

- `scripts/deploy-linux.sh` instala artefactos versionados y activa `/opt/dimension-tech/current`. El backend escucha en loopback y systemd permite escritura persistente bajo `/var/lib/dimension-tech`. Los legajos viven en `files/rrhh` y la marca en `files/branding`. Nginx sirve Web y API bajo el mismo origen HTTPS.
- `scripts/init-db-prod.sh` aplica las migraciones en orden estable con huellas y registro transaccional. El ensayo local repitió la instalación sobre PostgreSQL 16 y recuperó la base, un legajo y un logo con `backup-linux.sh` y `restore-linux.sh`. Confirmó el rechazo de respaldos alterados y destinos ocupados. La prueba de Nginx usó un certificado LAN de laboratorio y verificó TLS, redirección, SPA, proxy API y bloqueo de Actuator.
- GitHub Actions conserva `test-backend`, `test-android`, `validate-postgres`, `validate-frontend` y `api-runtime` para PR a `main`. Maven, npm y Gradle reutilizan caché de dependencias. Las bases PostgreSQL de cada job son nuevas. Se concentró la validación Web en un flujo y los SQL compartidos y el backfill histórico en `validate-postgres`. El ensayo de restauración también corre allí.
- Validación local final: 257 pruebas de backend sobre PostgreSQL 16 y JAR generado. El job optimizado se reprodujo con bases nuevas y pasó las mismas 257 pruebas. Web pasó `npm ci`, lint, 53 pruebas y build. Android pasó lint, 16 pruebas unitarias y compilación de ambos APK con URL LAN. También se verificaron la unidad systemd en un contenedor, la sintaxis de los scripts y los workflows con actionlint.
- La ejecución de UI Android en oficina y la instalación efectiva en el servidor `dimensiontech.lan` quedan pendientes. Las configuraciones y credenciales de producción permanecen bajo control del anfitrión.

## 4. Protocolo de Trabajo por Corrida
1. Tomar la primera fila no validada de la Sección 3.
2. Implementar los cambios en backend/frontend/Android, agregar sus pruebas unitarias, actualizar la tabla de la Sección 3 con el commit SHA y hacer `git commit` + `git push` (GitHub Actions validará el CI integral automáticamente por cada push).
3. Entregar informe de 3 párrafos breves: (1) commit SHA y cambio realizado, (2) estado del CI del commit anterior, (3) siguiente fila de la cola.

## 5. Registro Histórico Consolidado (Commits previos verificados)
- `beee7db` / `8d82054` / `e1c552a`: Filtros de fechas y bloqueo de informes gerenciales a no administradores (`VALIDADO AUTOMÁTICAMENTE`).
- `5c050ed` / `44d0f7e`: Restricción de vista demo en producción (`IMPLEMENTADO SIN VALIDAR`).
- `544a7d8` / `843a61b` / `fb73795` / `ea51fbe`: Rankings de consumo y ventas netas separados en ARS y USD (`IMPLEMENTADO SIN VALIDAR` en CI).
- `3c67194`: Aprobación de decisiones operativas v2.

# Contrato Maestro Consolidado (v3) — Dimensión Tech
**Rama de Administración y legajo:** `feat/admin-erp-layout-legajo` (desde `main`) | **Sucursal:** Caseros, Buenos Aires.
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
| **3** | **A3 (UX-03)** | Circuito continuo de Recepción en 1 pantalla (buscador universal + equipos del cliente + alta rápida + salto a orden precargada) en Web y Android. | `PENDIENTE` |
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

### Evidencia de C2

- `GET /api/v1/app/version` devuelve los metadatos vigentes y marca la obligatoriedad. `POST /api/v1/app/releases` exige `configuracion.administrar` y verifica la firma, el paquete y los metadatos de un APK de hasta 150 MB. `GET /api/v1/app/download` exige una sesión activa o una terminal Android autorizada por A2.
- Configuración reúne razón social, CUIT de la empresa, contactos por sucursal, identidad y App Móvil. La migración `0085_android_releases_and_commerce.sql` agrega los datos comerciales, versiones auditables y el permiso asignado a roles administrativos. Los APK se conservan en `android-releases/` dentro del almacén persistente incluido en los respaldos.
- Android usa `keystore.properties` o credenciales de entorno para firmar release. Al iniciar consulta la versión, comprueba el tamaño y SHA-256 de la descarga y abre el instalador con `FileProvider`. CI conserva un APK firmado con su clave efímera para validación.
- Validación local: `mvn test` pasó 261 pruebas sobre PostgreSQL 16 con las 85 migraciones. Web pasó lint, 56 pruebas y build. Android pasó 20 pruebas unitarias, lint y compilación de APK debug, de pruebas instrumentadas y release. Se verificaron localmente firma y manifiesto con un APK firmado usando una clave temporal. Nginx pasó la prueba TLS con el límite ampliado exclusivo de publicación.
- Quedan la provisión del certificado de distribución en la configuración de oficina y la prueba física de actualización sin desinstalar en una terminal A2, con verificación de la vinculación después de instalar.

### Correcciones posteriores al despliegue en Caseros

- El Panel de control carga el informe gerencial B1 al entrar. Configuración y Activos internos tienen acceso directo en el menú de Administración. Configuración incluye el alcance C2, incorporado desde el PR #58 a esta rama basada en `main`. Se conserva la migración original `0084` para actualizar instalaciones con historial SQL de A3.
- La ficha RRHH conserva sus rutas y también responde en `/api/v1/employees/{id}`. El legajo y el historial pueden faltar y los subrecursos de puesto, sesiones y terminales conservan la autorización por sucursal.
- `0086_deposito_operativo_sucursales.sql` crea un depósito principal donde falta uno operativo. El aprovisionamiento inicial y la activación de sucursales reutilizan esa lógica. El alta de inventario selecciona el depósito principal y muestra un aviso visible si no hay depósito activo.
- Validación local: 261 pruebas de backend sobre PostgreSQL 16, 56 pruebas Web con lint y build, y 18 pruebas Android. Se reprodujo la migración sobre sucursales preexistentes y se comprobó que Caseros obtiene su depósito y que otro depósito operativo se conserva. Queda pendiente verificar estos flujos en la próxima instalación de Caseros.

### Administración y legajo digital

- Administración abre el Dashboard al iniciar sesión. El menú agrupa Recursos Humanos, Inventario, Proveedores, Finanzas y Equipos en Administración del negocio. Configuración reúne Comercio y Sucursales, Logos e Identidad, Impresoras y Comprobantes y App Android.
- `GET /api/v1/admin/reports/visuals` conserva el alcance B1. Entrega facturación diaria por moneda, actividad por sucursal y técnico, estados de órdenes y saldos de caja y bancos. El Dashboard combina estas series con alertas de stock y la comparativa de B1.
- RRHH consume `GET /api/v1/employees/{id}` para abrir la ficha. La migración `0087_legajo_digital.sql` agrega la Ficha Base y clasificación cronológica de adjuntos. Cuando falta una ficha base, se muestran los datos ya registrados en Personas y el legajo anterior. Los documentos previos aparecen en General.
- La Ficha Base y las carpetas de Ingreso, Desarrollo y Egreso usan los permisos y la auditoría de RRHH. Las lecturas de fichas se sirven sin caché HTTP. El alcance cubre los datos y documentos solicitados para la gestión del legajo.
- Validación local: 262 pruebas con `mvn test` en PostgreSQL 16 tras aplicar 87 migraciones, ensayo de instalación y restauración, y 56 pruebas Web con lint y build. Queda la comprobación del empleado y las impresoras reales en Caseros.

### Dashboard, inventario comercial y alta de personal

- El Dashboard consulta tanto el consolidado como una sucursal. Administración del negocio incluye Informes como pantalla propia y Configuración mantiene sus cuatro accesos diferenciados. La migración `0089` alinea el permiso con los códigos administrativos heredados.
- Inventario conserva un depósito operativo por sucursal. La migración `0088` agrega el saldo disponible de Salón de Ventas dentro del total del producto y registra las transferencias internas sin alterar el consolidado ni la cuarentena.
- `POST /api/v1/employees` crea y asigna al empleado junto con la Ficha Base en una transacción. `GET /api/v1/employees/{id}` carga el legajo, el puesto y sus permisos independientemente del historial de sesiones y terminales, disponible en sus subrecursos.
- Validación local: 89 migraciones sobre PostgreSQL 16, instalación y restauración, 264 pruebas de backend y 58 pruebas Web con lint y build. Las pruebas cubren el alta, la ficha sin historial y la transferencia en ambos sentidos. Falta repetir el circuito con datos de Caseros.

### Ajustes de navegación, personal y comercio

- La navegación lateral tiene desplazamiento vertical acotado al viewport. Configuración reúne razón social, CUIT y nombre comercial, y centraliza el alta, la edición y la habilitación de sucursales con dirección, localidad, provincia, teléfono y horarios.
- RRHH recupera la ficha aunque existan campos históricos incompatibles. El personal con otro tipo de documento puede actualizar sus datos sin completar un DNI. El perfil de permisos se aplica al cambiar de puesto mediante A2 y queda visible antes de guardar.
- Validación local: 90 migraciones en PostgreSQL 16, 266 pruebas de backend y 63 pruebas Web con lint y build. Queda pendiente la comprobación en una terminal real de Caseros.

### Catálogo comercial y accesos de Administración

- La migración `0091` separa las categorías de taller de los rubros comerciales, recupera rubros existentes y asegura un depósito operativo por sucursal. El alta selecciona el depósito principal y Productos permite crear rubros y guardar marca, modelo y color.
- RRHH ofrece «Ver / Editar ficha» por empleado. El administrador principal conserva el acceso a las cuatro áreas de Configuración a través del permiso global.
- Validación local en PostgreSQL 16 con 91 migraciones y una actualización desde `0090` con sucursales preexistentes. Pasaron 267 pruebas de backend, 63 pruebas web, lint y compilación web. Queda pendiente comprobar los flujos en Caseros.

### Depósito único y compatibilidad con datos heredados

- La migración `0092` completa los depósitos operativos faltantes y garantiza el permiso de Configuración del administrador principal. Inventario infiere el depósito único en altas y movimientos, incluso para devoluciones sin existencias previas. Los formularios muestran el depósito único sin selector y conservan los rubros y atributos de la migración 0091.
- En RRHH, la acción de edición queda debajo de los datos de cada fila. La ficha abre y permite editar empleados sin asignación laboral previa y con datos históricos incompatibles.
- Validación local en PostgreSQL 16 con 92 migraciones, 270 pruebas de backend, 63 pruebas web, lint y compilación web. Queda pendiente la comprobación en Caseros.

### Depósitos, legajos y permisos de sesión

- `GET /api/v1/inventory/warehouses` consulta depósitos operativos sin depender del catálogo. Con el selector global en Todas, la web usa la sucursal de sesión cuando está disponible, con Caseros como opción preferida para Administración central.
- `GET` y `PUT /api/v1/rrhh/empleados/{id}` abren y editan la ficha. Los estados laborales históricos se leen con sus equivalencias y la ficha conserva el funcionamiento sin sesiones ni terminales.
- La migración `0093` completa depósitos faltantes y concede los permisos `configuracion.*` al administrador principal. El login y `/api/v1/auth/me` devuelven permisos efectivos de la sesión. El backend mantiene el token opaco y verifica la autorización con la base.
- Validación local en PostgreSQL 16 con 93 migraciones, 272 pruebas de backend, 64 pruebas web, lint y compilación web. Queda pendiente validar en Caseros.

### Migración automática y reparación del esquema de Caseros

- El JAR incluye el SQL oficial y lo aplica al arrancar con el perfil `prod`. Comparte historial, huellas y bloqueo asesor con `scripts/init-db-prod.sh`. El arranque exige historial coherente y aplica el lote pendiente antes de JPA.
- La migración `0094` repara las tablas de legajo y salón, el alcance de sucursal de inventario y la clasificación de categorías. Concede todos los permisos `configuracion.*` a los roles administrativos activos.
- En PostgreSQL 16 se verificó el arranque del JAR desde 0080, la reparación de una base registrada hasta 0093, la reejecución de 0094 y el reinicio sin reaplicar migraciones. Pasaron 272 pruebas de backend y 64 web, lint y compilación. Queda pendiente la comprobación en Caseros.

### Reparación de rubros y permisos de Configuración por puesto

- `0095` repone y rellena las columnas del catálogo de categorías y concede `configuracion.*` al puesto activo Administración y supervisión. La autorización exige la asignación laboral y el perfil vigentes. Los cuatro accesos usan los permisos efectivos devueltos durante el ingreso.
- El JAR comprueba el catálogo físico durante el arranque de producción. Si faltan columnas aun con `0095` registrada, ejecuta su reparación bajo el bloqueo migratorio sin modificar el historial.
- El ensayo en PostgreSQL 16 elimina las tres columnas de una base con historial completo, arranca el JAR y comprueba la creación de rubros, la consulta y el alta de productos mediante HTTP. Queda pendiente verificar los flujos en Caseros.

### Compatibilidad de login con el esquema productivo

- La resolución de permisos de Configuración usa `rol_permisos` y los vínculos laborales de A2. Con `0096`, el alcance `PUESTO_SUPERVISION` exige ejercer el puesto activo de Administración y supervisión. El JAR asegura las concesiones al arrancar.
- La migración `0097_reparacion_integral_esquema_caseros.sql` se ejecuta en cada arranque con migración habilitada, incluso si el historial está al día. Restaura los objetos de Inventario y Legajos, asegura un depósito operativo por sucursal e inicializa en cero los saldos de salón faltantes. Conserva los saldos existentes.
- En RRHH, el legajo y la asignación laboral pueden existir sin cuenta de acceso. Administración puede habilitar la cuenta desde la ficha con una contraseña temporal, o deshabilitar el acceso y cerrar sus sesiones desde la misma ficha.
- El ensayo en PostgreSQL 16 reinicia el JAR con `puesto_permisos` ausente y verifica el login y `/api/v1/auth/me`. La prueba del puesto conserva su alcance cuando el rol es operativo y no habilita Configuración fuera del puesto. Falta comprobar el despliegue en Caseros.

### Operación comercial y multipuesto

- Inventario admite fotos JPG, PNG y WebP de hasta 5 MB en el alta y la edición de la foto. Los archivos se guardan en `DIMENSION_TECH_STORAGE_ROOT/products` y se descargan con sesión y permiso de inventario en la sucursal. La etiqueta QR se imprime desde un documento aislado con nombre comercial, SKU y nombre del ítem, en 50 × 25 mm o plancha A4.
- RRHH conserva una asignación laboral principal y permite seleccionar puestos adicionales asociados a esa asignación. El login, `/api/v1/auth/me` y el menú web usan la unión de permisos vigentes en la sucursal de la terminal. La transferencia a otra sucursal requiere asignar allí sus puestos adicionales.
- Proveedores registra los datos comerciales y crea la organización y el contacto principal en una sola transacción. El código interno se genera cuando se deja vacío.
- La migración `0098_operacion_comercial.sql` se registra en el historial de arranque del JAR. Se verificaron PostgreSQL 16, persistencia de fotos al reiniciar, alta comercial por API y pruebas web de ambas hojas de impresión. Queda pendiente la comprobación con la impresora física.

### Recepción, ventas y caja de mostrador

- La migración `0099_catalogos_mostrador.sql` garantiza los tipos de equipo iniciales, el estado Recibida, los cinco medios de pago activos y la Caja principal con su Puesto POS principal por sucursal. El JAR repite la reparación al arrancar con el historial al día. El alta de sucursales provisiona también su caja y POS.
- Clientes muestra tanto los equipos vinculados directamente como los equipos de sus órdenes visibles. En recepción se pueden crear y seleccionar cliente y equipo sin perder el borrador de la orden. El catálogo permite dar de alta un tipo desde el mismo formulario.
- Ventas selecciona Efectivo inicialmente y ofrece los otros medios disponibles. Los cobros electrónicos conservan sus requisitos de confirmación y tesorería. Caja preselecciona la caja y el POS principales. Configuración permite agregar cajas y puestos POS por sucursal.

### Recepción completa antes de emitir la orden

- Recepción guarda cliente y equipo seleccionados, falla, antecedentes, consentimientos y la evidencia inicial en una sola emisión. El comprobante incluye los elementos recibidos, el diagrama de seis vistas con marcas y notas, y las fotos iniciales. Desde la ficha pueden agregarse notas y adjuntos posteriores.
- `POST /api/v1/orders/reception` admite hasta seis imágenes JPEG, PNG o WebP, de 10 MB por foto. La clave de idempotencia cubre la orden y la evidencia completa. La migración `0100_recepcion_evidencia_inicial.sql` conserva las condiciones físicas históricas y agrega coordenadas, silueta e identificación de las fotos iniciales.
- El JAR se verificó con PostgreSQL 16. Se probó la emisión con accesorio y marcas en las seis vistas, la descarga de la foto, la nota posterior y el reintento sin duplicados. Una foto inválida revirtió la creación y limpió los archivos parciales. Queda pendiente la verificación en la impresora de Caseros.

### Ficha de taller y comprobante de recepción

- La migración `0107_ficha_recepcion_taller.sql`, incluida automáticamente por `ProductionMigrations`, amplía la recepción con el chequeo de 12 componentes, presupuesto estimado, anticipo declarado y referencia al desbloqueo cifrado.
- El comprobante ofrece A4 y ticket de 80 mm con los datos de recepción, seis vistas de daños y firma de aceptación. El patrón se incluye en la impresión solo si Recepción lo habilita expresamente. El PIN o contraseña queda en pantalla y su consulta requiere permiso de sucursal y se audita.
- La verificación física de la cámara y la impresión en Caseros quedan pendientes.

### Venta de mostrador y reimpresión

- La migración `0101_consumidor_final_y_ventas_del_dia.sql` registra un único cliente de sistema para ventas sin cliente seleccionado. Un saldo a favor requiere un cliente identificado, salvo su aplicación íntegra dentro de un cambio de la venta original.
- Al confirmar el cobro se limpia el carrito, se libera la clave del intento y se abre el ticket de inmediato. El ticket puede recuperarse desde las ventas del día de la sucursal, en horario local, e imprimirse en rollo de 80 mm u hoja A4. Si la venta ya tiene un comprobante fiscal autorizado vinculado se muestran sus datos, incluida la identificación separada de registros de homologación.
- El ensayo de arranque comprueba también la recepción completa con el diagrama de seis vistas. La comprobación con impresoras físicas y la autorización fiscal en producción quedan para Caseros.

### Tesorería inicial y referencias de mostrador

- La migración `0102_tesoreria_operativa_sucursal.sql` prepara la cuenta física de la caja principal y la cuenta bancaria operativa en ARS. Vincula transferencia, débito, crédito y Mercado Pago / QR, conserva las asignaciones válidas y repara los vínculos faltantes o inválidos. Se ejecuta al arrancar el JAR y al crear una sucursal. Se puede cambiar la cuenta vinculada desde Configuración → Comercio y Sucursales.
- Ventas y Point se consultan por número de venta. Las sesiones de caja llevan un número correlativo `CAJ-…` y el arqueo pide importes por nombre del medio. Los identificadores internos siguen disponibles para los clientes de API.
- Ventas y Caja devuelven el motivo de validación o conflicto y Web lo muestra en el formulario. El cobro Point conserva la confirmación del proveedor antes de asentar la venta.

### Códigos comerciales y comprobantes de mostrador

- La migración `0103_codigos_comerciales.sql`, descubierta por `ProductionMigrations`, cambia los SKU generados con UUID a un prefijo comercial de tres letras y un correlativo con un mínimo de tres dígitos. Conserva el ID, los movimientos, los renglones históricos y la resolución de etiquetas QR emitidas con el código anterior. El alta y la edición admiten códigos propios y códigos de barras del fabricante.
- El comprobante interno es la opción inicial de Ventas y caja. La selección A, B o C consulta la habilitación de ARCA. Tras confirmar el cobro se validan los datos del receptor y la alícuota aplicable antes de solicitar el CAE. La emisión queda asociada a la venta y usa una clave estable para recuperar o reintentar sin cobrar de nuevo. La integración vigente opera en homologación.
- El ticket térmico de 80 mm y la hoja A4 muestran cantidad, nombre con marca, modelo y color e importe en pesos alineado a la derecha. Los renglones nuevos conservan la descripción comercial registrada al vender. La homologación en vivo y la impresión física quedan para Caseros.

### Integraciones web y cobro de mostrador

- Configuración incluye la pestaña administrativa de Integraciones. ARCA permite seleccionar homologación o producción, guardar datos fiscales y cargar el par de credenciales. La activación requiere verificación en el entorno elegido y el selector de factura consulta ese estado. El almacén local predeterminado vive en `DIMENSION_TECH_STORAGE_ROOT/secrets` con permisos 0600 y admite el almacén externo ya configurado.
- La migración `0104_credenciales_mercado_pago.sql` conserva en PostgreSQL referencias opacas y estado de activación. Web permite guardar, verificar y activar las credenciales de prueba de Mercado Pago, vincular terminales Point a una caja de la sucursal y elegir la cuenta receptora. El circuito existente de Point opera en sandbox. QR independiente y enlaces de pago quedan pendientes de sus circuitos operativos.
- Ventas toma la sesión y el depósito únicos y calcula el pago principal como el saldo restante en centavos. Al promover un medio adicional a principal vuelve a pago único, sin duplicar ese medio.

### Entornos de Mercado Pago y administración de Point

- La migración `0105` registra el entorno de Mercado Pago y conserva las instalaciones existentes como Sandbox. Configuración reconoce `TEST-` y `APP_USR-`, guarda los secretos en el almacén y permite probar la conexión o activar con verificación automática.
- El descubrimiento y la vinculación administrativos usan la cuenta y el entorno activos. Al cambiar de entorno se desactivan las vinculaciones del anterior y pueden crearse nuevas para las mismas cajas. El procesamiento de cobros Point en Ventas utiliza el entorno de la cuenta y la caja vinculada.

- Sandbox admite `APP_USR-` si Mercado Pago identifica al titular como cuenta de prueba. El guardado respeta el entorno seleccionado y la verificación separa las cuentas de prueba de las reales.
- Las órdenes, cancelaciones y conciliación automática por consulta usan la cuenta y el entorno persistidos. Los webhooks y la importación de liquidaciones conservan el circuito de Sandbox. Queda pendiente la prueba del Point físico con la cuenta de Caseros.

### Referencias fiscales y etiquetas de caja

- Integraciones de ARCA permite elegir un comprobante reciente o buscarlo por número de venta, punto y número de comprobante, o CAE. Si coinciden varios, muestra tipo, entorno y estado para elegir antes de consultar o recuperar.
- Las pantallas de mostrador y Configuración usan etiquetas de caja numeradas por sucursal y distinguen la principal. Las operaciones conservan los identificadores internos ya asignados.

### Auditoría de cierre C1

| Bloque y alcance | Resultado local | Pendiente |
| --- | --- | --- |
| A1.1–A1.4 · Fichas Web y API | Flujos y permisos validados; se corrigió el estado global de A1. Android conserva sus pantallas operativas de clientes y equipos. | Aceptación de uso en oficina. |
| A2 · Vinculación y acceso Web/Android | Backend, Web y compilación de las pruebas instrumentadas validados. La CA instalada por el usuario se limita al host exacto `dimensiontech.lan`. | Reconocimiento, revocación y TLS en terminales reales. |
| B1 · Panel gerencial Web y API | Cálculos ARS/USD, comparativas, alertas y alcance por sucursal validados. | Aceptación de uso en oficina. |
| B2 · Pasos 1–3 de backend y Web | Clasificación, saldos, devoluciones, cuarentena, PNG QR, impresión Web y estados validados. Android conserva el flujo operativo de inventario existente. | Impresión térmica y A4, y lectura de las etiquetas en oficina. |
| B3 · Legajos Web y API, demo Web/Android | Permisos, descargas privadas y demo Web validados. Se retiraron las operaciones ficticias que quedaban en la demo Android y se añadió una prueba Compose de los estados en cero. | Ejecución de UI Android en dispositivo o emulador. |
| Identidad visual y activos internos | Marca dinámica Web/Android, archivos por variante y registro Web de activos por sucursal validados en el alcance acordado. | Prueba con los logos oficiales, comprobantes impresos y verificación de la UI Android. |
| A3 · Recepción continua | `PENDIENTE`. Queda el flujo único Web y Android que define UX-03. | Implementación y aceptación. |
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

# Aplicación Android — Dimensión Tech

Primera base funcional de Etapa 4 con Kotlin, Jetpack Compose y conexión a la API central.

## Incluye

- Inicio de sesión contra `POST /api/v1/auth/login`.
- Consulta de permisos efectivos.
- Cambio obligatorio de contraseña provisional.
- Cierre de sesión.
- Token cifrado con AES-GCM y clave protegida por Android Keystore.
- Restauración de sesión validando permisos contra el backend.
- Navegación inicial según permisos devueltos por la API.

## Configuración de API

La URL se configura mediante la propiedad Gradle `dimensionTechApiBaseUrl`. El valor predeterminado es ficticio (`https://api.dimensiontech.invalid/`) para impedir conexiones accidentales a un servicio inexistente.

La app usa por defecto la dirección compilada. Para editarla, mantené presionado el logo del acceso durante tres segundos y tocá **Confirmar URL** para guardarla. Se admiten el valor de Gradle, `https://dimensiontech.lan/` y direcciones HTTPS de `192.168.0.1` a `192.168.0.254` con puerto opcional. Al cambiar de servidor se descarta la sesión. **Usar URL de instalación** recupera el valor de Gradle para confirmar.

En debug y release la configuración base confía en las CA del sistema y las instaladas por el usuario para todas las conexiones, incluidas las direcciones IP. Instalá únicamente CA de confianza en los equipos del taller. El certificado debe incluir el nombre DNS o la IP correspondiente en el SAN.

La pantalla de acceso y el encabezado consultan `/api/v1/branding/public` y admiten la ruta web actual `/api/config/branding`. El logo oscuro se descarga del mismo servidor. El ícono adaptativo del lanzador se empaqueta al compilar y comparte el vector local `res/drawable/dimension_mark.xml` con el acceso sin conexión.

Para desarrollo con un backend local en el emulador Android, agregar en `~/.gradle/gradle.properties`:

```properties
dimensionTechApiBaseUrl=http://10.0.2.2:8080/
```

Para otra instalación, usar su URL HTTPS:

```properties
dimensionTechApiBaseUrl=https://HOST_DEL_BACKEND/
```

No guardar credenciales ni tokens en propiedades Gradle. HTTP está permitido únicamente en el build `debug`; el build `release` bloquea tráfico sin TLS.

## Compilar y probar

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

La app no se conecta a PostgreSQL y no confirma operaciones comerciales sin autorización del backend.

## Operaciones comerciales y financieras

La primera pantalla Compose de operaciones incluye accesos a ventas/devoluciones, caja, compras/recepciones, proveedores/cuentas por pagar y tesorería. Los contratos Retrofit se centralizan en `FinanceApi`. Para caja, se consulta el catálogo autorizado de sucursal (cajas, puestos, medios de pago y sesiones abiertas). Tesorería y conciliaciones siguen protegidas por la autorización de administrador en el backend.

La selección de productos, clientes, proveedores y sucursales todavía requiere IDs introducidos o recuperados desde los módulos de operación; se completará la integración de catálogos antes de declarar estos flujos listos para uso diario. No se simulan cobros externos ni se activa producción.

## Experiencia por puesto de trabajo

- Android consulta `GET /api/v1/auth/me/context` después de autenticar y obtiene la sucursal, el puesto laboral y el perfil de permisos asignados.
- No existe selector de sucursal ni selector de puesto en los workflows operativos. La app muestra exclusivamente el puesto y la sucursal devueltos por el backend.
- Los módulos visibles se derivan directamente de los permisos efectivos recibidos del backend. No hay una segunda tabla local de roles que pueda ocultar o conceder módulos de forma independiente.
- La cuenta administrativa ve la indicación de supervisión central; la administración de sucursales, empleados, puestos y terminales se realiza en la Administración Web.
- Cada operación utiliza el `branchId` del contexto autenticado. La API vuelve a verificar el alcance de sucursal y los permisos en cada operación.

## Vinculación de terminales y acceso

- Cada instalación Android genera y conserva un identificador aleatorio de terminal cifrado con Android Keystore.
- En el primer ingreso de un empleado se debe introducir el código temporal generado por Administración Web. El backend valida que el código corresponda a la sucursal y al puesto físico de esa terminal, lo consume una sola vez y registra el dispositivo.
- En ingresos posteriores se reutiliza el identificador registrado; no se permite cambiar la sucursal o el puesto físico desde Android.
- Una reasignación de terminal, transferencia de empleado o cambio de puesto se ejecuta desde Administración y revoca las sesiones anteriores. Al reconectar, Android debe volver a validar la sesión y el contexto antes de habilitar operaciones.
- Los permisos no se derivan de la terminal ni de la pantalla: corresponden al puesto laboral único asignado al empleado y se aplican en backend.


## Taller técnico Android y backend compartido

- Los técnicos con sucursal y permiso de consulta ingresan directamente a Taller. Se muestra el nombre del empleado y el puesto. Si falta el nombre se usa el correo de la sesión.
- Una OT sin presupuesto devuelve 404 en la consulta de presupuesto vigente. Se muestra «Todavía no hay presupuesto». Los errores HTTP de otras consultas se informan por separado.
- El selector muestra repuestos e insumos. Una búsqueda por código o nombre incluye los productos comerciales del catálogo de la sucursal.
- **Abrir cámara** inicia la captura del sistema y adjunta la foto a la OT mediante `POST /api/v1/orders/{orderId}/workshop-photos`. Requiere `intervenciones.ver` e `intervenciones.trabajar` en esa sucursal. El límite es 10 MB. No hay reenvío automático.

- La cola de Taller consulta `/api/v1/branches/{branchId}/workshop/orders`, que exige `intervenciones.ver` en la sucursal seleccionada.
- Las intervenciones, asignaciones, inicio, pausa y finalización se ejecutan mediante los endpoints del backend; Android no calcula transiciones ni tiempos.
- Los períodos y técnicos asignados se leen dentro de la intervención devuelta por `/api/v1/orders/{orderId}/interventions`; son registros persistidos por el servidor.
- Los permisos efectivos se consultan con `/api/v1/auth/me/permissions`. Para empleados, el backend deriva la única sucursal de su asignación laboral y rechaza cualquier `branchId` distinto si se envía. Android no presenta selector de sucursal ni de puesto. La selección local no otorga permisos.
- Calidad utiliza los controles y resultados del backend, que valida obligatoriedad, cierre y resultado general.
- Taller consulta las reservas de repuestos vinculadas a la orden y puede consumir o liberar el remanente mediante Inventario. Cada operación conserva las claves de idempotencia y validaciones de stock del backend.
- El catálogo de Inventario se obtiene por sucursal; la app no mantiene saldos locales ni replica reglas de reserva, consumo o liberación.
- La entrega sigue siendo una operación del backend: no se habilita desde Android si faltan calidad aprobada, presupuesto autorizado, intervenciones finalizadas o quedan reservas activas.


## Modo offline esencial

- Room conserva instantáneas de solo lectura de clientes, equipos, catálogos de recepción y órdenes por sucursal.
- Cada payload se cifra con AES-GCM y una clave independiente protegida por Android Keystore. La clave de ámbito combina un hash SHA-256 de la cuenta autenticada con la sucursal; no se guarda el token ni el correo como clave y no se mezclan datos entre cuentas/sucursales.
- Las instantáneas y el último conjunto de permisos vencen a las 24 horas. WorkManager elimina periódicamente las instantáneas vencidas; nunca elimina borradores.
- Si la última consulta de permisos fue verificada hace menos de 24 horas, la sesión puede abrirse en modo consulta cuando no hay red. Si no existe ese dato vigente, el inicio de sesión permanece bloqueado.
- Recepción permite guardar un único borrador local por cuenta/sucursal. El borrador no se envía ni se reintenta automáticamente.
- Los consentimientos de diagnóstico y tratamiento de datos no se conservan en el borrador: deben confirmarse nuevamente al registrar la recepción online.
- Al recuperar conexión, el usuario revisa el borrador y pulsa Confirmar recepción. Solo entonces se llama al backend, que vuelve a validar permisos, estados y reglas.
- El caché está limitado por una lista permitida. No se almacenan operaciones de ventas, caja, cobros, pagos, tesorería, conciliaciones ni comandos de stock/reservas.
- Sin conexión, los datos guardados son informativos y no habilitan acciones de escritura. Los datos locales pueden estar desactualizados y se identifican como tales en pantalla.
- Taller también conserva consultas de solo lectura: cola de órdenes por sucursal, intervenciones por orden (incluidos técnicos y períodos de trabajo) y controles/resultados de calidad por orden.
- Los permisos efectivos se guardan por cuenta y sucursal solo después de validarlos online. Ante una excepción de red se permite consultar el último conjunto verificado mientras no haya vencido; respuestas HTTP de rechazo no habilitan fallback.
- Las instantáneas de Taller usan claves de recurso y ámbito de sucursal separados, con el mismo cifrado AES-GCM y vencimiento de 24 horas.
- No se cachean presupuestos, tarifas, stock, catálogo de repuestos, reservas ni movimientos de inventario. Tampoco se guardan intervenciones nuevas, asignaciones, períodos, resultados de calidad, autorizaciones ni comandos para reintentar.
- Al cambiar de orden, la pantalla entra primero en modo de solo lectura y limpia los datos de la selección anterior. La sucursal no se puede cambiar desde Android. Solo vuelve a habilitar escrituras después de consultar online los permisos y todos los datos necesarios de la orden; si alguna consulta falla, permanece en modo de solo lectura.
- La recuperación de conexión es explícita mediante **Reintentar conexión y actualizar**. El botón vuelve a consultar permisos, cola, intervenciones, calidad y los datos online necesarios para la sucursal/orden seleccionada. Un error parcial mantiene bloqueadas las escrituras.
- No existe una cola de comandos offline ni un worker que los reproduzca. WorkManager se utiliza únicamente para limpiar snapshots vencidos; el borrador de recepción es un documento local y no se envía ni se ejecuta al recuperar conexión.
- En modo offline se ocultan o deshabilitan las acciones de escritura de Taller. Al volver la conexión, las operaciones deben ejecutarse de nuevo contra la API; el backend vuelve a validar permisos, sucursal, estado e invariantes.


## Sucursales, puestos y dispositivos — regla de negocio obligatoria

- **La sucursal se habilita desde Administración.** El administrador configura qué sucursal queda habilitada en cada dispositivo del local (recepción, puestos de técnicos y finanzas). La sucursal operativa queda vinculada al dispositivo/instalación; no es un selector libre para los puestos.
- **Recepción, técnicos, caja, finanzas e inventario no pueden cambiar de sucursal desde su workflow.** No deben mostrar un selector de sucursal ni aceptar un `branchId` elegido por el usuario. Si el dispositivo no tiene una sucursal habilitada, el puesto debe bloquear el acceso operativo y solicitar configuración a Administración.
- **Solo Administración puede configurar o modificar la sucursal asignada a un dispositivo.** La operación debe quedar auditada (administrador, dispositivo, sucursal anterior/nueva y fecha). La autorización debe verificarse en backend; ocultar el selector en Android/Web no es una barrera de seguridad.
- **Aislamiento estricto entre sucursales:** cada consulta, escritura, catálogo, caché offline, borrador, búsqueda, exportación y reporte operativo debe quedar limitada a la sucursal asignada al dispositivo y a los permisos efectivos del usuario. Manipular un ID de sucursal en una petición no puede permitir leer ni modificar datos de otra sucursal.
- **Excepción de supervisión:** solo el administrador, desde su workflow de Administración, puede consultar una vista consolidada de todas las sucursales para controlar los indicadores generales del negocio. Esa vista es de supervisión/consulta; las operaciones sobre cada sucursal siguen requiriendo seleccionar el contexto autorizado y las reglas específicas del backend.
- La vista consolidada debe mostrar indicadores agregados y permitir desglosar por sucursal sin mezclar ni exponer datos operativos a los demás puestos. El acceso multi-sucursal nunca se hereda a recepción, técnicos, caja, finanzas ni inventario.
- **Offline:** el ámbito local debe derivarse de la identidad de cuenta y de la sucursal fijada por Administración en ese dispositivo. No debe existir cambio de sucursal desde el modo offline ni reutilizar snapshots de otra sucursal. Al modificar la asignación desde Administración, se debe invalidar o separar el ámbito local anterior y volver a validar permisos online.
- **Criterios de aceptación obligatorios:** (1) un usuario de puesto no puede cambiar la sucursal desde UI ni API; (2) cambiar manualmente el identificador en la petición devuelve rechazo; (3) dos dispositivos de sucursales distintas no comparten datos ni caché; (4) solo Administración puede asignar/reasignar sucursal a un dispositivo; (5) solo el administrador ve indicadores consolidados; (6) las pruebas cubren consultas, escrituras, búsquedas, adjuntos, exportaciones y modo offline.


## Firma y generación de APK de distribución

Los APK de distribución deben compilarse como `release`, con una URL HTTPS real y firma propia de la instalación. Se puede usar `android/keystore.properties` (ignorado por Git) con `storeFile`, `storePassword`, `keyAlias` y `keyPassword`. Una ruta relativa se resuelve desde `android/`. El entorno de CI puede usar estas variables, que tienen prioridad:

- `ANDROID_RELEASE_STORE_FILE`: ruta absoluta al archivo keystore protegido.
- `ANDROID_RELEASE_STORE_PASSWORD`: contraseña del keystore.
- `ANDROID_RELEASE_KEY_ALIAS`: alias de la clave.
- `ANDROID_RELEASE_KEY_PASSWORD`: contraseña de la clave.

Ejemplo para el responsable técnico (no ejecutar en una notebook compartida; no guardar los valores en Git ni en archivos versionados):

```bash
export ANDROID_RELEASE_STORE_FILE=/ruta-segura/dimension-tech-release.jks
export ANDROID_RELEASE_STORE_PASSWORD='(cargar desde el gestor de secretos)'
export ANDROID_RELEASE_KEY_ALIAS='(alias entregado por el responsable de firma)'
export ANDROID_RELEASE_KEY_PASSWORD='(cargar desde el gestor de secretos)'

gradle :app:assembleRelease -PdimensionTechApiBaseUrl=https://HOST_DEL_SISTEMA/
```

El archivo resultante se genera en `app/build/outputs/apk/release/`. Antes de distribuirlo, el responsable debe verificar la firma con `apksigner verify --verbose --print-certs`, probar instalación y actualización en dispositivos autorizados y conservar el keystore con backup cifrado. No regenerar ni reemplazar la clave de firma al actualizar la aplicación.

**Protección incorporada:** cualquier tarea Gradle cuyo nombre solicite una variante `release` falla durante la configuración si falta algún dato de firma o si la URL API no es HTTPS real/no contiene el host ficticio `.invalid`. Los builds `debug` y sus pruebas no requieren estos secretos.


Para una nueva publicación, especificá `-PdimensionTechVersionCode=<código creciente>` y `-PdimensionTechVersionName=<versión>` al ejecutar `:app:assembleRelease`. Publicá el APK con esos mismos datos desde **Administración > Configuración > App Móvil (Android)**. El dispositivo descarga desde el servidor LAN con sesión o vinculación A2 y confirma la instalación mediante el instalador del sistema. La instalación sobre la versión anterior conserva los datos locales si el paquete y el certificado de firma coinciden.

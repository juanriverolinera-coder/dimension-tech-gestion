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

La pantalla inicial agrupa los módulos disponibles por seis puestos: Recepción, Taller técnico, Inventario y compras, Caja y ventas, Tesorería y Administración y supervisión. En teléfonos, el selector horizontal superior reemplaza la barra lateral de Web y el contenido principal permanece sobre fondo claro.

La navegación muestra únicamente módulos incluidos en los permisos efectivos de la sesión. Esta presentación no concede permisos: cada operación continúa protegida y validada por el backend. Los módulos operativos existentes se reutilizan; este cambio no agrega endpoints ni simula datos.


## Taller técnico Android y backend compartido

- La cola de Taller consulta `/api/v1/branches/{branchId}/workshop/orders`, que exige `intervenciones.ver` en la sucursal seleccionada.
- Las intervenciones, asignaciones, inicio, pausa y finalización se ejecutan mediante los endpoints del backend; Android no calcula transiciones ni tiempos.
- Los períodos y técnicos asignados se leen dentro de la intervención devuelta por `/api/v1/orders/{orderId}/interventions`; son registros persistidos por el servidor.
- Los permisos efectivos se vuelven a consultar por sucursal con `/api/v1/auth/me/permissions?branchId=...`. La selección del puesto no otorga permisos.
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
- Al cambiar de sucursal u orden, la pantalla entra primero en modo de solo lectura y limpia los datos de la selección anterior. Solo vuelve a habilitar escrituras después de consultar online los permisos y todos los datos necesarios de la nueva selección; si alguna consulta falla, permanece en modo offline/solo lectura.
- La recuperación de conexión es explícita mediante **Reintentar conexión y actualizar**. El botón vuelve a consultar permisos, cola, intervenciones, calidad y los datos online necesarios para la sucursal/orden seleccionada. Un error parcial mantiene bloqueadas las escrituras.
- No existe una cola de comandos offline ni un worker que los reproduzca. WorkManager se utiliza únicamente para limpiar snapshots vencidos; el borrador de recepción es un documento local y no se envía ni se ejecuta al recuperar conexión.
- En modo offline se ocultan o deshabilitan las acciones de escritura de Taller. Al volver la conexión, las operaciones deben ejecutarse de nuevo contra la API; el backend vuelve a validar permisos, sucursal, estado e invariantes.


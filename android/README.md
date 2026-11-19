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

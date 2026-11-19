# Aplicación web — Dimensión Tech

Cliente web React + TypeScript para operar el sistema de gestión del taller.

## Estado de esta entrega

Primera base funcional de Etapa 4:
- Inicio de sesión contra `POST /api/v1/auth/login`.
- Consulta de permisos efectivos mediante `GET /api/v1/auth/me/permissions`.
- Cambio obligatorio de contraseña provisional.
- Cierre de sesión contra `POST /api/v1/auth/logout`.
- Sesión bearer mantenida exclusivamente en memoria del navegador.
- Navegación que muestra módulos según permisos devueltos por el backend.
- Diseño adaptable a escritorio y móvil, con identidad azul, blanco y negro.

Módulos operativos conectados a la API real: clientes (consulta/alta/edición), equipos (catálogo/alta/edición), recepción de órdenes, seguimiento de intervenciones, presupuestos, calidad e inventario. No se simulan saldos ni movimientos.

## Desarrollo local

Requisitos: Node.js 22 y npm.

```bash
npm install
npm run dev
```

Vite reenvía `/api` a `http://localhost:8080` por defecto. Se puede cambiar mediante `VITE_BACKEND_TARGET`. La aplicación usa `/api/v1` en el mismo origen por defecto.

## Verificaciones

```bash
npm run lint
npm run test
npm run build
```

## Seguridad

- El backend es la autoridad de autenticación, permisos y reglas de negocio.
- No se persisten tokens en localStorage ni sessionStorage; al recargar la página se requiere iniciar sesión otra vez.
- Las operaciones financieras, fiscales y de inventario no se confirman sin respuesta del servidor.
- No se incluyen credenciales, certificados ni datos reales.

## Flujos comerciales y financieros en esta entrega

- Ventas: alta con asignación de cobro, consulta por ID, devoluciones y cambios con compensación.
- Caja: apertura, movimientos manuales idempotentes y cierre con recuento por medios.
- Compras: orden, aprobación y recepción parcial o total; las unidades aceptadas actualizan inventario.
- Proveedores: alta vinculada a persona/organización, facturas, cuenta corriente, solicitud/aprobación/confirmación de pagos y aplicación a facturas.
- Tesorería: consulta/alta de cuentas, transferencias bancarias y conciliaciones con autoemparejamiento.

La pantalla de caja consume `GET /api/v1/cash/catalog?branchId=...` (PR #29) para obtener cajas, puestos POS, medios de pago y sesiones abiertas. Tesorería está restringida por el backend a administradores. No se habilitan Point ni operaciones productivas. La conciliación manual de renglones y una UI más completa de pagos mixtos siguen pendientes.

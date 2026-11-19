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

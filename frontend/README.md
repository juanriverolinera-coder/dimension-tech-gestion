# Frontend

Aquí se desarrollará la interfaz web del sistema para computadoras y celulares.

Pantallas previstas:
- Panel principal.
- Alta de cliente y recepción de dispositivo.
- Detalle y seguimiento de orden de trabajo.
- Inventario y movimientos de repuestos.

## Prototipos conectados

- [Configuración inicial de ARCA](prototipos/configuracion-inicial-arca.html): asistente de cuatro pasos para datos fiscales, certificado, homologación y verificación.
- [Cliente administrativo ARCA](prototipos/arca-setup.js): inicio de sesión contra el backend, consulta/guardado de configuración, carga de credenciales, verificación remota, renovación segura y controles de emisión.

El asistente conserva el diseño original. Para utilizarlo, servilo desde el mismo origen que el backend (o detrás de un proxy HTTPS que enrute `/api` al backend). No abrir el HTML mediante `file://` ni publicarlo directamente en Internet como pantalla de producción. El token de sesión se mantiene solo en memoria y no se escribe en almacenamiento del navegador.

La tecnología definitiva del frontend general aún no está establecida. Este cliente es una integración funcional del prototipo con el contrato backend actual, no una aplicación frontend completa.

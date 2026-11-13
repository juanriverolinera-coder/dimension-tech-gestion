# Dimensión Tech — Backend central

API REST central construida con Java 21, Spring Boot y PostgreSQL. Los clientes web y Android deben comunicarse con esta API; nunca deben conectarse directamente a PostgreSQL.

## Estado de implementación

### Base técnica
- Proyecto Maven con Spring Boot 3.5.6.
- Configuración PostgreSQL mediante variables de entorno.
- `GET /api/v1/health`: liveness.
- `GET /api/v1/health/ready`: readiness con consulta `SELECT 1`.
- CI en GitHub Actions con PostgreSQL 16 para pruebas de integración.

### Autenticación y cuentas de empleados
- Inicio de sesión individual por email y contraseña.
- Contraseñas almacenadas con Argon2id; nunca se guarda la contraseña en texto plano.
- Tokens opacos de sesión; PostgreSQL guarda solamente el digest SHA-256.
- Sesiones con vencimiento, cierre de sesión y revocación por blanqueo o desactivación.
- Cinco intentos fallidos por defecto generan bloqueo temporal de 15 minutos. Ambos valores son configurables.
- Credencial provisional con vencimiento de 24 horas y cambio obligatorio en el primer acceso.
- Cambio de contraseña personal.
- Alta de usuario por administrador, ligada a una persona y empleado vigentes, con rol y sucursal opcional.
- Blanqueo administrativo: genera nueva clave provisional y revoca sesiones existentes.
- Desactivación de usuario: impide nuevos accesos y revoca sesiones sin borrar el historial del empleado.
- Permisos efectivos combinan permisos del rol y excepciones individuales; una denegación individual prevalece. Se admite alcance global o por sucursal.
- Auditoría de accesos, cambios de credencial, altas, blanqueos, desactivaciones y denegaciones administrativas.

## Endpoints implementados

| Método | Endpoint | Uso |
|---|---|---|
| GET | `/api/v1/health` | Estado del proceso |
| GET | `/api/v1/health/ready` | Verificación de conexión a PostgreSQL |
| POST | `/api/v1/auth/login` | Inicio de sesión |
| POST | `/api/v1/auth/logout` | Revocar sesión actual |
| POST | `/api/v1/auth/change-password` | Cambiar contraseña |
| GET | `/api/v1/auth/me/permissions` | Consultar permisos efectivos; acepta `branchId` |
| POST | `/api/v1/admin/users` | Crear cuenta de empleado (rol ADMIN) |
| POST | `/api/v1/admin/users/{userId}/reset-credential` | Blanqueo de credencial (rol ADMIN) |
| POST | `/api/v1/admin/users/{userId}/deactivate` | Desactivar cuenta (rol ADMIN) |

Las rutas autenticadas reciben `Authorization: Bearer <token>`. Las claves provisionales se devuelven una sola vez en la respuesta de alta/blanqueo; el administrador debe entregarlas al empleado por un canal seguro.

## Políticas configurables

| Variable | Valor por defecto |
|---|---:|
| `AUTH_MAX_FAILED_ATTEMPTS` | 5 |
| `AUTH_LOCK_MINUTES` | 15 |
| `AUTH_SESSION_HOURS` | 8 |
| `AUTH_TEMPORARY_CREDENTIAL_HOURS` | 24 |

La nueva contraseña debe tener entre 12 y 128 caracteres e incluir mayúscula, minúscula y número.

## Pruebas
El workflow `.github/workflows/backend-ci.yml` inicia PostgreSQL 16 y ejecuta las pruebas unitarias y de integración. La suite de integración recrea un esquema aislado de autenticación y comprueba alta, login, cambio de clave, blanqueo, revocación, desactivación, bloqueo por intentos fallidos y permisos por sucursal.

## Preparación inicial pendiente antes de producción
- Crear/provisionar de forma segura la primera cuenta con rol `ADMIN`; no existe una cuenta maestra ni contraseña predeterminada en el repositorio.
- Definir la matriz definitiva de permisos/roles y cargar sus catálogos.
- Confirmar políticas de MFA; las cuentas con `mfa_obligatorio` no deben considerarse listas para uso hasta implementar el segundo factor.
- Integrar pruebas con el esquema completo y las migraciones versionadas del proyecto, no solamente el esquema aislado de pruebas.
- Añadir límites de frecuencia por IP/origen, gestión de recuperación de credenciales y observabilidad/alertas de seguridad.
- Implementar módulos y APIs de negocio (clientes, equipos, recepción, órdenes, presupuestos, inventario, compras, ventas, caja y tesorería).

No desplegar ni habilitar para usuarios reales hasta completar estos puntos, revisar la matriz de permisos y ejecutar pruebas de seguridad e integración completas.

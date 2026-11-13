# Dimensión Tech — Backend central

API REST central con Java 21, Spring Boot 3.5.6, Maven y PostgreSQL 16. Web y Android consumen exclusivamente esta API; nunca acceden directamente a PostgreSQL.

## Estado de la etapa 3

**En desarrollo.** La base funcional inicial y el primer flujo de tesorería están implementados en esta rama de sincronización. No se declara cerrada la etapa hasta completar los flujos pendientes, pruebas de negocio y seguridad, contratos OpenAPI y staging.

## Capacidades implementadas en la base actual

- Autenticación individual, Argon2id, sesiones revocables, bloqueo por intentos fallidos y cambio de credencial provisional.
- Roles y permisos por sucursal, con denegación explícita prevalente.
- Clientes, catálogo de equipos, recepción/órdenes e intervenciones técnicas.
- Inventario, reservas, consumo, liberación y ajustes idempotentes.
- Presupuestos versionados y autorización de versión exacta.
- Compras y recepciones parciales.
- Caja: apertura, movimientos manuales idempotentes, arqueo y cierre.
- Ventas POS al contado y control de calidad con bloqueo de entrega.
- Tesorería inicial: consulta/alta de cuentas bancarias y depósito Caja → Banco con dos movimientos relacionados, referencia cruzada, idempotencia y transacción atómica.

## Tesorería y seguridad bancaria

Regla obligatoria: **solo ADMIN principal y ADMIN secundario pueden operar bancos**. El backend exige AuthService.requireAdministrator en cada endpoint de tesorería; no alcanza con ocultar botones en la interfaz.

El depósito Caja → Banco:
1. Bloquea la sesión de caja y la cuenta bancaria destino.
2. Comprueba que la sesión esté abierta y que ambas cuentas compartan moneda.
3. Registra una transferencia con egreso en la cuenta de caja e ingreso en la cuenta bancaria.
4. Vincula ambos movimientos a la misma transferencia y registra el egreso en el libro operativo de caja.
5. Usa claves idempotentes diferenciadas por sentido y un bloqueo transaccional para evitar duplicados.
6. Confirma todo en una única transacción; cualquier error revierte la operación completa.

Los movimientos confirmados no se editan ni eliminan. Las correcciones deben implementarse como movimientos compensatorios relacionados. Las referencias a secretos son identificadores de vault, nunca credenciales.

## Endpoints iniciales

| Método | Endpoint | Acceso |
|---|---|---|
| GET | /api/v1/treasury/accounts?branchId={uuid} | Administrador |
| POST | /api/v1/treasury/bank-accounts | Administrador |
| POST | /api/v1/treasury/cash-to-bank | Administrador |

Para depósito Caja → Banco se envían cashSessionId, bankAccountId, amount, currency e idempotencyKey. La API no acepta confirmación offline.

## Otras rutas existentes

- Salud: GET /api/v1/health, GET /api/v1/health/ready.
- Autenticación: POST /api/v1/auth/login, POST /api/v1/auth/logout, POST /api/v1/auth/change-password, GET /api/v1/auth/me/permissions.
- Administración: POST /api/v1/admin/users y operaciones de blanqueo/desactivación.
- Clientes, equipos, órdenes, intervenciones, inventario, presupuestos, compras, caja, ventas y calidad: consultar controladores bajo backend/src/main/java/ar/com/dimensiontech/gestion.

Las rutas autenticadas usan Authorization: Bearer <token>. Las credenciales temporales se entregan una sola vez por un canal seguro.

## Pendientes para cerrar la etapa 3

1. Proveedores, facturas, cuentas por pagar, pagos parciales y aplicaciones.
2. Conciliación y arqueos por cuenta/medio, transferencias bancarias generales y reversas compensatorias.
3. Pagos mixtos, tarjeta, transferencia, devoluciones, anulaciones y compensaciones.
4. Motor tarifario porcentual, vigencias, snapshots y redondeos aprobados.
5. Adaptador ARCA WSFEv1, homologación, consulta ante timeout y notas de crédito/débito.
6. Adaptador Mercado Pago Point N950, firma de webhooks, consulta verificadora, deduplicación, reintentos y conciliación.
7. Outbox/inbox, auditoría transversal, trazabilidad, observabilidad y saneamiento de logs.
8. OpenAPI versionado, validaciones, paginación, errores consistentes y límites de frecuencia.
9. Provisionamiento seguro de primer administrador, recuperación de credenciales y política MFA.
10. Pruebas de integración sobre PostgreSQL 16, concurrencia, idempotencia, rollback, seguridad y E2E por rol.
11. Manual técnico, configuración por ambiente, backups/restauración y staging.

## Criterio de aceptación

No cerrar Etapa 3 hasta que cada flujo crítico tenga pruebas de éxito, rechazo, permisos, concurrencia, idempotencia y rollback; los contratos API estén versionados; los integradores externos pasen sandbox/homologación; y la suite CI esté verde desde una base PostgreSQL 16 limpia.

## Restricciones

- No almacenar claves, tokens, certificados ni contraseñas en Git, frontend o logs.
- No activar cobros reales, facturación productiva ni despliegue productivo sin autorización expresa.
- No confirmar caja, bancos, pagos, stock definitivo o facturación offline.
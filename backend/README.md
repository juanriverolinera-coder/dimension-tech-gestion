# Dimensión Tech — Backend central

API REST central construida con Java 21, Spring Boot 3.5.6, Maven y PostgreSQL 16. Las aplicaciones web y Android se conectan exclusivamente a esta API; nunca acceden directamente a PostgreSQL.

## Estado de las etapas

Documentación vigente: [cierre de Etapa 2](../docs/plan/cierre-tecnico-base-datos.md) y [hoja de ruta](../docs/plan/hoja-de-ruta-construccion.md).

- **Etapa 2 — modelo de datos y PostgreSQL: CERRADA.** PR #2 y documentación asociada integradas en `main`. El esquema contiene 174 tablas, 16 migraciones y 11 archivos de pruebas SQL. CI aplica las migraciones desde una base vacía en PostgreSQL 16 y valida claves, restricciones y escenarios de integridad.
- **Etapa 3 — backend: EN DESARROLLO.** La base Spring Boot y los módulos operativos iniciales están implementados. La etapa no se considera terminada hasta completar las capacidades pendientes, contratos API, controles de seguridad y pruebas de extremo a extremo.
- **Etapa 4 — interfaces web y Android: NO INICIADA.** Comenzará una vez aceptado el backend.

## Arquitectura y reglas no negociables

- PostgreSQL es la fuente única de verdad.
- Una responsabilidad y un origen de datos por dominio; las pantallas no crean tablas.
- Relaciones por identificadores y FKs explícitas. No duplicar clientes, empleados, productos, pagos ni estados.
- Movimientos históricos inmutables; correcciones mediante movimientos compensatorios relacionados.
- El stock cambia solo con movimientos confirmados y transaccionales.
- Idempotencia en operaciones repetibles; bloqueos de fila y validación de saldo para concurrencia.
- Automatizaciones y eventos se centralizan; usar outbox/inbox para integraciones.
- Secretos, contraseñas, certificados y tokens nunca se guardan en Git ni en el frontend.

## Base técnica

- Java 21, Spring Boot 3.5.6 y Maven.
- PostgreSQL 16 mediante variables de entorno.
- `GET /api/v1/health`: liveness.
- `GET /api/v1/health/ready`: readiness con consulta a PostgreSQL.
- CI en GitHub Actions con una base para pruebas de servicios y otra base creada desde cero con las 16 migraciones.

## Capacidades implementadas

| Dominio | Alcance implementado |
|---|---|
| Autenticación | Login individual, Argon2id, token opaco, sesión con vencimiento, logout, revocación, bloqueo por intentos fallidos, cambio de clave provisional y cambio de contraseña |
| Usuarios y permisos | Alta, blanqueo y desactivación por administrador; permisos por rol y sucursal; denegación individual prevalece; auditoría de seguridad |
| Clientes | Alta, búsqueda/listado y consulta individual; control de documento duplicado |
| Equipos | Catálogo de tipos, marcas y modelos; alta y consulta; valida relación modelo/marca |
| Recepción y órdenes | Alta de orden, estado inicial RECIBIDA, historial, auditoría, listado y filtro por sucursal/estado |
| Intervenciones | Creación, asignación de técnicos, inicio, pausa, reanudación y finalización; períodos de trabajo |
| Inventario | Consulta, reservas, consumo, liberación y ajustes; saldo físico/reservado/bloqueado/disponible, bloqueos e idempotencia |
| Presupuestos | Versiones inmutables, snapshot de costos/precios, cálculo en servidor y autorización/rechazo de versión exacta |
| Compras | Órdenes, aprobación y recepciones parciales; cantidades aceptadas/rechazadas, stock y costo histórico |
| Caja | Apertura, ingresos/egresos manuales, arqueo y cierre con saldo teórico, contado y diferencia |
| Ventas POS | Venta al contado en efectivo, snapshot de precio/costo, descuento de stock, cuenta corriente, pago, aplicación y movimientos de caja/tesorería en una transacción |
| Calidad | Controles por orden, resultados de pruebas obligatorias, aprobación/rechazo y excepción auditada |
| Entrega | Bloqueo si falta calidad aprobada, presupuesto vigente autorizado, intervenciones completadas o quedan reservas activas |

## Endpoints implementados

| Método | Endpoint |
|---|---|
| GET | `/api/v1/health`, `/api/v1/health/ready` |
| POST | `/api/v1/auth/login`, `/api/v1/auth/logout`, `/api/v1/auth/change-password` |
| GET | `/api/v1/auth/me/permissions` |
| POST | `/api/v1/admin/users`, `/api/v1/admin/users/{userId}/reset-credential`, `/api/v1/admin/users/{userId}/deactivate` |
| POST / GET | `/api/v1/customers`, `/api/v1/customers/{customerId}` |
| GET | `/api/v1/equipment/catalog`, `/api/v1/equipment/{equipmentId}` |
| POST | `/api/v1/equipment` |
| POST / GET / PATCH | `/api/v1/orders`, `/api/v1/orders/{orderId}`, `/api/v1/orders/{orderId}/status` |
| POST / GET | `/api/v1/orders/{orderId}/interventions`, `/api/v1/interventions/{interventionId}/participants`, `/api/v1/interventions/{interventionId}` |
| POST | `/api/v1/interventions/{interventionId}/start`, `/pause`, `/complete` |
| GET | `/api/v1/inventory/stock` |
| POST | `/api/v1/inventory/reservations`, `/api/v1/inventory/reservations/{reservationId}/consume`, `/api/v1/inventory/reservations/{reservationId}/release`, `/api/v1/inventory/adjustments` |
| POST / GET | `/api/v1/orders/{orderId}/budgets/versions`, `/api/v1/budgets/{budgetId}/versions/{versionId}/authorization`, `/api/v1/orders/{orderId}/budget` |
| POST / GET | `/api/v1/purchases`, `/api/v1/purchases/{purchaseOrderId}/approve`, `/api/v1/purchases/{purchaseOrderId}/receipts`, `/api/v1/purchases/{purchaseOrderId}` |
| POST / GET | `/api/v1/cash/sessions`, `/api/v1/cash/sessions/{sessionId}/movements`, `/api/v1/cash/sessions/{sessionId}/close`, `/api/v1/cash/sessions/{sessionId}` |
| POST / GET | `/api/v1/sales`, `/api/v1/sales/{saleId}` |
| POST / PATCH / GET | `/api/v1/orders/{orderId}/quality-controls`, `/api/v1/quality-controls/{controlId}/tests/{resultId}`, `/api/v1/quality-controls/{controlId}/finalize`, `/api/v1/quality-controls/{controlId}/exception`, `/api/v1/quality-controls/{controlId}` |

Las rutas autenticadas reciben `Authorization: Bearer <token>`. Las credenciales provisionales se devuelven una sola vez al crear o blanquear una cuenta; deben entregarse por un canal seguro.

## Roles funcionales recuperados del diseño

- Administrador principal y administrador secundario.
- Recepción.
- Técnico.
- Cajero.
- Personal autorizado con permisos granulares.

La autorización se verifica en el servidor y por sucursal. **Solo los administradores pueden operar bancos; empleados y cajeros no tienen acceso bancario.** Un retiro de efectivo para depósito debe producir, dentro de una única operación transaccional, el egreso de Caja y el ingreso correspondiente en Bancos. Esta capacidad todavía debe implementarse y probarse.

## Pendientes obligatorios para cerrar la etapa 3

1. Motor de fórmulas tarifarias porcentuales, reglas de redondeo y carga de tarifas reales aprobadas.
2. Proveedores: ficha, facturas, validación, cuentas por pagar, pagos parciales y aplicaciones.
3. Pagos: medios mixtos, tarjeta, transferencia y Point; confirmación externa, idempotencia, reversas y conciliación. No acreditar por el mero HTTP 200 o webhook.
4. Ventas: pagos mixtos, devoluciones parciales/totales, anulaciones y movimientos compensatorios.
5. Tesorería: cuentas, bancos, movimientos, transferencias, conciliaciones y arqueos por medio; permisos exclusivos de administradores.
6. Transferencia Caja → Banco coordinada y atómica, con referencias cruzadas y prohibición de duplicar fondos.
7. Facturación fiscal: adaptador ARCA WSFEv1, snapshots fiscales, timeout/reconciliación y notas de crédito/débito. Homologación pendiente.
8. Mercado Pago Point N950: adaptador, webhooks firmados, consulta verificadora, reintentos y conciliación. No ejecutar cobros reales sin aprobación expresa.
9. Outbox/inbox, deduplicación de webhooks, reintentos y trazabilidad de eventos.
10. Auditoría transversal de cambios y operaciones críticas; logs saneados y observabilidad.
11. OpenAPI/contratos versionados, validación de entradas, errores consistentes y límites de frecuencia.
12. Provisionamiento seguro de la primera cuenta ADMIN, catálogo/matriz definitiva de roles y permisos, recuperación de credenciales y decisión formal sobre MFA.
13. Pruebas unitarias, integración, concurrencia, idempotencia, contrato API, E2E de reparación/venta/compra/caja/tesorería, seguridad y regresión.
14. Manual técnico de instalación, configuración, migraciones, backup/restauración y operación en staging.

## Restricciones de operación

- No crear una cuenta ADMIN ni contraseña predeterminada en el repositorio.
- No activar acceso bancario a empleados.
- No desplegar a producción ni habilitar usuarios reales hasta completar revisión de seguridad y pruebas de aceptación.
- No ejecutar pagos reales, facturación productiva ni operaciones irreversibles sin autorización expresa.
- La integración con servicios externos se mantiene detrás de adaptadores; no se filtran credenciales a clientes web/Android.

## Pruebas actuales y evidencia

El último CI de push del backend, ejecución [43501781407](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43501781407), terminó en éxito en el commit `db995c83497f255fb53be3483818935349dee218`. El job aplicó las migraciones 0001–0016 desde la rama de base, creó una segunda base PostgreSQL 16 desde cero y ejecutó Maven.

La suite actual contiene 25 pruebas: 15 pruebas de integración de servicios, más pruebas de políticas de autenticación, salud, esquema completo, hash de credenciales y generación de tokens. Resultado registrado: 0 fallas, 0 errores, BUILD SUCCESS.

**Esto valida el estado actual, no demuestra que todos los módulos pendientes estén implementados.** Cada nuevo módulo debe incorporar pruebas de éxito, rechazo, permisos, concurrencia, idempotencia y reversa cuando aplique.

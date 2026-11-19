
### Conciliación bancaria — validación aprobada

- Commit probado: `c3ed8824c16dbb9d9243be1c59cf3440365ba000`.
- Backend CI [#43528156114](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43528156114): **42 pruebas, 0 fallas, 0 errores, 0 omitidas; BUILD SUCCESS**.
- Esquema PostgreSQL [#43528156084](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43528156084): SUCCESS; migraciones 0001–0018 aplicadas desde base vacía.
- La integración valida extracto JSON, tres coincidencias automáticas, replay idempotente, diferencia cero y cierre de conciliación.
- Los archivos CSV/OFX y conectores bancarios automáticos no están incluidos todavía.
### Última ejecución consolidada de Etapa 3 (en progreso)

- Commit con código probado: `c3ed8824c16dbb9d9243be1c59cf3440365ba000`.
- Backend CI: [#43528156114](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43528156114) — 42 pruebas, 0 fallas/errores/omisiones.
- PostgreSQL schema: [#43528156084](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43528156084) — SUCCESS; migraciones 0001–0018 desde base vacía.
- Pruebas de integración añadidas: ciclo completo de proveedores/cuentas por pagar, transferencias Banco → Banco con reversa, conciliación de extracto y cierre.
### Transferencias bancarias generales

Además del depósito Caja → Banco, se incorporaron transferencias Banco → Banco y reversas compensatorias:

| Método | Endpoint | Acceso |
|---|---|---|
| POST | /api/v1/treasury/bank-transfers | Administrador |
| POST | /api/v1/treasury/bank-transfers/{transferId}/reverse | Administrador, con `Idempotency-Key` |

Las transferencias bloquean las dos cuentas en orden estable, verifican moneda y saldo de origen, registran egreso e ingreso vinculados en una transacción e impiden duplicados. La reversa crea dos movimientos compensatorios y marca la transferencia original como `REVERSADA`; nunca borra movimientos.

Validación: head `f5b8751b37a261e8a1afcf181fc47f3e30b1a50f`; backend CI [#43527045542](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43527045542), 41 pruebas sin fallas; esquema [#43527045544](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43527045544), SUCCESS.
### Verificación del módulo de proveedores y cuentas por pagar

- Commit probado: `493dce5b6158adb21aaa435e73c1efc13e5f0326`.
- Backend CI: [GitHub Actions #43526215272](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43525999657).
- Validación del esquema: [GitHub Actions #43526215292](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43526000137).
- Entorno: Java 21, Maven y PostgreSQL 16.16.
- Backend: **40 pruebas, 0 fallas, 0 errores, 0 omitidas; BUILD SUCCESS**.
- Esquema: migraciones 0001–0017 aplicadas desde una base vacía y validaciones de integridad completadas.
- La prueba de integración cubre alta de proveedor, factura, deuda, solicitud y aprobación de pago, registro de pago bancario ya ejecutado, aplicaciones parciales, rechazo de sobreaplicación, reversa y repetición idempotente.
- La creación de facturas, solicitudes de pago y reversas requiere `Idempotency-Key`; la migración 0017 agrega las claves e índices necesarios.

# Sistema de gestión de taller — Backend central

API REST central con Java 21, Spring Boot 3.5.6, Maven y PostgreSQL 16. Web y Android consumen exclusivamente esta API; nunca acceden directamente a PostgreSQL.

## Estado de la etapa 3

**En desarrollo.** La base funcional inicial y el primer flujo de tesorería están implementados en esta rama de sincronización. No se declara cerrada la etapa hasta completar los flujos pendientes, pruebas de negocio y seguridad, contratos OpenAPI y staging.

### Última verificación CI de la base anterior

- Commit: `16b4785a8e7aef0da0a3ab0f9811f2de7cd1522c`.
- Ejecución: [GitHub Actions #43523448283](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43523448283).
- Entorno: Java 21, Maven y PostgreSQL 16.16.
- Resultado: **34 pruebas, 0 fallas, 0 errores, 0 omitidas; BUILD SUCCESS**.
- Esta ejecución validó la corrección del workflow y el smoke test de las relaciones de proveedores. No valida los nuevos módulos agregados después de ese commit.

### Módulo de proveedores y cuentas por pagar — en validación

Se incorporó el primer flujo de gestión de proveedores, facturas y deuda a pagar. El nuevo código y la migración 0017 deben pasar CI en el head actual antes de considerarse aceptados.

- Alta y consulta de proveedores vinculados a una persona o a una organización.
- Alta de facturas con validación de importes, moneda, fechas y relación opcional con orden de compra/recepción.
- Validación de factura y generación de documento de deuda en la cuenta corriente del proveedor.
- Consulta de facturas y saldos pendientes.
- Solicitud y aprobación administrativa de pagos.
- Registro de pago ya ejecutado por un administrador en una cuenta bancaria; no inicia transferencias ni usa un proveedor de pagos externo.
- Aplicaciones parciales de pagos, control transaccional del saldo de factura/pago, idempotencia y reversas compensatorias enlazadas al libro general de cuenta corriente.
- Auditoría de acciones y protección de operaciones bancarias mediante AuthService.requireAdministrator.

Endpoints agregados:

| Método | Endpoint | Uso |
|---|---|---|
| GET/POST | /api/v1/suppliers | Consultar / crear proveedores |
| GET | /api/v1/suppliers/{supplierId} | Ver proveedor |
| GET/POST | /api/v1/suppliers/{supplierId}/invoices | Consultar / cargar facturas |
| POST | /api/v1/suppliers/invoices/{invoiceId}/validate | Validar factura y generar deuda |
| GET | /api/v1/suppliers/{supplierId}/account | Saldos por factura |
| POST | /api/v1/suppliers/{supplierId}/payments | Solicitar pago |
| POST | /api/v1/suppliers/payments/{paymentId}/approve | Aprobar pago (administrador) |
| POST | /api/v1/suppliers/payments/{paymentId}/confirm | Registrar pago ya ejecutado (administrador) |
| POST | /api/v1/suppliers/payments/{paymentId}/invoices/{invoiceId}/applications | Aplicar pago parcial |
| POST | /api/v1/suppliers/applications/{allocationId}/reverse | Revertir aplicación (administrador, Idempotency-Key) |

La migración `0017_supplier_payables_integrity.sql` añade controles de importes, unicidad de códigos/comprobantes, índices de vencimiento y aplicación idempotente. El smoke test de esquema y pruebas de política se ampliaron para cubrir estos objetos.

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

### Conciliación bancaria — API incorporada

La conciliación bancaria ya tiene servicio, endpoints y una prueba de integración PostgreSQL:

| Método | Endpoint | Función |
|---|---|---|
| POST | `/api/v1/treasury/reconciliations` | Crear conciliación desde extracto y autoemparejar coincidencias exactas |
| GET | `/api/v1/treasury/reconciliations/{id}` | Consultar cabecera, renglones y pendientes |
| POST | `/api/v1/treasury/reconciliations/{id}/details/{detailId}/match` | Asociar manualmente un renglón a un movimiento |
| POST | `/api/v1/treasury/reconciliations/{id}/close` | Cerrar si no quedan renglones pendientes y el saldo coincide |

Las operaciones exigen ADMIN en el backend. Se registran auditoría, claves idempotentes, coincidencias por importe/fecha/sentido/referencia y cierre bloqueado si existen diferencias o renglones sin conciliar. La prueba de integración cubre creación, repetición idempotente, autoemparejamiento y cierre.

**Limitación conocida:** la carga actual recibe los renglones del extracto como JSON; todavía no incluye importadores de archivos bancarios CSV/OFX ni conectores automáticos con bancos. El arqueo por cuenta de caja/medio y los flujos de tarjetas/MP/ARCA se mantienen como tareas separadas y no deben considerarse terminados por la conciliación bancaria.

### Estado de aceptación de PR #8

- Proveedores/cuentas por pagar: servicio y pruebas de integración incorporados.
- Transferencias Banco → Banco y reversas: servicio y pruebas de integración incorporados.
- Conciliación bancaria: servicio, API y prueba de integración incorporados.
- Head validado: `c3ed8824c16dbb9d9243be1c59cf3440365ba000`.
- Backend CI [#43528156114](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43528156114): **42 pruebas, 0 fallas, 0 errores, 0 omitidas; BUILD SUCCESS**.
- Esquema PostgreSQL [#43528156084](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43528156084): SUCCESS, migraciones 0001–0018 aplicadas y validaciones completas.
- La etapa no está cerrada: faltan pruebas y módulos de medios de pago mixtos, devoluciones/anulaciones, adaptadores ARCA WSFEv1 y Mercado Pago Point, webhooks/outbox/inbox, OpenAPI, hardening de seguridad/MFA completo, pruebas E2E de concurrencia y guía de despliegue/backup/restore.
- Las integraciones productivas requieren credenciales/certificados del titular y homologación; no se almacenan secretos en el repositorio ni se activan operaciones reales en esta etapa.

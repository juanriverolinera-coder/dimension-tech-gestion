# Punto de control — Etapa 3
Fecha: 2026-11-14

## Resultado de validación del código

Commit de código validado: `bcdd45235e790916a01dddb976a4119cc1f5d742`

- Backend CI: [run 43602483800](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43602483800) — **SUCCESS**.
- Job `test-backend`: todos los pasos completados correctamente, incluyendo migraciones de la rama, Java 21, base PostgreSQL de esquema completo y pruebas unitarias/de integración Maven.
- PostgreSQL 16: [run 43602483872](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43602483872) — **SUCCESS**.
- Job `validate-postgres`: migraciones 0001–0020 aplicadas desde una base vacía; controles estructurales y suites SQL 0001–0013 completados correctamente.
- No se habilitaron integraciones reales, pagos, facturación productiva ni despliegues productivos.

## Estado GitHub

- PR #8: `feature/backend-central-stage3-sync` → `main`, abierta y en borrador. No fusionada.
- PR #9: `audit/integridad-relacional` → `main`, abierta y en borrador. Su ciclo de inventario fue incorporado en PR #8 con renumeración a migración 0020 y prueba 0013; conservar abierta hasta completar revisión comparativa final.
- PR #7: arquitectura y esqueletos de Etapa 4, abierta y en borrador. Su rama es una base antigua y no debe usarse sin actualizarla desde el backend aceptado.

## Pendientes obligatorios antes del cierre de Etapa 3

1. Completar pagos combinados y medios de pago externos con idempotencia y conciliación.
2. Completar devoluciones, anulaciones y reversas compensatorias de ventas/cobros.
3. Completar el motor tarifario y sus reglas de vigencia/redondeo.
4. Implementar adaptadores ARCA y Mercado Pago Point en modo sandbox, con configuración vacía y desactivados por defecto; probar timeouts, notificaciones, firmas, duplicados y conciliación. No habilitar producción.
5. Implementar outbox/inbox, reintentos y procesamiento idempotente de eventos.
6. Publicar contratos OpenAPI versionados y validar DTOs, errores, paginación y permisos.
7. Completar MFA y recuperación segura de cuenta, límites de frecuencia y auditoría transversal.
8. Ampliar pruebas de concurrencia, seguridad, contratos y recorridos E2E de reparación, compras, ventas, caja y tesorería.
9. Preparar un entorno de staging, respaldos cifrados y una restauración comprobada.
10. Revisar permisos por rol/sucursal, privacidad, secretos y el historial Git antes de cualquier aceptación final.

## Regla de transición

La Etapa 3 permanece **EN DESARROLLO** hasta aprobar todos los criterios funcionales, de seguridad, operación y pruebas anteriores. La Etapa 4 no se inicia formalmente ni se fusiona ningún PR por este punto de control. Al cerrar Etapa 3, crear una rama nueva de Etapa 4 desde el commit aceptado y portar solo los componentes útiles de la arquitectura anterior.

## Revisión funcional de ventas y cobros — 2026-11-15

Archivos inspeccionados en la rama `feature/backend-central-stage3-sync`:
- `backend/src/main/java/ar/com/dimensiontech/gestion/sales/SalesService.java`
- `backend/src/main/java/ar/com/dimensiontech/gestion/sales/SalesController.java`
- `backend/src/main/java/ar/com/dimensiontech/gestion/treasury/TreasuryController.java`
- `db/migrations/0018_bank_reconciliation.sql`
- `db/migrations/0019_cash_payment_method_closure.sql`
- `db/tests/0011_sales_idempotency.sql`

### Hallazgos confirmados

1. **Venta POS:** el servicio crea la venta y sus detalles dentro de una transacción; valida caja abierta, sucursal/depósito, empleado vigente, cliente activo, producto, moneda, precio/costo y disponibilidad de stock.
2. **Cobro:** el flujo acepta únicamente el medio cuyo código es `EFECTIVO`, que afecte caja física y no requiera confirmación. Los otros medios se rechazan expresamente.
3. **Trazabilidad contable:** para la venta en efectivo se registran operación de pago, aplicación a documento de cuenta corriente, movimiento de tesorería, movimiento de caja y evento de auditoría.
4. **Idempotencia:** se normaliza una clave, se toma un bloqueo transaccional PostgreSQL y se compara el hash del contenido antes de devolver una venta previa.
5. **Stock:** la venta descuenta existencias con bloqueo de fila y control optimista de versión; registra movimiento de inventario asociado al detalle.
6. **API:** el controlador expone creación y consulta de ventas; no se encontró en este controlador una ruta para devolución o anulación.
7. **Devoluciones:** la migración 0020 aporta estructura y restricciones para devoluciones de inventario, pero eso no equivale a un flujo de devolución comercial completo que compense cobro, caja, tesorería, venta y stock.
8. **Tesorería:** el controlador expone cuentas, altas de cuentas bancarias, transferencias, reversa de transferencias y conciliaciones; esta inspección no demuestra todavía todos los controles de servicio ni sus pruebas de permisos.

### Riesgos y trabajo técnico a resolver antes de implementar

- Diseñar pagos múltiples por venta con importes por medio, moneda, cuenta de destino y estado de confirmación; exigir que la suma confirmada coincida con el total y que cada medio respete sus reglas de caja/tesorería.
- No contabilizar como cobro confirmado tarjetas, transferencias o proveedores externos hasta recibir confirmación verificable. Mantener operaciones pendientes separadas de los movimientos definitivos.
- Implementar devolución total/parcial y anulación mediante movimientos compensatorios append-only, con límites por cantidades e importes ya devueltos, idempotencia, permisos de autorización y auditoría.
- Definir cómo se repone stock según estado físico del repuesto devuelto (disponible, cuarentena o no reintegrable); no devolver automáticamente al stock vendible.
- Revisar la etiqueta de ambiente `produccion` usada en el registro de cobro interno en efectivo y contrastarla con las restricciones de esquema antes de cambiarla; no asumir que representa una integración externa.
- Revisar la normalización del contenido idempotente para líneas repetidas del mismo producto y la zona horaria usada al emitir documentos.
- Añadir pruebas de servicio y PostgreSQL para pagos mixtos, reintentos, concurrencia, cobros pendientes/rechazados, devoluciones parciales repetidas, devolución superior a lo vendido, caja cerrada, permisos y consistencia del ledger.

### Estado de este control

Esta revisión es de lectura de código y esquema; **no se implementaron todavía pagos mixtos ni devoluciones**, y no se afirma que esos circuitos estén probados. La Etapa 3 permanece abierta. El siguiente bloque de implementación debe empezar por definir el modelo de imputaciones de pago y sus invariantes SQL, antes de modificar el servicio de ventas.

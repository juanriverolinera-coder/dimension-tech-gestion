# Diccionario maestro — Dimensión Tech

Estado: consolidación de diccionarios por dominio. Esta documentación es la fuente de revisión previa al esquema PostgreSQL; no implica que existan migraciones ni una aplicación ejecutable.

## Documentos
1. [Identidad, organizaciones y dispositivos](01-identidad-organizaciones-dispositivos.md)
2. [Recepción, órdenes, reparación y garantía](02-recepcion-reparaciones-garantias.md)
3. [Productos, inventario y costos](03-productos-inventario-costos.md)
4. [Compras, ventas y devoluciones](04-compras-ventas-devoluciones.md)
5. [Agenda, comunicaciones, RRHH, reportes y seguridad](05-agenda-comunicaciones-rrhh-reportes-seguridad.md)
6. [Caja, fiscalidad, integraciones y archivos](06-caja-fiscal-integraciones-archivos.md)
7. [Pagos, aplicaciones y tesorería](../modelo-datos/pagos-aplicaciones-tesoreria.md)
8. [Organización, sucursales, tarifas y cuenta corriente](07-organizacion-tarifas-cuenta-corriente.md)
9. [Auditoría transversal de integridad relacional](08-auditoria-integridad-relacional.md)

## Convenciones obligatorias
- PostgreSQL; UUID PK; FKs tipadas; timestamps UTC.
- Dinero NUMERIC(18,2), cantidades NUMERIC(18,4), moneda ISO 4217.
- Snapshot inmutable de precio, costo, impuestos, moneda/tipo de cambio, receptor fiscal y versión aprobada.
- Historial append-only para stock, tesorería, pagos, auditoría y comprobantes confirmados.
- JSONB solo para payloads externos variables, metadata y snapshots controlados.
- Idempotencia y control de concurrencia para operaciones externas, offline, stock, pagos y secuencias.
- Secretos fuera de DB/repositorio, en vault; almacenar únicamente referencias.
- Desactivar maestros; no borrar operaciones confirmadas.

## Estado de cobertura por dominio

| Dominio | Diccionario de campos | Estado |
|---|---|---|
| Identidad/clientes/proveedores/dispositivos | Documento 01 | Primera especificación completa; revisión de integridad pendiente |
| Recepción/reparación/garantía | Documento 02 | Primera especificación completa; revisión de integridad pendiente |
| Productos/inventario/costos | Documento 03 | Primera especificación completa; orígenes FK pendientes |
| Compras/ventas/devoluciones | Documento 04 | Primera especificación completa; secuencias e impuestos pendientes |
| Agenda/tareas/comunicaciones | Documento 05 | Primera especificación completa; vínculos tipados pendientes |
| RRHH/reportes/seguridad | Documento 05 | Primera especificación completa; privacidad/permisos pendientes |
| Caja/tesorería/pagos | Documentos 06 y pagos-aplicaciones | Primera especificación; conciliación de cardinalidades pendiente |
| Fiscalidad ARCA | Documento 06 + integración ARCA | Primera especificación; revisión contable/normativa y homologación pendientes |
| Integraciones/sincronización/archivos | Documento 06 + integración Point | Primera especificación; contratos externos y seguridad pendientes |

## Bloqueantes para declarar el diccionario cerrado
1. Resolver todos los campos origen_tipo/origen_id y referencias polimórficas: deben reemplazarse por FK tipadas, tablas puente o un diseño con integridad real.
2. Normalizar secuencias y numeración para órdenes, ventas, compras, recepciones, devoluciones, presupuestos y comprobantes.
3. Consolidar pagos: operación externa, pago financiero, aplicación, tesorería y caja; verificar cardinalidades y restricciones de una sola fuente de fondos.
4. Cerrar campos fiscales y redondeos con contador conforme a régimen y normativa vigente.
5. Cerrar catálogo de estados, transiciones y permisos por acción/sucursal/campo sensible.
6. Verificar que toda FK apunte a una tabla/campo existente y que no haya ciclos de creación irresolubles; agregar FK circulares después de crear tablas.
7. Añadir índices únicos, parciales y de búsqueda; CHECKs, reglas de borrado y restricciones de concurrencia.
8. Preparar migración PostgreSQL inicial y ejecutar validación automática de esquema contra el diccionario.

## Regla de salida
No se considera terminado por la cantidad de tablas. El diccionario queda aprobado cuando no hay FK genéricas críticas, todas las tablas tienen campos/tipos/nulabilidad/reglas/índices, los estados y permisos están cerrados, y el esquema SQL generado pasa validación automática.

## Implementación y validación técnica
- [Auditoría transversal de integridad relacional](08-auditoria-integridad-relacional.md)
- [DDL PostgreSQL inicial](../../db/migrations/0001_initial_schema_draft.sql)
- [Constraints estructurales iniciales](../../db/migrations/0002_integrity_constraints_draft.sql)
- [Plan de pruebas de integración PostgreSQL](../pruebas/00-plan-pruebas-integracion-postgresql.md)

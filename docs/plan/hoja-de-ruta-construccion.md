# Hoja de ruta de construcción — la instalación

Última actualización: 2026-11-13

## Estado general

| Etapa | Alcance | Estado |
|---|---|---|
| Etapa 1 | Relevamiento funcional, reglas y arquitectura de módulos | Cerrada como especificación base |
| Etapa 2 | Diccionario relacional, esquema PostgreSQL, migraciones e integridad | **CERRADA** |
| Etapa 3 | Backend central Java/Spring Boot, reglas, permisos, transacciones, integraciones y pruebas | **EN DESARROLLO** |
| Etapa 4 | Aplicación web React/TypeScript y aplicación Android Kotlin | Pendiente; comienza al aceptar Etapa 3 |
| Etapa 5 | Aceptación de negocio, despliegue gradual y operación productiva | Pendiente |

La Etapa 2 está cerrada e integrada en `main`. La Etapa 3 ya tiene una base backend ejecutable y módulos operativos iniciales, pero aún no está terminada. No iniciar la construcción completa de interfaces de Etapa 4 antes de congelar los contratos API y superar las pruebas de aceptación del backend.

## Privacidad, neutralidad y datos de instalación

Aplicar obligatoriamente la [Política de privacidad, datos de instalación y secretos](../seguridad/politica-privacidad-y-secretos.md). El repositorio no debe incluir identidad del negocio, datos fiscales, cuentas, equipos ni identificadores de integraciones. Todo dato propio se carga durante la instalación; las integraciones externas comienzan desactivadas y sin vincular.

## Principios de arquitectura obligatorios

- PostgreSQL es la fuente única de verdad.
- Java/Spring Boot concentra reglas de negocio, validaciones, permisos y transacciones.
- Web y Android consumen la API; nunca se conectan directamente a PostgreSQL.
- Los módulos tienen una responsabilidad y un origen de datos canónico.
- Las pantallas no crean tablas ni definen el modelo.
- Relaciones por UUID y claves foráneas tipadas; revisar 1:1, 1:N y N:M y eliminar relaciones innecesarias.
- No duplicar clientes, empleados, productos, pagos ni estados.
- Movimientos confirmados e históricos son inmutables; las correcciones se registran como movimientos compensatorios relacionados.
- El stock cambia solo mediante movimientos confirmados.
- Idempotencia, bloqueos y validación de saldos para operaciones repetibles/concurrentes.
- Automatizaciones y eventos centralizados mediante outbox/inbox.
- Secretos fuera de GitHub, del código y del frontend.

## Etapa 2 — Modelo relacional y PostgreSQL

**Estado: CERRADA.**

Entregables:
- Diccionario relacional y reglas de cardinalidad.
- 174 tablas, 16 migraciones y 11 pruebas SQL.
- Validación PostgreSQL 16 desde una base vacía.
- CI estructural: 174 PK, al menos 451 FK y 30 CHECK.
- Integridad de tarifas, pagos, inventario, credenciales, reservas, compras parciales, tesorería y ventas idempotentes.

Evidencia y límites: ver [Cierre técnico de la base de datos](cierre-tecnico-base-datos.md). El cierre habilita el desarrollo backend; no significa que los flujos comerciales completos estén probados ni que la base esté desplegada en producción.

## Etapa 3 — Backend central

**Estado: EN DESARROLLO.** Rama de trabajo: `feature/backend-central-base`. Seguimiento: [PR #3 Backend central — base Spring Boot](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/3).

### Base implementada y probada
- Java 21, Spring Boot 3.5.6, Maven y PostgreSQL 16.
- Salud y readiness.
- Autenticación individual, hash Argon2id, sesiones opacas, vencimiento, revocación, bloqueo por intentos y cambio de credencial provisional.
- Usuarios, roles y permisos por sucursal; denegación individual prevalece.
- Clientes, catálogo/equipos, recepción/órdenes y secuencias por sucursal/año.
- Intervenciones técnicas y períodos de trabajo.
- Inventario, reservas, consumo, liberación y ajustes idempotentes.
- Presupuestos versionados con snapshot y autorización de versión exacta.
- Compras y recepción parcial.
- Caja, ventas POS en efectivo y control de calidad con bloqueo de entrega.
- CI registrado: 25 pruebas Maven sin fallas; migraciones 0001–0016 aplicadas desde cero en base PostgreSQL 16 separada.

### Trabajo obligatorio para cerrar la etapa
1. **Configuración y seguridad:** provisionamiento seguro de primera cuenta ADMIN; matriz definitiva de roles/permisos; recuperación de credenciales; MFA según política; límites de frecuencia y auditoría transversal.
2. **Tarifas:** motor de fórmulas porcentuales, reglas de redondeo y vigencias; importar solo valores reales verificados, nunca estimados.
3. **Proveedores y compras:** fichas de proveedor, facturas, validación, cuentas por pagar, pagos parciales y aplicaciones.
4. **Ventas y pagos:** medios mixtos, tarjeta, transferencia y Point; confirmación externa; ventas a cuenta corriente; devoluciones parciales/totales, anulaciones y reversas.
5. **Tesorería:** cuentas, bancos, movimientos, transferencias, conciliación y arqueos por medio de pago. Solo administradores pueden operar bancos. Empleados y cajeros no tendrán acceso bancario.
6. **Caja → Banco:** retiro para depósito debe crear en una sola transacción el egreso de caja y el ingreso en la cuenta bancaria, con vínculos cruzados, permisos y comprobante; impedir doble contabilización.
7. **Facturación ARCA:** adaptador WSFEv1, snapshot fiscal, numeración segura, timeout con consulta/reconciliación y notas de crédito/débito. Homologación antes de producción.
8. **Mercado Pago Point N950:** adaptador de órdenes, firma de webhooks, consulta verificadora, deduplicación, reintentos, conciliación y reversas. No acreditar por HTTP 200 ni por webhook no verificado.
9. **Eventos y archivos:** outbox/inbox, webhooks, reintentos, almacenamiento privado, referencias de archivos y saneamiento de datos.
10. **API:** OpenAPI versionado, DTOs/validaciones, errores consistentes, paginación, filtros, límites y permisos verificados en servidor.
11. **Calidad:** pruebas unitarias, integración, contrato, concurrencia, idempotencia, rollback, E2E de reparación/compra/venta/caja/tesorería, seguridad y regresión.
12. **Operación técnica:** configuración segura por ambiente, logs saneados, métricas, alertas, backups y restauración probada; documentación de instalación y mantenimiento.

### Criterio de aceptación de Etapa 3
- No quedan endpoints de negocio críticos sin autorización por rol/sucursal.
- Cada módulo tiene reglas y transacciones probadas; no hay saldos ni existencias editables que contradigan el libro de movimientos.
- Las operaciones críticas son seguras ante repetición, concurrencia, timeout y reversa.
- Las reglas bancarias se cumplen: solo administrador; depósito de efectivo sincronizado entre Caja y Bancos.
- Las integraciones externas pasan pruebas sandbox/homologación; ninguna credencial queda en el repositorio.
- Suite CI verde sobre PostgreSQL 16; pruebas E2E y de seguridad aprobadas.
- Contratos OpenAPI congelados para que Etapa 4 pueda consumirlos.

## Etapa 4 — Interfaces web y Android

**Pendiente.** Se inicia después del cierre de Etapa 3.

- Web React/TypeScript para administración, recepción, taller, caja, compras, inventario, ventas y reportes.
- Android Kotlin para recepción y tareas técnicas; almacenamiento local protegido.
- Interfaces responsive, accesibles, con prevención de errores y estados claros.
- Autorización de UI alineada con los permisos del backend; ocultar botones no sustituye seguridad del servidor.
- Sincronización offline limitada a operaciones autorizadas y resolución explícita de conflictos. Caja, pagos, stock confirmado y facturación no se confirman offline.
- Pruebas E2E por rol en staging y dispositivos reales.

Criterio de salida: flujos completos por rol contra el backend aprobado, sin acceso directo a PostgreSQL y con errores/conflictos controlados.

## Etapa 5 — Aceptación y producción

- Datos controlados y pruebas de aceptación del negocio.
- Capacitación y manuales por rol.
- Backups cifrados y restauración ensayada.
- Monitoreo, alertas, soporte y plan de reversión.
- Despliegue gradual con autorización formal del responsable del negocio.

## Decisiones del negocio que deben respetarse

- La instalación opera como taller con recepción coordinada; su ubicación se define durante la configuración inicial.
- La prioridad funcional es reparación de celulares, con venta de accesorios y repuestos.
- Roles funcionales definidos: administrador principal/secundario, recepción, técnico, cajero y personal autorizado.
- Solo administrador puede operar bancos; empleados no tienen acceso bancario.
- Los retiros de efectivo para depósito deben reflejarse en Caja y Bancos como movimientos coordinados.
- No habilitar pagos reales, facturación productiva ni despliegue productivo sin aprobación expresa.

## Insumos que se solicitarán solo cuando hagan falta

- Planilla original de tarifas para verificar importes, moneda y códigos de trabajo.
- Confirmación de decisiones comerciales no contenidas en los acuerdos existentes.
- Credenciales no se solicitan en el chat: se cargan directamente en el gestor seguro del entorno correspondiente.

# Registro de verificación, aceptación y salida a producción

Fecha de apertura: 2026-11-13.
Estado general: ABIERTO — no hay autorización de producción.

Este registro separa cuatro estados: implementado, probado automáticamente, aceptado por el negocio y habilitado en producción. Un CI verde no equivale a aceptación funcional ni a autorización de producción.

## Reglas críticas de aceptación

1. Solo ADMIN principal y ADMIN secundario pueden operar bancos.
2. Recepción, técnicos, cajeros y personal sin permiso bancario deben recibir 403 al invocar directamente cualquier endpoint bancario.
3. Una transferencia Caja → Banco registra egreso de caja e ingreso bancario en una única transacción; si falla un lado, se revierte toda la operación.
4. Los movimientos confirmados son inmutables; corregir mediante movimientos compensatorios relacionados.
5. Los pagos, facturas fiscales, operaciones de terminal y movimientos de tesorería tienen estados independientes.
6. Timeout de proveedor queda en resultado desconocido hasta reconciliar; no repetir ciegamente un cobro.
7. Caja, pagos, bancos, stock definitivo, ventas confirmadas y facturación no se confirman offline.
8. Ningún secreto se guarda en el repositorio, frontend, logs ni artefactos públicos.

## Matriz de pruebas de backend

| ID | Flujo | Prueba exigida | Resultado |
|---|---|---|---|
| BE-01 | Tesorería | Alta/consulta de cuentas con permisos de administrador | Pendiente |
| BE-02 | Bancos | Cajero intenta consultar banco vía API directa | Pendiente |
| BE-03 | Bancos | Técnico y recepción intentan mutar banco vía API directa | Pendiente |
| BE-04 | Caja → Banco | Transferencia atómica confirmada con dos movimientos relacionados | Pendiente |
| BE-05 | Caja → Banco | Fallo intermedio revierte ambos movimientos | Pendiente |
| BE-06 | Caja → Banco | Repetición de idempotency key no duplica fondos | Pendiente |
| BE-07 | Proveedores | Factura, obligación, pagos parciales y aplicaciones | Pendiente |
| BE-08 | Ventas | Devolución parcial/total con compensaciones | Pendiente |
| BE-09 | Pagos | Medio mixto y timeout externo reconciliado | Pendiente |
| BE-10 | ARCA | Homologación, timeout, consulta y nota de crédito | Pendiente |
| BE-11 | Point | Webhook firmado, deduplicado y verificado por consulta | Pendiente |
| BE-12 | API | OpenAPI, validación, paginación y errores consistentes | Pendiente |
| BE-13 | Seguridad | Sesiones, permisos, rate limit, secretos y auditoría | Pendiente |
| BE-14 | Integración | E2E reparación, compra, venta, caja y tesorería | Pendiente |

## Matriz de aceptación web y Android

| ID | Cliente | Escenario | Resultado |
|---|---|---|---|
| UI-01 | Web | Inicio de sesión, expiración y logout | Pendiente |
| UI-02 | Web | Navegación por rol y sucursal | Pendiente |
| UI-03 | Web | Recepción, orden, presupuesto y reparación | Pendiente |
| UI-04 | Web | Inventario, compra, venta y devolución | Pendiente |
| UI-05 | Web | Cajero opera caja, no bancos | Pendiente |
| UI-06 | Android | Login seguro y sesión revocable | Pendiente |
| UI-07 | Android | Órdenes asignadas, diagnóstico y tareas | Pendiente |
| UI-08 | Android | Captura de evidencias y checklist de calidad | Pendiente |
| UI-09 | Android | Offline solo en borradores/caché autorizados | Pendiente |
| UI-10 | Ambos | Conflictos, doble envío y reconexión | Pendiente |
| UI-11 | Ambos | Sin acceso directo a PostgreSQL | Pendiente |
| UI-12 | Ambos | Accesibilidad, responsive y manejo de errores | Pendiente |

## Evidencia CI registrada al abrir este plan

- Backend: run [43508105002](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43508105002), success en commit `b9df6659406d576859f289bcd5c555df496001e5`. Valida el backend base y PostgreSQL/migraciones; no cubre todas las funciones pendientes.
- Web: run [43509990867](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43509990867), success en el primer scaffold; se ejecuta CI de nuevo al cambiar el workflow.
- Android: run [43510218087](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43510218087) instaló correctamente SDK 35 y Build Tools, pero falló al compilar por incompatibilidad entre Java target 1.8 y Kotlin target 17. Corrección aplicada en commit `503ac6fc25ad4b65e1576f71e5b01c858fda9d8b`: ambos targets quedan fijados en JVM 17 en `android/app/build.gradle.kts`. La corrección está subida a la rama de PR #7; la nueva ejecución CI debe confirmar el resultado antes de aprobar Android.

## Requisitos externos antes de producción

- Certificados y credenciales ARCA cargados por el titular/contador en un gestor seguro; homologación aprobada.
- Credenciales Mercado Pago y terminal Point N950 configuradas en secretos del entorno; pruebas sandbox y conciliación aprobadas.
- Tarifas reales verificadas y aprobadas por el negocio.
- Infraestructura separada dev/staging/prod, TLS, backups cifrados, restauración probada, monitoreo y alertas.
- Capacitación, manuales, plan de rollback y aceptación formal del responsable.
- Aprobación expresa para habilitar cobros reales, facturación fiscal productiva y despliegue.

## Registro de aprobaciones

| Aprobación | Responsable | Fecha | Estado |
|---|---|---|---|
| Backend etapa 3 | Responsable técnico | — | Pendiente |
| Web/Android etapa 4 | Responsable técnico | — | Pendiente |
| Aceptación funcional | Responsable del negocio | — | Pendiente |
| ARCA / fiscal | Titular y contador | — | Pendiente |
| Mercado Pago Point | Titular de la cuenta | — | Pendiente |
| Habilitación de producción | Responsable del negocio | — | Pendiente |

No cambiar resultados a Aprobado sin evidencia enlazada y responsable identificado.

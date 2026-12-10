# Auditoría de conformidad: decisiones aprobadas y referencias externas

**Regla de precedencia:** (1) decisión explícita aprobada por el responsable de Dimensión Tech; (2) documentación funcional y visual del proyecto; (3) repositorios GitHub como fuentes de soluciones técnicas compatibles y con licencia comprobada; (4) software comercial como referencia de patrones, **nunca como especificación sustitutiva**. Ante diferencias, conservar lo aprobado; no inventar nuevas reglas.

## Fuentes comerciales consultadas el 7 de diciembre de 2026
- Odoo, documentación oficial de órdenes de reparación: https://www.odoo.com/documentation/master/applications/inventory_and_mrp/repairs/repair_orders.html — ingreso, confirmación y reserva de componentes, reparación, consumos reales, devolución y trazabilidad.
- Tango Gestión, Axoft, Stock: https://www.axoft.com/tango/software-de-gestion/soluciones/stock.php — depósitos, movimientos, etiquetas, inventarios e informes.
- Tango Gestión, formación operativa: https://www.axoft.com/tango/capacitacion/gestion-operatoria.html — integración de compras, ventas, caja, tesorería, anulaciones y stock.
- El Monitor: https://elmonitor.com.ar/servicio-tecnico/ — referencia pública del circuito revisión, diagnóstico, reparación y garantía; **no se comprobó que sea el programa de gestión al que alude el usuario**. No atribuirle funciones de software no documentadas.

## Matriz inicial de contraste

| Dominio | Requisito aprobado del proyecto | Patrón externo relevante | Comprobación pendiente / criterio de cierre |
|---|---|---|---|
| Recepción y órdenes | Ficha de ingreso, daño visible, diagnóstico separado, consentimiento, comprobantes, etiqueta con **solo número de orden** | Odoo separa recepción, reparación, partes y entrega | Revisar UI, API, BD, impresión y pruebas reales sin rediseñar ODR |
| Taller y repuestos | Reservado ≠ retirado ≠ consumido; devolución al disponible; fallados a cuarentena; vínculo a intervención | Odoo distingue demanda y consumo real | Probar cada transición y reversión con PostgreSQL |
| Inventarios | Repuestos y accesorios separados; ubicación QR por sucursal y SKU, un solo SKU por compartimento | Tango: depósitos, etiquetas y trazabilidad | QR gráfico escaneable, prueba de impresión y permisos por puesto |
| Ventas, caja, tesorería | Medios de pago, cancelaciones, saldos, aprobación administrativa y trazabilidad | Tango: ventas, stock, compras, tesorería y anulaciones conectados | Contrastar transacciones, reversos y permisos |
| Administración | Panel aprobado con ceros antes de operar; informes por área y sucursal; ficha laboral y auditoría | Tango: informes y configuración por módulo | Probar visualmente diseño, informes y datos históricos; completar RRHH |
| Seguridad y accesos | Primer administrador; clave provisional; vinculación de equipo solo inicial; permisos efectivos del backend | Tango: usuarios, roles y permisos | Alta inicial y acceso repetido web/Android; bloqueo y recuperación |
| Despliegue | Servidor Ubuntu, web, API, PostgreSQL, APK y manual no técnico | No aplica | Pruebas automatizadas y piloto real antes de aprobación final |

## GitHub y reutilización
La revisión de repositorios públicos debe registrar **URL exacta, commit/versión, licencia, problema que resuelve y compatibilidad** antes de proponer reutilización. No se ha aprobado incorporar código externo ni se ha comprobado todavía una alternativa concreta. El criterio es reducir código innecesario sin introducir dependencias o funciones no solicitadas.

## Estado
**Auditoría abierta.** Esta matriz es un índice de revisión, no una certificación de módulos. Las correcciones y pruebas deben enlazarse a archivos y ejecuciones concretas antes de marcar cualquier apartado como aprobado.

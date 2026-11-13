# Mapa funcional integral — Dimensión Tech

Estado: consolidación funcional previa al cierre del diccionario de datos. No representa una aplicación implementada.

## 1. Alcance del producto

Sistema de gestión web y Android para el taller de reparación de celulares Dimensión Tech, con arquitectura preparada para más sucursales y empresas. El sistema centraliza la operación comercial, técnica, administrativa y financiera. PostgreSQL será la fuente central de verdad; las aplicaciones consumen una API backend y no acceden directamente a la base.

## 2. Mapa de módulos y límites de responsabilidad

| Código | Módulo | Responsabilidad principal | Registros fuente |
|---|---|---|---|
| M01 | Identidad, clientes y organizaciones | Personas, empresas, clientes, proveedores, empleados y autorizaciones | personas, organizaciones, perfiles comerciales |
| M02 | Equipos y dispositivos | Identificación, propiedad operativa, historial e inspecciones del equipo | equipos, identificadores, verificaciones |
| M03 | Recepción y órdenes | Recepción integral, estado de la orden, custodia, documentos y entrega | ordenes, recepciones, historial, entregas |
| M04 | Diagnóstico, presupuestos y reparaciones | Diagnóstico, mano de obra, repuestos presupuestados, autorización y ejecución | intervenciones, presupuestos, trabajos |
| M05 | Calidad y garantías | Pruebas, control final, devoluciones por garantía y casos vinculados | controles_calidad, casos_garantia |
| M06 | Inventario | Existencias, reservas, movimientos, costos de referencia, conteos y devoluciones | productos, inventario_movimientos, existencias |
| M07 | Proveedores y compras | Cotizaciones, órdenes de compra, recepción, facturas y pagos a proveedores | solicitudes_compra, ordenes_compra, recepciones |
| M08 | Ventas y punto de venta | Carrito, venta, promociones, devoluciones y comprobantes internos | ventas, ventas_detalles, devoluciones |
| M09 | Caja, pagos y tesorería | Sesiones de caja, cobros, pagos, aplicaciones, movimientos de fondos y conciliación | operaciones_pago, pagos_aplicaciones, tesoreria_movimientos |
| M10 | Facturación e impuestos | Configuración fiscal, comprobantes, CAE, notas y trazabilidad ARCA | comprobantes_fiscales, solicitudes_fiscales |
| M11 | Agenda y tareas | Turnos, capacidad, tareas generales y recordatorios | agenda_eventos, tareas |
| M12 | Comunicación y notificaciones | Conversaciones, mensajes, plantillas, consentimientos y webhooks | conversaciones, mensajes, envíos |
| M13 | Personal y RRHH | Legajos, puestos, remuneraciones, licencias, adelantos y pagos | empleados, asignaciones, licencias |
| M14 | Reportes y objetivos | Indicadores, informes, exportaciones y metas | definiciones, ejecuciones, agregados |
| M15 | Administración y seguridad | Usuarios, roles, permisos, auditoría, configuración, alertas y backups | usuarios, roles, auditoria_eventos |
| M16 | Integraciones y sincronización | Adaptadores externos, credenciales referenciadas, eventos y cola offline | configuracion_integraciones, webhook_eventos, outbox |

Los módulos comparten entidades canónicas. No se crean tablas paralelas de clientes, empleados, pagos o productos para resolver necesidades locales.

## 3. Reglas de frontera entre módulos

- M01 conserva identidad canónica. M02 conserva el equipo; M03 registra qué cliente entrega qué equipo en una orden concreta.
- M03 es dueño del ciclo de la orden. M04 es dueño del diagnóstico, presupuesto y ejecución técnica. M05 controla calidad y garantía. No duplicar estados operativos en una segunda tabla de tareas.
- M06 es dueño del stock físico y sus movimientos. M04 solicita/reserva y consume repuestos; M08 vende productos; M07 ingresa compras. Solo movimientos confirmados alteran existencias físicas.
- M08 confirma ventas. M09 recibe y distribuye pagos. M10 emite documentos fiscales. Ninguno de estos hechos reemplaza a los otros.
- M09 es dueño de caja y tesorería. Una operación de pago puede aplicarse a obligaciones; la aplicación no vuelve a mover fondos.
- M11 administra agenda y tareas generales; la orden conserva su estado operativo y los responsables técnicos.
- M12 transporta mensajes y conserva su trazabilidad; no decide por sí sola que un presupuesto quedó autorizado. La respuesta se vincula a una versión exacta y pasa por una regla de negocio.
- M13 conserva la relación laboral; M15 conserva la identidad de acceso y los permisos. Ser empleado no crea automáticamente usuario.
- M14 consulta datos operativos; no se convierte en fuente alternativa ni permite modificar operaciones.
- M16 aísla contratos externos. Los módulos llaman adaptadores internos; no contienen credenciales ni lógica específica de proveedor dispersa.

## 4. Flujos integrales que deben funcionar

### 4.1 Reparación
Cliente/organización → equipo e identificadores → recepción → orden → diagnóstico → presupuesto versionado → autorización explícita → reserva de repuestos → intervención técnica → control de calidad → aviso de listo → validación de identidad/autorización → cobro de saldo → acta y firma de entrega → cierre y garantía.

Condiciones de bloqueo:
- No iniciar reparación sin autorización de presupuesto, salvo excepción administrativa auditada.
- No marcar listo con pruebas obligatorias fallidas.
- No entregar sin verificar identidad o autorización y registrar el acta.
- No cerrar con saldo pendiente salvo excepción administrativa con motivo, importe y actor.
- Credenciales temporales del equipo solo con consentimiento, acceso restringido y eliminación al entregar.

### 4.2 Venta de mostrador
Búsqueda/escaneo → carrito → validación de precio y disponibilidad → descuentos autorizados → confirmación de venta → movimiento de stock → cobro total/parcial según permiso → aplicación a obligación → comprobante fiscal según configuración.

Una venta a crédito confirmada descuenta stock aunque el pago quede pendiente. Un carrito suspendido no descuenta stock ni genera ingreso.

### 4.3 Compra y recepción
Solicitud → cotizaciones comparables → aprobación → orden por proveedor → recepción total/parcial → control de diferencias y calidad → movimiento de stock confirmado → factura de proveedor → aplicación de pagos → conciliación.

La factura por sí sola no incorpora stock. Una recepción parcial no fuerza a cerrar cantidades pendientes.

### 4.4 Cobro con Point
Caja confirma importe y moneda → backend crea orden Point con idempotencia → terminal procesa → webhook firmado recibido → backend consulta orden/transacciones → validación de vendedor, terminal, referencia, importe, moneda y estado → operación de pago aprobada → movimiento de tesorería en cuenta virtual MP → aplicación a obligación → conciliación de liquidación.

No acreditar fondos por HTTP 200 de creación ni por webhook sin consulta verificadora. No duplicar el ingreso cuando MP transfiere a banco.

### 4.5 Facturación
Operación comercial confirmada → snapshot fiscal → validación de punto de venta/receptor/impuestos → consulta de secuencia → solicitud ARCA → conciliación ante timeout → autorización/CAE → representación. La factura no se marca pagada por sí sola.

### 4.6 Devolución y garantía
Solicitud → identificación de operación original → evaluación → aprobación según permiso → movimiento inverso y documento relacionado → reintegro o crédito → stock en cuarentena si vuelve un producto → resolución documentada.

## 5. Reglas comunes de datos y transacciones

- UUID para claves primarias; claves foráneas explícitas y tipadas.
- Instantes en TIMESTAMPTZ UTC; fechas civiles en DATE.
- Dinero NUMERIC(18,2) y moneda ISO 4217; cantidades NUMERIC(18,4). Nunca FLOAT para dinero.
- Historiales append-only para pagos, tesorería, stock, auditoría y comprobantes confirmados.
- Snapshots inmutables de precio, costo, impuestos, cotización, receptor fiscal y versión autorizada.
- Estados con transiciones permitidas, actor, fecha y motivo; no aceptar saltos arbitrarios desde frontend.
- Idempotencia en API, pagos, webhooks y sincronización offline.
- Locks/transacciones para secuencias, reservas/stock, aplicación de pagos y cierres de caja.
- JSONB solo para payloads externos variables, metadata y snapshots de auditoría; no reemplaza columnas relacionales.
- Archivos privados con metadatos, checksum SHA-256 y autorización de acceso.
- Desactivación lógica de maestros; no borrar físicamente operaciones confirmadas.
- Datos sensibles filtrados en backend por permiso; ocultarlos solo en la interfaz no es suficiente.

## 6. Permisos mínimos por función

| Función | Recepción | Técnico | Caja | Supervisor | Admin |
|---|---:|---:|---:|---:|---:|
| Alta/edición operativa de cliente | Sí, limitada | No | Consulta mínima | Sí | Sí |
| Ver datos personales completos | Según necesidad | No | Según cobro | Sí | Sí |
| Recepcionar equipos | Sí | No | No | Sí | Sí |
| Diagnóstico y reparación | No | Sí | No | Supervisión | Sí |
| Autorizar excepciones técnicas | No | No | No | Según permiso | Sí |
| Editar presupuesto aprobado | No | No | No | Nueva versión, no edición | Nueva versión |
| Confirmar cobro | No | No | Sí | Según permiso | Sí |
| Ajustar caja/tesorería | No | No | Limitado | Según permiso | Sí |
| Ajustar stock | No | Consumo asignado | No | Según permiso | Sí |
| Emitir/reintentar fiscal | No | No | Según permiso | Según permiso | Sí |
| Administrar roles/seguridad | No | No | No | No | Admin principal |

Los permisos definitivos son granulares por acción, sucursal, recurso y campo sensible. La tabla es una matriz funcional, no reemplaza RBAC del backend.

## 7. Criterios de aceptación transversales

1. Ningún registro comercial crítico queda huérfano de cliente/organización, sucursal, usuario/actor o fecha cuando corresponda.
2. Reintentar una solicitud de API no duplica ventas, pagos, movimientos, mensajes ni eventos.
3. La concurrencia no permite vender/consumir stock inexistente ni aplicar dos veces el mismo saldo.
4. Una caída externa deja un estado recuperable y auditable, nunca una confirmación ficticia.
5. Un usuario no puede obtener datos fuera de su permiso llamando directamente a la API.
6. Una corrección histórica genera reversa o nueva versión, no sobrescribe evidencia.
7. Los reportes se reconcilian con los libros fuente y no suman dos veces caja/tesorería.
8. La restauración de backup se prueba en un entorno aislado antes de declarar recuperable el sistema.

## 8. Pendientes que requieren validación externa o datos del negocio

- Validación contable de régimen, comprobantes, impuestos, retenciones, comisiones y tratamiento de anticipos.
- Revisión legal de política de guarda/almacenamiento de equipos, cargos y garantías conforme a normativa argentina.
- Confirmación técnica de compatibilidad/estado operativo del Point N950 mediante API con credenciales protegidas.
- Completar valores de tarifas Comisión y Gremio que no están transcritos íntegramente.
- Definir catálogo inicial de sucursales, depósitos, cajas, cuentas de tesorería y medios de pago.
- Definir proveedores de hosting, almacenamiento privado, correo/SMS y RRHH cuando corresponda.
- Definir plazos reales de retención de documentos, archivos y datos personales con asesoramiento adecuado.

## 9. Criterio de salida de esta etapa

El diseño funcional se considera cerrado cuando cada tabla del diccionario tenga propósito, campos, tipos, PK/FK, nulabilidad, restricciones, índices, permisos, origen de escritura, reglas de auditoría y pruebas asociadas; no quedan relaciones genéricas sin integridad ni estados ambiguos. Solo entonces se genera el esquema PostgreSQL y migraciones iniciales.

# Plan de pruebas de integración — Base de datos Dimensión Tech

Estado: plan de pruebas para la etapa de validación funcional. Usar exclusivamente datos sintéticos; nunca cargar clientes, teléfonos, IMEI, claves ni comprobantes reales en CI.

## 1. Objetivo

Validar que las migraciones PostgreSQL preserven integridad, cardinalidades, saldos, stock, caja, privacidad e idempotencia en los flujos de taller y comercio. Las pruebas deben ejecutarse en una base desechable creada desde cero.

## 2. Pruebas estructurales

### 2.1 Migración limpia
- Crear base vacía en PostgreSQL 16.
- Aplicar en orden todas las migraciones.
- Verificar cantidad de tablas, PK, FK, CHECK e índices únicos.
- Volver a aplicar migraciones en entorno de prueba controlado para comprobar que el mecanismo de versionado impide duplicación accidental; no exigir que los SQL no versionados sean idempotentes.

### 2.2 Restricciones negativas
Cada caso debe fallar por la constraint esperada y no por una FK incidental:
- Cliente sin persona ni organización, o con ambas.
- Proveedor sin persona ni organización, o con ambas.
- Autorización sin titular o con dos titulares.
- Equipo con modelo de otra marca.
- Reserva sin origen o con orden y venta simultáneas.
- Tarea con más de un origen.
- Documento de cuenta corriente con tercero incompatible con su tipo.
- Aplicación de pago con importes inválidos o cotización ausente cuando las monedas difieren.
- Transferencia entre la misma cuenta o con importes no válidos.
- Movimiento de inventario con cantidad cero o sentido no permitido.
- Outbox sin objeto operativo vinculado.

## 3. Escenarios funcionales integrados

### F-01. Cliente, equipo y recepción
Crear persona sintética, perfil cliente, equipo y orden en sucursal. Confirmar que el equipo puede asociarse a órdenes históricas de distintos clientes y que la orden conserva su snapshot de recepción. Rechazar identificadores duplicados según las reglas de normalización.

### F-02. Presupuesto y autorización
Crear presupuesto versión 1, enviarla y registrar autorización de esa versión exacta. Verificar que la versión aprobada no pueda editarse y que un cambio de precio genere versión 2. Bloquear inicio de reparación sin aprobación válida, salvo excepción administrativa auditada.

### F-03. Reparación y consumo de inventario
Reservar un repuesto para la orden: la disponibilidad baja, pero la cantidad física no cambia. Confirmar consumo: registrar salida inmutable, consumir reserva y recalcular existencias. Rechazar stock negativo y doble consumo idempotente.

### F-04. Control de calidad y entrega
Ejecutar pruebas obligatorias. Un resultado fallido debe impedir marcar el equipo como listo. Repetir la prueba sin borrar el resultado anterior. Exigir excepción con actor y motivo si un administrador autoriza continuar.

### F-05. Venta POS y pago mixto
Crear venta sintética con accesorios, confirmar stock y aplicar pago dividido (por ejemplo efectivo + transferencia de prueba). Verificar una sola salida de stock por detalle, una operación financiera por cada medio y las aplicaciones correctas.

### F-06. Aplicación de pagos y cuenta corriente
Aplicar un pago parcial a un documento y el resto a otro. Rechazar sobreaplicación concurrente. Probar monedas iguales y distintas con cotización snapshot. Revertir una aplicación con movimiento compensatorio, sin borrar historia.

### F-07. Caja y tesorería
Registrar cobro en efectivo y cobro de Mercado Pago simulado. El efectivo debe reflejarse en caja física; Mercado Pago, en cuenta virtual. Conciliar el cierre sin sumar dos veces el mismo movimiento. Probar diferencia, ajuste autorizado y transferencia entre cuentas propias.

### F-08. Compra y recepción de proveedor
Crear solicitud, cotización, orden de compra, recepción parcial y factura. Solo la recepción confirmada debe aumentar stock. Registrar pago parcial de factura y saldo pendiente derivado.

### F-09. Garantía
Abrir caso de garantía desde orden cerrada. Verificar vínculo con reparación original, vigencia y resultado. Una falla distinta o fuera de plazo debe requerir una nueva orden relacionada, sin alterar la original.

### F-10. Fiscalidad de homologación
Generar comprobante de prueba contra entorno de homologación cuando el contrato técnico esté validado. Mantener independientes estado fiscal y estado de pago. No utilizar credenciales productivas ni emitir comprobantes reales en CI.

### F-11. Sincronización offline
Enviar el mismo evento dos veces y verificar deduplicación. Aceptar solo borradores operativos permitidos. Rechazar cobros, movimientos confirmados de stock, caja y emisión fiscal desde outbox.

### F-12. Roles y privacidad
Comprobar permisos de recepción, técnico, caja y administración. Un técnico no debe recibir nombre, teléfono ni email del cliente en la respuesta API. Auditar lecturas sensibles y accesos denegados.

## 4. Criterios de aprobación

- Todas las migraciones se aplican desde cero sin error.
- Cada prueba negativa falla por la regla prevista.
- Los flujos completos mantienen integridad entre órdenes, presupuestos, inventario, pagos, caja, tesorería y fiscalidad.
- Los saldos y existencias se reconstruyen desde sus libros y aplicaciones, sin duplicaciones.
- No se exponen secretos ni datos personales en logs, eventos o fixtures.
- La suite se ejecuta automáticamente en CI y deja resultados reproducibles.

## 5. Fuera de alcance de CI

- Cobros reales con Point N950 o Mercado Pago.
- Emisión fiscal real en ARCA.
- Mensajería real a clientes.
- Importación de listas de precios reales o sincronización con cuentas externas.
- Validación legal/contable de tarifas, garantías, depósito de equipos y régimen fiscal.

## 6. Próxima implementación

1. Completar CHECKs de negocio e índices parciales que todavía no estén materializados.
2. Crear fixtures sintéticos mínimos por dominio.
3. Implementar pruebas automatizadas de constraints y flujos F-01 a F-12.
4. Habilitar backend solo después de que la suite de base de datos pase de forma repetible.


## 9. Tarifas de mano de obra con vigencia e historial

Usar importes sintéticos en CI; los valores reales se importan desde la planilla vigente fuera de las pruebas automatizadas.

- Crear una versión inicial para Particular, Taller/Local, Comisión y Gremio.
- Emitir un presupuesto y verificar que conserve el importe, modalidad, moneda y versión de tarifa utilizados.
- Modificar una tarifa y comprobar que el presupuesto anterior no cambie.
- Emitir un presupuesto nuevo y comprobar que tome el valor vigente nuevo.
- Programar un cambio futuro y comprobar el límite temporal entre ambas versiones.
- Rechazar períodos superpuestos para una misma modalidad.
- Rechazar cambios por usuarios sin permiso y registrar el intento en auditoría.
- Impedir la eliminación de una versión referenciada por un presupuesto.
- Comprobar que una nueva versión del presupuesto conserve la versión previa y sus autorizaciones.


## 9. Tarifas de mano de obra con versiones

Usar valores sintéticos en CI. Los importes reales se cargarán solo después de recuperar y validar la planilla original.

- Una modalidad estable admite varias versiones históricas.
- Rechazar dos versiones superpuestas para la misma modalidad.
- Aceptar una versión futura y comprobar el límite temporal.
- Resolver tarifa por modalidad, fecha/hora y código de trabajo.
- Verificar correspondencia de equipo, marca y modelo cuando el renglón tenga alcance específico.
- Emitir presupuesto y comprobar que guarda la versión tarifaria exacta y el renglón aplicado.
- Modificar la tarifa y comprobar que el presupuesto previo y sus autorizaciones no cambian.
- Emitir presupuesto nuevo y comprobar que toma el nuevo importe vigente.
- Si falta un renglón tarifario, impedir cotización automática y mostrar una advertencia explícita.
- Rechazar modificación por usuario sin permiso y generar auditoría.
- Impedir borrar versiones o renglones referenciados por presupuestos.

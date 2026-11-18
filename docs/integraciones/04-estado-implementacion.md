# Estado de implementación de integraciones externas

Fecha de revisión: 2026-11-18.

## Estado real

Esta rama incorpora la base de integración sandbox, recepción durable de notificaciones y un trabajador programado que consulta la orden en Mercado Pago antes de marcar el evento como procesado.

**Las integraciones no están terminadas ni deben habilitarse en una instalación real.** No se crean movimientos de cobro, caja o tesorería desde el webhook; esa conexión queda para el siguiente bloque y requiere validar la operación interna completa.

## Mercado Pago Point

Implementado:
- Cliente HTTP para crear y consultar órdenes en `POST /v1/orders` y `GET /v1/orders/{id}`.
- Header obligatorio `X-Idempotency-Key` al crear órdenes.
- Validación inicial de importe, moneda, terminal y referencia externa al crear una orden.
- Verificación HMAC-SHA256 del manifiesto, comparación en tiempo constante y ventana de antigüedad de cinco minutos.
- Endpoint sandbox de recepción: valida firma, contrasta el ID del query con el cuerpo, limita el tamaño y guarda un payload saneado.
- Inbox persistente con deduplicación por proveedor/cuenta/tipo/ID de evento, request ID y hash SHA-256.
- Worker programado: reclama lotes con `FOR UPDATE SKIP LOCKED`, usa lease temporal, recupera eventos cuyo trabajador dejó de renovar el bloqueo, consulta la orden al proveedor y verifica que el ID coincida.
- Reintentos exponenciales: comienza en 5 segundos, duplica el intervalo y limita la espera a 15 minutos; máximo 10 intentos. Luego el evento queda en estado `fallido` para revisión.

Límites deliberados de esta entrega:
- El worker **no confirma pagos ni genera movimientos** en caja o tesorería.
- Todavía no compara la orden consultada contra la operación interna, terminal configurada, referencia, importe y moneda; requiere completar la persistencia de órdenes y su vínculo.
- El estado actual del proveedor se consulta para reconciliar la notificación, pero la conexión financiera queda separada para evitar acreditar fondos con datos incompletos.

Pendiente antes de cerrar:
- Persistencia transaccional de órdenes Point y vínculo con `operaciones_pago` / `terminal_operaciones`.
- Validación completa de cuenta, terminal, referencia, moneda, importe y estado de cada transacción antes de cualquier confirmación financiera.
- Aplicación idempotente del cobro confirmado a pagos y tesorería; evitar duplicar ingresos en caja.
- Cancelaciones y reembolsos con idempotencia y trazabilidad.
- Conciliación de cobros, comisiones y liquidaciones.
- Pruebas de contrato con respuestas oficiales anonimizadas y ejecución contra usuario/terminal de prueba.
- Confirmar que el modelo de terminal disponible está habilitado para la API Orders Point de la cuenta instalada.

## ARCA WSAA / WSFEv1

Implementado:
- Contrato interno `ArcaGateway` para consultar último comprobante, autorizar y consultar un comprobante.
- Configuración separada de homologación/producción, desactivada por defecto.
- Referencias externas para certificado, clave privada y CUIT; no se incorporan datos reales al repositorio.

Pendiente:
- Implementar WSAA LoginCms con certificado X.509 y firma CMS, renovación/caché segura de TA.
- Implementar cliente SOAP WSFEv1 compatible con manual oficial vigente 4.8 y condición IVA explícita del receptor.
- Persistencia de solicitud/respuesta saneadas, secuenciación transaccional por punto de venta/tipo, consulta de último número y recuperación ante resultado desconocido.
- Notas de crédito/débito relacionadas con el comprobante original.
- Pruebas de homologación de catálogo, último número, emisión, consulta, rechazo, timeout y recuperación.

## Requisitos externos que no se deben simular

ARCA requiere certificado digital de homologación X.509 y asociación del servicio WSFEv1 mediante WSASS. Mercado Pago requiere una aplicación/cuenta de prueba, credencial de acceso, webhook secret y terminal compatible habilitada para la integración. Estos valores se configuran durante la instalación por el administrador en un gestor de secretos o variables seguras; no deben enviarse por chat ni guardarse en GitHub.

## Lista de trabajo pendiente

### Prioridad 1 — Mercado Pago Point
- [ ] Implementar el repositorio/servicio transaccional para órdenes Point y vincular operación interna, terminal y proveedor.
- [x] Implementar endpoint sandbox de recepción Point con verificación HMAC, contraste query/cuerpo, límite de tamaño y payload saneado.
- [x] Persistir notificaciones verificadas en el inbox existente con deduplicación, request ID y hash SHA-256.
- [x] Implementar worker asíncrono con bloqueo concurrente, reintentos escalonados y recuperación de eventos abandonados.
- [ ] Validar la orden consultada contra cuenta, terminal, referencia, moneda, importe y estado antes de confirmar el cobro.
- [ ] Conectar el cobro confirmado con pagos y tesorería mediante una operación idempotente y auditable.
- [ ] Implementar cancelaciones y reembolsos con idempotencia y trazabilidad.
- [ ] Conciliar cobros, comisiones y liquidaciones; evitar duplicar ingresos en caja.
- [ ] Agregar pruebas de contrato, fallos de proveedor, reintentos, eventos duplicados y tardíos.

Base de datos preparada en esta rama:
- Migración 0033 amplía el inbox existente, sin duplicar `webhook_eventos`.
- Prueba SQL 0019 verifica columnas, restricciones e índices del procesamiento durable.
- Prueba SQL 0020 simula el reclamo inicial, vencimiento del lease, recuperación por otro worker y cierre del evento.
- CI ejecuta ambas pruebas sobre PostgreSQL 16.

### Prioridad 2 — ARCA
- [ ] Implementar WSAA LoginCms con certificado X.509, firma CMS y caché/renovación segura del Ticket de Acceso.
- [ ] Implementar cliente SOAP WSFEv1 según manual oficial vigente, con validación de condición IVA y datos fiscales.
- [ ] Persistir solicitudes y respuestas saneadas; secuenciar comprobantes por punto de venta y tipo.
- [ ] Resolver timeouts y resultados inciertos consultando el último número autorizado antes de reintentar.
- [ ] Implementar notas de crédito y débito vinculadas al comprobante original.
- [ ] Agregar pruebas automatizadas de autorización, consulta, rechazo, timeout y recuperación.

### Prioridad 3 — Homologación e instalación segura
- [ ] Preparar credenciales, certificado y terminales de prueba directamente en el entorno de instalación; nunca por chat ni en Git.
- [ ] Ejecutar homologación real con ARCA y Mercado Pago cuando estén disponibles los accesos oficiales.
- [ ] Verificar conciliación contable, auditoría, permisos y protección contra duplicados.
- [ ] Confirmar que producción permanezca desactivada hasta autorización expresa.
- [ ] Ejecutar revisión final de secretos, configuración, logs y manejo de errores.

## Criterio de cierre

El bloque solo se cierra cuando:
1. La CI del repositorio pasa.
2. Las pruebas de contrato y seguridad pasan.
3. Las pruebas de homologación de ambos proveedores se ejecutan con credenciales y terminales de prueba.
4. Se verifica la conciliación contable y los casos de timeout, duplicados, eventos tardíos y errores.
5. Las integraciones siguen desactivadas en producción hasta autorización expresa del administrador.

# Mercado Pago — terminal Point integrado

Estado: API oficial seleccionada para evaluación; modelo de terminal, vinculación con cuenta y sucursal/caja, modo operativo y credenciales quedan sin configurar hasta la instalación.

## 1. Compatibilidad oficial y neutralidad de modelo

La integración no fija un modelo ni un número de serie en el código. El backend consulta `GET /terminals/v1/list` con OAuth y obtiene los terminales habilitados para la cuenta. El identificador devuelto por Mercado Pago se conserva como dato opaco y se envía sin transformaciones en `config.point.terminal_id` al crear cada orden.

La documentación de Mercado Pago Argentina incluye Point Smart 1 y Point Smart 2 para la integración Point Orders API. La API informa el modelo dentro del prefijo del ID (por ejemplo, `NEWLAND_N950__...` o `PAX_A910__...`), el punto de venta, la sucursal y el modo operativo. El sistema no mantiene una lista cerrada de modelos: los prefijos desconocidos también se conservan y se muestran, sin bloquear el descubrimiento.

La compatibilidad final depende de que Mercado Pago habilite la terminal, la cuenta y el modo integrado para el producto concreto. No significa que cualquier terminal Point comercializada pueda integrarse automáticamente.

Fuentes oficiales:
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/overview
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/configure-terminal
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/payment-processing
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/resources/migrate-payment-intent-to-orders

Fuentes oficiales:
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/overview
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/payment-processing
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/notifications

### Registro manual de terminales

En **Configuración → Integraciones → Mercado Pago Point · Terminales**, usá **+ Registrar terminal manualmente** si **Actualizar terminales** devuelve una lista vacía, por ejemplo con una cuenta TESTUSER.

1. Verificá que la terminal corresponda a la cuenta activa y opere en modo integrado.
2. Elegí sucursal, caja y cuenta de tesorería en ARS. La cuenta se comparte entre las cajas de la misma sucursal para ese medio de pago.
3. Ingresá el ID completo, incluidos el prefijo y los guiones bajos, y el modelo. Pulsá **Registrar y vincular**.
4. En **Ventas y caja**, usá la sesión de la caja vinculada y elegí Mercado Pago como único medio por el total.

`POST /api/v1/point-terminals/manual` requiere administrador y permiso de configuración en la sucursal. Guarda la vinculación y la cuenta en una transacción. El estado `MANUAL` distingue los datos ingresados de los verificados por descubrimiento. La vinculación sigue visible aunque el proveedor no la liste. Si el ID es incorrecto, desvinculá la terminal y volvé a registrarla. Cada cobro requiere confirmación del proveedor.

### Descubrimiento de terminales implementado

- Endpoint interno autenticado: `GET /api/v1/point-terminals?offset=0&limit=50`.
- El backend consulta el listado oficial de Mercado Pago y devuelve ID, prefijo/modelo informado, sucursal, caja y modo operativo.
- Paginación limitada a 50 terminales por solicitud.
- El endpoint solo opera con la integración habilitada en el entorno activo y no devuelve tokens ni secretos.
- El ID elegido para una caja queda guardado en `integraciones_terminales`; cada orden usa el ID asociado a esa caja. No se configura un serial fijo en variables de entorno.

## 2. Flujo recomendado

1. Caja confirma el importe y la moneda de la operación; el backend crea una intención/orden Point.
2. El backend envía la orden a `POST /v1/orders` con `type=point`, `config.point.terminal_id`, importe, moneda, referencia externa y `X-Idempotency-Key`.
3. Mercado Pago envía la orden a la terminal.
4. La terminal procesa, cancela, rechaza o deja expirar la operación.
5. El backend recibe webhook HTTPS, valida firma, guarda el evento idempotentemente y responde rápido.
6. El backend consulta `GET /v1/orders/{id}` y valida vendedor, terminal, referencia externa, importe, moneda, estado de orden y estado/importe de las transacciones.
7. Solo una transacción confirmada como aprobada/procesada genera el registro de cobro y el movimiento de tesorería correspondiente.
8. La operación queda pendiente de conciliación con el saldo/liquidación de Mercado Pago y su posterior transferencia bancaria.

No considerar el HTTP 200 de creación como pago. Tampoco considerar el estado `created`, `at_terminal` ni una solicitud de cancelación HTTP 202 como resultado final. La documentación de Point indica que una cancelación en terminal puede ser asíncrona y requiere confirmación posterior.

## 3. Webhooks y seguridad

- Configurar el evento Order (Mercado Pago) para la integración Point.
- Configurar también el tópico de pagos cuando corresponda al producto/flujo, porque la intención de pago y el pago son recursos distintos.
- Validar `x-signature` mediante HMAC-SHA256 usando el secreto del webhook y el manifiesto oficial; comparar en tiempo constante.
- Registrar ID de notificación, tipo, recurso, cuenta, fecha y resultado de validación.
- Deduplicar por proveedor + tipo de recurso + ID de notificación/recurso.
- Responder 200/201 rápidamente y procesar el recurso de forma asíncrona; luego consultar la API para obtener el estado completo.
- Rechazar firma inválida; no confiar solo en el body.
- Nunca guardar access token ni secreto de webhook en GitHub o frontend.

Fuentes:
- https://www.mercadopago.com.ar/developers/es/docs/mp-point/notifications
- https://www.mercadopago.com.ar/developers/es/docs/checkout-api-orders/optional-notifications
- https://www.mercadopago.com.ar/developers/es/docs/checkout-pro-orders/resources/notifications/additional-info

## 4. SDK y código reutilizable

### SDK oficial Java

Repositorio: https://github.com/mercadopago/sdk-java

- SDK oficial Java.
- Versión observada en el README: 3.7.0.
- Publicado para Maven Central como `com.mercadopago:sdk-java:3.7.0`.
- Licencia MIT.
- Permite configurar opciones por request, incluyendo access token y headers personalizados.

Fuente:
- https://github.com/mercadopago/sdk-java
- https://github.com/mercadopago/sdk-java/blob/master/README.md
- https://github.com/mercadopago/sdk-java/blob/master/LICENSE

### Decisión

Usar el SDK oficial para endpoints que cubra completamente. Para terminal Point, encapsular la API de órdenes en un adaptador REST propio, con DTOs tipados y contratos basados en la documentación oficial. No asumir que un SDK de Checkout online cubre automáticamente todos los campos de la integración física Point. Esto evita una dependencia incorrecta y limita el código específico a una capa pequeña.

## 5. Modelo de datos requerido

- `integraciones_terminales`: cuenta, proveedor, ambiente, terminal ID, modelo, modo operativo, estado, referencia al secreto externo y configuración.
- `terminal_operaciones`: intención/orden Point, terminal, referencia externa, clave de idempotencia, ID de orden de MP, estado, detalle, importe, moneda, expiración, fechas y correlación.
- `operaciones_pago`: transacción real confirmada, proveedor, ID externo de pago, importe, moneda, estado, método y referencia a `terminal_operaciones` cuando aplique.
- `webhook_eventos`: proveedor, ID externo, tipo, recurso, firma validada, recibido, procesado, intentos y error.
- `tesoreria_movimientos`: movimiento financiero confirmado hacia la cuenta virtual de Mercado Pago; no duplicarlo en Caja.
- `conciliaciones` y `conciliaciones_detalles`: comparación de órdenes/pagos, comisiones, reembolsos, contracargos, liquidaciones y extractos.

Restricciones:
- Clave de idempotencia única por operación de creación.
- ID de orden Point único por cuenta/ambiente.
- ID de pago externo único por proveedor/cuenta.
- Evento webhook deduplicado.
- Una orden puede no producir ningún pago o producir más de una transacción; no asumir relación uno-a-uno sin validar el payload.
- Una devolución o contracargo se registra como movimiento inverso relacionado; nunca se borra el cobro original.

## 6. Contabilidad y tesorería

La acreditación de Point no es efectivo físico en caja. Registrar el cobro en la cuenta virtual de Mercado Pago. Las comisiones se registran separadas como gasto/costo. Cuando Mercado Pago liquida a banco, registrar una transferencia entre cuentas propias, no un segundo ingreso por venta.

El total bruto de pagos aprobados, comisiones, devoluciones, contracargos, saldo retenido y transferencias debe conciliar con el estado de cuenta de Mercado Pago.

La factura ARCA se emite por la operación comercial según la regla fiscal validada por el contador. La factura no se crea ni se marca pagada por el simple evento webhook.

## 7. Pruebas de aceptación

- Crear orden con idempotency key; repetir la misma solicitud no duplica el cobro.
- Terminal fuera de línea, ocupada o no vinculada.
- Orden creada, en terminal, procesada, fallida, expirada y cancelada.
- Cancelación asíncrona y notificación tardía.
- Webhook duplicado, retrasado, fuera de orden y con firma inválida.
- Pago aprobado con importe/moneda/referencia que no coincide: bloquear conciliación automática y generar alerta.
- Timeout de consulta; reintentar consulta segura, nunca recrear la orden sin reconciliar la anterior.
- Reembolso, contracargo, comisión y liquidación bancaria.
- Dos cajas/usuarios intentando cobrar el mismo saldo: impedir doble cobro o requerir control de saldo pendiente.


## 8. Neutralidad de instalación

No se guardan en el repositorio cuentas, vendedores, terminales, seriales, tiendas, sucursales, cajas, identificadores externos, tokens ni secretos webhook reales. La integración se instala desactivada y sin vincular. El administrador configura esos parámetros mediante el asistente de instalación y el almacén seguro del ambiente. Las pruebas usan exclusivamente cuentas y dispositivos de sandbox documentados como ficticios; nunca se reutilizan datos de una instalación real.

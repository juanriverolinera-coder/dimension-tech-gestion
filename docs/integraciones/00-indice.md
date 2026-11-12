# Integraciones externas — Dimensión Tech

Estado: investigación técnica y decisiones de arquitectura; todavía no hay credenciales ni pruebas contra cuentas reales.

## Decisiones resumidas

- **ARCA:** usar WSFEv1 para la facturación electrónica del mercado interno, detrás de un adaptador aislado. Evaluar el SDK comunitario `fr4ncisx/arca-sdk-java` 1.3.1 como acelerador, pero no habilitar producción hasta revisar el código, fijar un commit, compilarlo, ejecutar pruebas y completar homologación real.
- **Mercado Pago Point Smart:** integrar la API oficial Point Orders con un adaptador REST tipado. La creación de la orden en la terminal no equivale a un pago cobrado. Confirmar el resultado consultando la orden y sus transacciones, además de validar el webhook.
- **Mercado Pago SDK Java:** usar el SDK oficial 3.7.0 cuando cubra el endpoint requerido; no forzar el SDK para Point si no expone de forma completa el contrato `type=point` y `config.point.terminal_id`.
- **Pagos y contabilidad:** adoptar el patrón de ERPNext: el movimiento de fondos se registra una sola vez y las aplicaciones a facturas/deudas se registran aparte. Conciliar sin crear un segundo movimiento.
- **Facturación:** adoptar el desacople entre documento fiscal y cobro. Una factura autorizada por ARCA no significa que esté pagada; un pago aprobado tampoco reemplaza la factura fiscal.

## Documentación de detalle

- [ARCA / WSFEv1](01-arca-wsfev1.md)
- [Mercado Pago Point Smart](02-mercado-pago-point.md)
- [Patrones de sistemas comerciales](03-patrones-comerciales.md)

## Reglas de seguridad

No guardar en GitHub Access Tokens, claves privadas, certificados, contraseñas de certificados, tickets WSAA, secretos de webhook, CUIT reales de clientes ni payloads fiscales reales. Usar gestor de secretos y variables de entorno. Los ejemplos de documentación deben usar datos sintéticos.

## Estado

Estas decisiones resuelven el diseño conceptual, no certifican todavía la integración remota. Los pasos pendientes están enumerados en cada documento.

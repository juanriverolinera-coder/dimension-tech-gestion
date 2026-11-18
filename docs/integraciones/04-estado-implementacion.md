# Estado de implementación de integraciones externas

Fecha de revisión: 2026-11-18.

## Estado real

Esta rama incorpora los límites de integración, configuración desactivada por defecto, referencias a secretos externos, cliente inicial de creación/consulta de órdenes Point y verificación HMAC de webhooks. También incorpora el contrato interno para WSFEv1.

**No declarar las integraciones terminadas ni habilitarlas en una instalación real.** El código aún no completa el flujo extremo a extremo ni pasó homologación contra los proveedores.

## Mercado Pago Point

Implementado en esta entrega:
- Cliente HTTP para crear y consultar órdenes en `POST /v1/orders` y `GET /v1/orders/{id}`.
- Header obligatorio `X-Idempotency-Key` al crear órdenes.
- Validación de importe, moneda, terminal y referencia externa.
- Verificación HMAC-SHA256 del manifiesto de notificación, comparación en tiempo constante y ventana de antigüedad de cinco minutos.
- Credenciales referenciadas por nombre de variable de entorno, nunca incluidas en Git.
- Integración desactivada por defecto y limitada a configuración sandbox.

Pendiente antes de cerrar:
- Persistencia de órdenes e inbox de webhooks con deduplicación transaccional.
- Endpoint de notificaciones con validación, respuesta rápida y procesamiento asíncrono.
- Consulta posterior de la orden y validación completa de cuenta, terminal, referencia, moneda, importe y estado de cada transacción.
- Cancelación y reembolso de órdenes, conciliación de comisiones/liquidaciones y conexión con tesorería sin duplicar caja.
- Pruebas de contrato con respuestas oficiales anonimizadas y ejecución contra usuario/terminal de prueba.
- Confirmar que el modelo de terminal disponible está habilitado para la API Orders Point de la cuenta instalada.

## ARCA WSAA / WSFEv1

Implementado en esta entrega:
- Contrato interno `ArcaGateway` para consultar último comprobante, autorizar y consultar un comprobante.
- Configuración separada de homologación/producción, desactivada por defecto.
- Referencias externas para certificado, clave privada y CUIT; no se incorporan datos reales al repositorio.

Pendiente antes de cerrar:
- Implementar WSAA LoginCms con certificado X.509 y firma CMS, renovación/caché segura de TA.
- Implementar cliente SOAP WSFEv1 compatible con manual oficial vigente 4.8 y condición IVA explícita del receptor.
- Persistencia de solicitud/respuesta saneadas, secuenciación transaccional por punto de venta/tipo, consulta de último número y recuperación ante resultado desconocido.
- Notas de crédito/débito relacionadas con el comprobante original.
- Pruebas de homologación de catálogo, último número, emisión, consulta, rechazo, timeout y recuperación.

## Requisitos externos que no se deben simular

ARCA requiere certificado digital de homologación X.509 y asociación del servicio WSFEv1 mediante WSASS. Mercado Pago requiere una aplicación/cuenta de prueba, credencial de acceso, webhook secret y terminal compatible habilitada para la integración. Estos valores se configuran durante la instalación por el administrador en un gestor de secretos o variables seguras; no deben enviarse por chat ni guardarse en GitHub.

## Criterio de cierre

El bloque solo se cierra cuando:
1. La CI del repositorio pasa.
2. Las pruebas de contrato y seguridad pasan.
3. Las pruebas de homologación de ambos proveedores se ejecutan con credenciales y terminales de prueba.
4. Se verifica la conciliación contable y los casos de timeout, duplicados, eventos tardíos y errores.
5. Las integraciones siguen desactivadas en producción hasta autorización expresa del administrador.

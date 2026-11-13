# Cierre técnico de la base de datos — Dimensión Tech

Fecha de verificación: 2026-11-13

## Resultado

**Base de datos lista como plataforma estable para iniciar el Backend central.** Esto cierra la etapa de construcción del esquema y de sus controles estructurales iniciales; no significa que todos los flujos operativos del negocio estén probados.

## Qué quedó verificado

- PostgreSQL 16 crea el esquema desde una base vacía aplicando las migraciones en orden.
- GitHub Actions ejecuta las pruebas SQL versionadas en cada cambio.
- Migraciones incluidas: 0001 a 0011.
- Pruebas incluidas: 0001 a 0006.
- Integridad estructural de tarifas, pagos, catálogo de equipos/repuestos, vistas de recepción, idempotencia de inventario y ciclo de credenciales.
- Inventario: la prueba sintética verifica rechazo de clave idempotente duplicada, aceptación de claves NULL, rechazo de stock negativo y coherencia aritmética de cantidades físicas/reservadas/disponibles.
- Usuarios: la migración 0011 agrega soporte de cambio obligatorio de credencial provisional, vencimiento, contador de intentos y bloqueo temporal.
- La ejecución de CI del commit `41e49006687a967ab418440e69f5b3111e7405d9` terminó en `success` (GitHub Actions run `43448833711`).

## Alcance de la prueba de inventario

La prueba 0005 usa fixtures sintéticos dentro de una transacción que termina en ROLLBACK. Para verificar los CHECKs de saldo, realiza actualizaciones SQL directas que simulan el resultado de reservar, consumir parcialmente y liberar.

**No prueba todavía** que un servicio backend haga esas operaciones de forma atómica y segura ante concurrencia. Esa verificación corresponde a las pruebas de integración del servicio de inventario en el Backend central.

## Pendientes que pasan a la etapa Backend

1. Secuencia de órdenes por sucursal/año con bloqueo transaccional.
2. Reservar, consumir, liberar y ajustar inventario mediante servicio transaccional con bloqueo de filas e idempotencia.
3. Inmutabilidad de versiones de presupuesto y autorización de la versión exacta.
4. Aplicación concurrente de pagos y control de saldos sin sobreaplicación.
5. Reglas de calidad que impiden entrega ante pruebas obligatorias fallidas.
6. Conciliación de caja/tesorería sin duplicar movimientos.
7. Recepción parcial de compras y actualización de stock confirmada.
8. Garantías, sincronización offline y fiscalidad de homologación.
9. Matriz definitiva de permisos por acción, sucursal y dato sensible.

Estos puntos no se consideran fallas de la creación del esquema; son reglas que requieren servicios, transacciones o pruebas integradas y se implementarán/validarán antes de habilitar cada módulo.

## Seguridad y operación

- Los clientes web y Android nunca se conectarán directamente a PostgreSQL.
- No se aplican migraciones a producción desde CI.
- No se cargan datos personales reales, IMEI, claves ni comprobantes en las pruebas.
- No fusionar PR ni desplegar sin revisión y autorización explícita.

## Decisión de etapa

La base de datos queda **cerrada para iniciar la Etapa 2 — Backend central**, manteniendo los pendientes operativos anteriores como criterios de aceptación de los servicios correspondientes.

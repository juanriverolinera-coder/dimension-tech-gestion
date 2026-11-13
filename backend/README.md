# Backend central — Dimensión Tech

API central en Java 21 + Spring Boot. La aplicación será el único punto de acceso de los clientes web y Android a PostgreSQL. Ningún cliente se conectará directamente a la base de datos.

## Estado de esta primera entrega

- Proyecto Maven y estructura Spring Boot creados.
- Configuración PostgreSQL por variables de entorno.
- Endpoint de vida: `GET /api/v1/health`.
- Endpoint de disponibilidad: `GET /api/v1/health/ready` (comprueba conexión con PostgreSQL).
- Pruebas unitarias iniciales de salud y disponibilidad.
- Se incorporó la base criptográfica de autenticación: hash Argon2id para credenciales y generación de tokens opacos con digest SHA-256 para almacenar en sesiones.
- Pruebas unitarias de estas primitivas criptográficas agregadas al CI.
- Todavía no hay flujo de login, gestión de sesiones, cambio de clave, blanqueo administrativo, RBAC ni endpoints de negocio. No exponer esta API a usuarios reales.

## Requisitos

- JDK 21
- Maven 3.9+
- PostgreSQL 16 con el esquema Dimensión Tech aplicado

## Configuración local

1. Definir las variables de entorno indicadas en `.env.example`.
2. No guardar contraseñas reales en Git ni compartirlas por chat.
3. Ejecutar las migraciones aprobadas en una base local de desarrollo.
4. Ejecutar:

```bash
mvn -f backend/pom.xml test
mvn -f backend/pom.xml spring-boot:run
```

## Próximos módulos obligatorios

1. Completar autenticación individual por empleado: login, sesiones revocables, clave provisional, cambio obligatorio en primer acceso, blanqueo administrativo y desactivación sin borrar historial. La base Argon2id y el generador de tokens ya están creados; falta el servicio transaccional y sus pruebas PostgreSQL.
2. Autorización RBAC por rol, permiso, sucursal y alcance; auditoría de operaciones y accesos sensibles.
3. Clientes, personas y equipos.
4. Recepción y órdenes de reparación.
5. Inventario transaccional: reservar, consumir, liberar, ajustar y deduplicar con idempotencia.
6. Presupuestos y tarifas versionadas.
7. Compras, ventas, caja y tesorería.

Las reglas comerciales pendientes se deben confirmar antes de codificarlas. Los cobros físicos, fiscalidad y servicios externos permanecerán deshabilitados hasta tener integración y pruebas específicas.

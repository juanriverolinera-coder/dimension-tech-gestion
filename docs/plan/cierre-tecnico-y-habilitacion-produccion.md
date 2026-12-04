# Cierre técnico y habilitación de producción

**Estado del código:** integrado en `main`.
**Estado de producción:** NO HABILITADO.
**Commit integrado:** `5d382f35adff7922ebba63e7852eef44ef615877` (4 de diciembre de 2026).
**Integración:** [PR #43](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/43).

Este registro separa cuatro hitos que no deben confundirse: integración de código, validación automatizada, aceptación operativa y despliegue productivo.

## 1. Integración y CI

La integración Stage 4 de Backend, PostgreSQL, Web y Android fue fusionada en `main`.

En el commit integrado `5d382f35`, los cuatro checks de GitHub Actions finalizaron correctamente:

| Área | Check | Resultado |
|---|---|---|
| Backend | `test-backend` | Aprobado |
| Android | `test-android` | Aprobado — tests unitarios y build debug |
| Web | `validate-frontend` | Aprobado — TypeScript, tests y build |
| PostgreSQL | `validate-postgres` | Aprobado — migraciones y pruebas de integridad |

La validación de runtime de la API utilizada por Android también finalizó correctamente en el candidato integrado antes del merge. La suite backend reportó 224 pruebas, sin fallos.

**Alcance de esta evidencia:** confirma compilación, pruebas automatizadas y contratos ejercitados por CI. No demuestra aceptación de usuarios, funcionamiento en dispositivos físicos, integridad de datos reales ni disponibilidad de infraestructura productiva.

## 2. Controles de negocio que deben conservarse

- Solo administradores autorizados pueden operar bancos y transferencias de tesorería.
- La autorización se aplica en el backend; ocultar opciones en la interfaz no sustituye los controles de API.
- Cada empleado operativo debe tener una única asignación laboral vigente a una sucursal activa.
- Las reservas de repuestos no equivalen a retiro físico; la custodia, consumo, devolución y cuarentena deben conservar trazabilidad.
- Los movimientos confirmados son inmutables; las correcciones se realizan mediante operaciones compensatorias.
- Los reintentos idempotentes no deben duplicar ventas, pagos, movimientos de stock ni operaciones financieras.
- Android y Web consumen la API central; no acceden directamente a PostgreSQL.
- Las operaciones financieras y de stock definitivo no se confirman offline.

## 3. Auditoría de integridad

El archivo [`docs/testing/etapa4-auditoria-integridad.sql`](../testing/etapa4-auditoria-integridad.sql) contiene consultas de solo lectura para detectar diferencias entre pagos, caja, tesorería, ventas, inventario, deuda de proveedores y conciliaciones.

**Estado:** disponible en el repositorio; todavía no hay evidencia de ejecución sobre una base de staging poblada ni sobre datos reales. Antes de habilitar producción debe ejecutarse sobre una copia controlada de staging, investigar cualquier fila devuelta y registrar el resultado. No ejecutar pruebas destructivas sobre la base operativa.

## 4. Pendientes obligatorios antes de producción

### Infraestructura y seguridad
- [ ] Provisionar la VM Linux definitiva y documentar IP/DNS, red administrativa y responsables.
- [ ] Configurar DNS y certificado TLS válido, con renovación comprobada.
- [ ] Mantener PostgreSQL y el backend restringidos a loopback; publicar la aplicación mediante HTTPS.
- [ ] Configurar secretos fuera del repositorio, permisos mínimos y rotación.
- [ ] Verificar que ARCA y Mercado Pago Point permanezcan deshabilitados hasta completar configuración y homologación/autorización del titular.

### Base de datos y continuidad
- [ ] Crear una base vacía de staging y aplicar todas las migraciones en orden.
- [ ] Ejecutar las pruebas de esquema y la auditoría SQL de integridad.
- [ ] Configurar backups cifrados de PostgreSQL y archivos adjuntos.
- [ ] Realizar y documentar una restauración completa desde backup.
- [ ] Definir monitoreo, alertas, rotación de logs, capacidad y procedimiento de rollback.

### Distribución de aplicaciones
- [ ] Fijar dependencias Web con un lockfile y validar instalación reproducible mediante `npm ci`.
- [ ] Incorporar o documentar una distribución reproducible de Gradle; actualmente CI instala Gradle 8.9 y el repositorio no contiene `gradlew`.
- [ ] Configurar firma Android release con keystore y secretos fuera del repositorio.
- [ ] Generar APK release firmado y verificar instalación, actualización y conexión HTTPS en dispositivos físicos autorizados.
- [ ] Verificar que ningún secreto ni URL de desarrollo quede dentro de los artefactos distribuidos.

### Aceptación funcional
- [ ] Probar con cuentas de staging la matriz de permisos por puesto y sucursal, incluyendo denegaciones directas de API.
- [ ] Recorrer recepción, diagnóstico, presupuesto, reparación, custodia de repuestos, devolución y cuarentena.
- [ ] Recorrer compras, ventas, devoluciones, caja, pagos y tesorería, conciliando importes y movimientos.
- [ ] Probar expiración de sesión, doble envío, pérdida de red, recuperación y conflictos.
- [ ] Registrar aceptación del responsable del negocio y autorización expresa de salida a producción.

## 5. Regla de habilitación

El sistema solo puede declararse listo para producción cuando todos los pendientes obligatorios estén cerrados con evidencia, la restauración de backups esté probada, las pruebas de aceptación estén firmadas y exista autorización expresa para habilitar el entorno productivo.

Hasta entonces, el estado correcto es **código integrado y CI aprobado; despliegue y aceptación productiva pendientes**.

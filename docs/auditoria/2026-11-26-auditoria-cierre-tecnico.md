# Auditoría de cierre técnico — 26/11/2026

## Alcance y criterio

Revisión realizada sobre la rama remota `work/finalization-web-android`. Esta auditoría no inspecciona el disco WSL del desarrollador, no accede a una VM de instalación y no reemplaza las validaciones de compilación o integración.

Estados utilizados:
- **Incorporado:** cambio escrito en la rama remota.
- **Observado:** hecho comprobado en el árbol/código remoto.
- **Pendiente de validar:** requiere ejecutar build, test o prueba de entorno.
- **Bloqueado:** depende de archivos locales, acceso o datos externos no disponibles.

## 1. Navegación y persistencia

### Web
- **Incorporado:** los módulos visitados permanecen montados dentro del Dashboard y se ocultan al navegar a Resumen u otro módulo. Esto evita desmontar el componente y perder el estado React de formularios al volver.
- **Incorporado:** prueba en `frontend/src/App.test.tsx` que navega desde Clientes al Resumen y vuelve, verificando que no se repita la consulta inicial.
- **Incorporado:** los accesos directos de Caja y Tesorería ahora abren la pestaña correspondiente; antes compartían pantalla con selección inicial fija y podían mostrar Ventas/Compras aunque se hubiera pulsado Caja/Tesorería. Se agregaron props de sección inicial y pruebas para ambos accesos.
- **Riesgo a vigilar:** los módulos visitados mantienen montadas sus consultas React Query mientras están ocultos. No hay refetch periódico configurado en esta vista, pero deben observarse uso de memoria y revalidaciones al recuperar foco.

### Android
- **Incorporado:** `rememberSaveableStateHolder` alrededor de cada módulo del Dashboard, para conservar estado guardable al salir de la pantalla y regresar.
- **Incorporado:** 58 estados primitivos en `FinanceScreens.kt` y 71 en `OperationsScreens.kt` migrados a `rememberSaveable`. Las listas y DTO de red permanecen como estado de memoria y deben volver a cargarse si el proceso se recrea.
- **Conservado:** el `AuthViewModel` se obtiene con el delegado `by viewModels` y una factoría; la navegación activa usa `rememberSaveable`.
- **Pendiente de validar:** rotación, recreación de proceso y navegación real con emulador/dispositivo. No se ejecutó Gradle en este entorno.

## 2. Estados de error y pruebas Web

- **Incorporado:** ventas/caja informa errores al cargar sucursales, catálogo, clientes y catálogo de caja/medios de pago.
- **Incorporado:** compras/tesorería informa errores al cargar sucursales, catálogo, proveedores y cuentas de tesorería.
- **Incorporado:** pruebas iniciales de error para inventario, ventas/caja y compras/tesorería:
  - `InventoryPage.test.tsx`
  - `SalesCashPage.test.tsx`
  - `ProcurementTreasuryPage.test.tsx`
- **Incorporado:** prueba de navegación y retención de estado en `App.test.tsx`.
- **Pendiente de validar:** Vitest, TypeScript y build de producción. El repositorio remoto no contiene un lockfile de npm; el workflow usa `npm install`, no `npm ci`.

## 3. Cobertura identificada

- Existen pruebas de página para clientes, órdenes y taller.
- Se agregaron pruebas de error para inventario, ventas/caja y compras/tesorería.
- El backend incluye pruebas unitarias y de integración PostgreSQL, pero el estado local del usuario contiene correcciones y migraciones que no están en esta rama remota.
- Android tiene pruebas unitarias de políticas y pruebas instrumentadas de aislamiento offline/taller. No hay todavía prueba instrumentada dedicada a restauración de formularios y navegación entre módulos.
- **Pendiente:** cobertura funcional completa de inventario, ventas, caja, compras, proveedores y tesorería, incluyendo permisos, flujos exitosos, rechazos, idempotencia y errores de red.

## 4. Builds y CI

- La rama de trabajo actual está 24 commits por delante y 0 por detrás de `feature/order-spare-parts-lifecycle`, con head `845d0c05c91f7c383a79128fed554214a5166d7c` al momento de esta auditoría.
- Commits relevantes: Android ViewModel `8c6684a`; persistencia Android `c6068cf`, `ad6afb6`, `edac4fe`; retención de módulos Web `4fd1720`; navegación de sub-secciones Web `297d9f7`, `222c374`, `a41f1a9`; cobertura y errores Web `040847a`, `41538bc`, `4835285`, `2d9a890`.
- El árbol remoto de esta rama contiene migraciones hasta `0067_workshop_spare_part_physical_custody.sql`.
- Consulta de GitHub Actions para `work/finalization-web-android`: cero ejecuciones devueltas en la consulta realizada.
- **Hallazgo de configuración:** `.github/workflows/backend-ci.yml` dispara por push solo en `feature/backend-central-base`, `feature/backend-central-stage3-sync` y `main`; no incluye `work/**`. El workflow Android solo declara `pull_request` y `workflow_dispatch`, no push.
- Los workflows requieren PR o ejecución manual para validar esta rama. No se declara build verde.
- **Pendiente:** ejecutar Web lint/tests/build, backend Maven + PostgreSQL 16, Android unit tests y assembleDebug; luego revisar logs y artefactos reales.

## 5. Instalación Linux y despliegue

- El backend declara Java 21 y Spring Boot 3.5.6; CI usa PostgreSQL 16.
- Web usa Vite/React; CI instala Node 22 y ejecuta lint, tests y build.
- Android requiere Android SDK 35 y Gradle 8.9 según el workflow. La URL de API se inyecta con `-PdimensionTechApiBaseUrl=...`.
- `application.yml` expone puerto 8080, PostgreSQL por variables `DB_URL`, `DB_USER`, `DB_PASSWORD`, almacenamiento local configurable y health probes.
- Endpoints comprobados: `/api/v1/health`, `/api/v1/health/ready` y `/actuator/health`.
- **Observado:** no hay wrapper Gradle `gradlew`, lockfile npm, Docker Compose, unidad systemd ni configuración Nginx/Caddy en el árbol revisado.
- **Incorporado por separado:** guía de instalación/provisionamiento Linux en `docs/deployment/vm-linux-installation.md`, instrucciones operativas en `deploy/README.md` y plantillas `deploy/systemd/dimension-tech-backend.service` y `deploy/nginx/dimension-tech.conf`. Incluyen topología, red, PostgreSQL, systemd, Nginx, APK y requisitos de secretos. Son plantillas, no una VM ya configurada.
- **Bloqueado para despliegue real:** no se proporcionaron IP/DNS, CIDR de red, credenciales administrativas de VM, dominio/certificado TLS, secretos ni acceso remoto a la máquina.

## 6. Diferencia de configuración detectada

- `backend/.env.example` define `MERCADO_PAGO_ENABLED=false`.
- `application.yml` lee `MP_POINT_ENABLED` para habilitar Mercado Pago Point.
- La variable del ejemplo no coincide con la que consume Spring Boot. No se cambió automáticamente porque puede haber consumidores directos adicionales; debe unificarse al preparar el entorno.
- `backend/.env.example` incluye `INTEGRATIONS_KEYSTORE_PASSWORD`; el fragmento de `application.yml` revisado declara la ruta del keystore, no una propiedad de contraseña. Verificar cómo la lee el proveedor de secretos antes de configurar systemd.

## 7. Archivos locales y migraciones fuera de GitHub

El último estado local compartido en la conversación fue:

Archivos modificados:
- `backend/src/main/java/ar/com/dimensiontech/gestion/admin/AdministrationController.java`
- `backend/src/main/java/ar/com/dimensiontech/gestion/inventory/InventoryController.java`
- `backend/src/main/java/ar/com/dimensiontech/gestion/inventory/InventoryService.java`
- `backend/src/test/java/ar/com/dimensiontech/gestion/auth/AuthServiceIntegrationTest.java`
- `backend/src/test/java/ar/com/dimensiontech/gestion/inventory/InventoryServiceFullSchemaIntegrationTest.java`
- `backend/src/test/java/ar/com/dimensiontech/gestion/suppliers/SupplierTreasuryTariffFullSchemaIntegrationTest.java`

Migraciones nuevas locales:
- `db/migrations/0068_inventory_custody_movement_direction.sql`
- `db/migrations/0069_inventory_workshop_quarantine_origin.sql`

Ese estado local fue informado previamente y no se volvió a leer desde WSL en esta ejecución. Ninguno de esos archivos se ha incorporado desde una copia remota ni reemplazado. Las migraciones 0068/0069 no están en la rama GitHub inspeccionada. Por lo tanto, cualquier resultado de CI ejecutado contra esta rama no representaría el conjunto local completo ni validaría esos cambios.

## 8. Dictamen

**No certificado para instalación productiva.**

Quedaron incorporadas mejoras de navegación, retención de formularios guardables y estados de error; también se añadieron pruebas iniciales. No se ejecutaron compilaciones ni pruebas en esta ejecución. El despliegue real requiere acceso a la VM y definición de red/DNS/TLS, además de sincronizar y revisar los seis archivos de backend modificados y las migraciones locales 0068/0069.

No habilitar ARCA ni Mercado Pago en producción hasta completar configuración segura, homologación y autorización del titular.

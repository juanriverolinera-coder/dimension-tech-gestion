# Etapa 4 — Arquitectura de aplicaciones web y Android

Estado: arquitectura funcional y técnica definida; scaffolds iniciales web y Android agregados en esta rama. Implementación funcional e integración contra backend pendientes.
Rama de trabajo: `feature/stage4-web-android-architecture`.

## 1. Objetivo y límites

Construir dos clientes del mismo sistema de gestión de Dimensión Tech:
- **Web:** administración integral, recepción, taller, inventario, compras, ventas, caja, tesorería, reportes y configuración.
- **Android:** operación móvil de recepción y taller, consulta de órdenes, captura de evidencias y tareas técnicas.

Ambos consumen exclusivamente la API REST central Java/Spring Boot. Ningún cliente se conecta directamente a PostgreSQL ni implementa reglas financieras, tarifarias, de stock o autorización como fuente de verdad.

La etapa 4 solo puede considerarse cerrada cuando ambas aplicaciones compilan, pasan sus pruebas, consumen contratos API versionados y superan pruebas E2E por rol en staging.

## 2. Arquitectura lógica

```
Web React/TypeScript ─┐
                      ├── HTTPS / JSON / OpenAPI ── Backend Spring Boot ── PostgreSQL
Android Kotlin ───────┘                              ├── ARCA (adaptador)
                                                     ├── Mercado Pago Point (adaptador)
                                                     └── Outbox / Webhooks
```

- API versionada bajo `/api/v1`.
- Autenticación mediante sesión/token opaco; almacenamiento web en cookie segura HttpOnly cuando el backend soporte ese modo. No guardar tokens en localStorage.
- Android guarda credenciales/sesión en Android Keystore mediante almacenamiento cifrado.
- TLS obligatorio fuera de desarrollo.
- Los permisos se validan en el servidor; ocultar acciones en UI es solo una mejora de experiencia, nunca un control de seguridad.
- Los DTOs del cliente se generan o validan contra OpenAPI; no duplicar lógica de negocio.

## 3. Aplicación web

### Tecnología
- React + TypeScript.
- Vite para desarrollo/build.
- React Router para navegación.
- TanStack Query para consultas y caché remota.
- Formularios tipados y validación de entrada.
- Vitest + Testing Library para pruebas unitarias/componentes.
- Playwright para E2E en staging.

### Módulos y navegación
1. Inicio / indicadores operativos.
2. Clientes y organizaciones.
3. Equipos y catálogo.
4. Recepción y órdenes.
5. Diagnóstico, presupuestos e intervenciones.
6. Calidad, garantías y entrega.
7. Inventario, reservas y movimientos.
8. Compras, proveedores y cuentas por pagar.
9. Ventas y devoluciones.
10. Caja, pagos y tesorería.
11. Usuarios, roles, sucursales y auditoría.
12. Reportes y configuración.

### Estructura propuesta
```
frontend/
  src/
    app/             # router, providers, bootstrap
    api/             # cliente HTTP, errores, contratos
    auth/            # sesión y guards visuales
    components/      # componentes compartidos
    features/        # un directorio por módulo funcional
    layouts/         # shell, navegación, responsive
    pages/           # rutas
    styles/          # tokens y estilos globales
    test/            # utilidades y fixtures
  e2e/               # flujos Playwright
  package.json
  tsconfig.json
  vite.config.ts
```

## 4. Aplicación Android

### Tecnología
- Kotlin.
- Jetpack Compose y Material 3.
- Arquitectura por capas: UI, dominio, datos.
- ViewModel + StateFlow.
- Coroutines.
- Retrofit/OkHttp para API.
- Room solo para caché y cola local autorizada.
- Android Keystore para material criptográfico.
- WorkManager para sincronización reintentable.

### Módulos y navegación
1. Inicio de sesión.
2. Bandeja de órdenes asignadas.
3. Recepción y registro de equipo.
4. Detalle de orden e historial.
5. Diagnóstico y tareas técnicas.
6. Consumo solicitado de repuestos (confirmación final en servidor).
7. Evidencias/fotos con almacenamiento privado.
8. Calidad y checklist de pruebas.
9. Perfil y cierre de sesión.

### Estructura propuesta
```
android/
  app/
    src/main/java/ar/com/dimensiontech/gestion/
      core/       # red, sesión, seguridad, errores
      data/       # repositorios, Room, DTO
      domain/     # casos de uso y modelos
      feature/    # auth, orders, reception, repair, quality
      navigation/
      ui/theme/
  build.gradle.kts
  settings.gradle.kts
  gradle/libs.versions.toml
```

## 5. Identidad visual y experiencia

- Marca: Dimensión Tech.
- Estética: tecnológica, moderna, elegante y comercial.
- Paleta base: azul, blanco y negro; contraste AA como mínimo.
- Escritorio: navegación lateral, encabezado contextual, tablas filtrables, paneles de estado.
- Móvil: navegación inferior o drawer según rol, acciones primarias accesibles, formularios por pasos.
- Estados uniformes: cargando, vacío, error recuperable, sin permiso, conflicto, guardado y sincronización pendiente.
- Formularios de recepción deben minimizar errores y registrar condición física, accesorios entregados, verificaciones y aceptación del cliente.
- Confirmaciones explícitas para operaciones irreversibles; mostrar importes, medio, referencia y resultado.

## 6. Roles y acceso

Roles funcionales: administrador principal, administrador secundario, recepción, técnico, cajero y personal autorizado con permisos granulares por sucursal.

| Área | Administradores | Recepción | Técnico | Cajero |
|---|---|---|---|---|
| Clientes / equipos | Según permiso | Operación | Consulta necesaria | Consulta necesaria |
| Recepción / órdenes | Total según permiso | Alta y seguimiento | Órdenes asignadas | Consulta |
| Diagnóstico / trabajos | Supervisión | Consulta | Órdenes asignadas | Sin acceso operativo |
| Inventario | Administración | Consulta/solicitud | Consumo autorizado | Consulta |
| Caja / POS | Administración | Sin cierre de caja salvo permiso | Sin acceso | Caja y POS |
| Bancos / tesorería bancaria | **Sí, exclusivo** | **No** | **No** | **No** |
| Usuarios / permisos | Administradores | No | No | No |

La matriz definitiva debe coincidir con permisos reales del backend. Si la API deniega, la UI no debe simular éxito ni conservar cambios locales como confirmados.

## 7. Política offline y sincronización

Se permite caché local de datos mínimos necesarios y captura en borrador de tareas técnicas autorizadas. Toda operación pendiente se identifica como tal y conserva UUID/idempotency key.

No se confirma offline:
- cobros, pagos ni devoluciones;
- apertura/cierre y movimientos de caja;
- operaciones bancarias o transferencias;
- movimientos definitivos de stock, reservas/consumos;
- ventas confirmadas;
- facturación fiscal;
- autorizaciones de presupuestos o entrega.

Al recuperar conexión, el servidor revalida permisos, estado, versión y disponibilidad. Los conflictos se muestran al usuario; nunca se aplica “última escritura gana” a saldos, stock o libros financieros.

## 8. Contratos API y manejo de errores

- OpenAPI versionado y publicado desde backend.
- Paginación, filtros y orden explícitos.
- UUID como identificadores.
- Fechas ISO-8601 con zona explícita; moneda ISO-4217 y decimales seguros.
- Errores estructurados con código, mensaje legible, correlación y detalles de validación saneados.
- Reintentar automáticamente solo lecturas y operaciones idempotentes.
- Cada mutación sensible envía clave de idempotencia y versión esperada cuando corresponda.
- Nunca registrar tokens, contraseñas, datos completos de tarjetas, secretos ni payloads sensibles.

## 9. Estrategia de pruebas

### Web
- Unitarias: utilidades, validaciones, guards visuales, componentes.
- Integración: formularios, tablas, navegación y cliente API.
- Accesibilidad: teclado, foco, etiquetas, contraste.
- E2E: login por rol, recepción, orden, presupuesto, reparación, inventario, venta, caja y permisos bancarios denegados.

### Android
- Unitarias: dominio, validaciones y casos de uso.
- Instrumentadas: Room, Keystore, navegación y estados Compose.
- Integración: cliente API, expiración de sesión y sincronización.
- E2E: recepción, asignación, diagnóstico, tarea técnica, consumo solicitado, checklist y logout.

### Integración cruzada
- Contratos OpenAPI compatibles con backend.
- Pruebas de autorización por rol y sucursal.
- Doble envío, timeout, pérdida de red, sesión vencida y conflicto de versión.
- Comprobar que cajero, recepción y técnico reciben 403 en todas las rutas bancarias, incluso llamando directamente a la API.
- Ningún cliente debe conectarse directamente a PostgreSQL.

## 10. Criterios de cierre de etapa 4

- [ ] Backend de etapa 3 aprobado y contratos OpenAPI congelados.
- [ ] Web compila en CI, lint y pruebas unitarias/integración verdes.
- [ ] Android compila en CI y pruebas unitarias/instrumentadas verdes.
- [ ] Flujos E2E web y Android aprobados en staging.
- [ ] Matriz de permisos probada desde UI y API.
- [ ] Política offline aplicada y conflictos visibles.
- [ ] Accesibilidad y responsive revisados.
- [ ] Sin secretos en repositorio, bundles ni logs.
- [ ] Manual de instalación, configuración y operación por rol.
- [ ] Aceptación funcional documentada por el responsable del negocio.

## 11. Dependencias y límites de producción

La etapa 4 puede diseñarse y desarrollarse en paralelo en componentes no dependientes, pero no se declara cerrada ni se conecta a producción hasta que el backend esté aprobado.

ARCA requiere credenciales y homologación del titular/contador; Mercado Pago Point requiere cuenta, terminal y credenciales del titular. Estas credenciales se configuran fuera de GitHub, en un gestor seguro. Las pruebas de integración no autorizan cobros reales ni emisión fiscal productiva.

## 12. Registro de estado

Esta rama contiene la arquitectura acordada. No representa por sí sola una aplicación terminada ni una prueba de aceptación. Los checks se marcarán únicamente al adjuntar evidencia de CI y aceptación en staging.

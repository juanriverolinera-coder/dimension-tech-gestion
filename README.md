# Dimensión Tech — Gestión

Plataforma de gestión para el taller de reparación de celulares y la venta de accesorios de **Dimensión Tech**, Caseros, Buenos Aires.

## Aplicaciones

- **Web:** React + TypeScript + Vite. Acceso operativo con autenticación y permisos.
- **Backend:** Java 21 + Spring Boot + PostgreSQL.
- **Android:** Kotlin + Jetpack Compose. Aplicación móvil conectada al backend.

## Módulos integrados

- Clientes y dispositivos.
- Recepción, órdenes de reparación y evidencias.
- Diagnóstico, intervenciones técnicas, presupuestos y control de calidad.
- Repuestos, inventario, ubicaciones, reservas y custodia física en taller.
- Compras, proveedores, devoluciones y notas de crédito.
- Ventas, caja, cobros, devoluciones y compensaciones.
- Tesorería, cuentas, transferencias y conciliaciones.
- Administración de sucursales, empleados, puestos, permisos y dispositivos vinculados.
- Integraciones fiscales ARCA y Mercado Pago Point, sujetas a configuración, homologación y autorización del titular.

## Manuales

- [Manual de instalación y puesta en marcha para el administrador no técnico](docs/manuales/instalacion-administrador.md).
- [Instalación técnica de VM Linux](docs/deployment/vm-linux-installation.md).
- [Plantillas técnicas de despliegue](deploy/README.md).
- [Documentación Android](android/README.md).
- [Panel de administración](docs/panel-administracion.md).
- [Índice de documentación](docs/README.md).

## Demostración

La aplicación Web incluye una vista interactiva con información ficticia:

- Ejecutar el frontend con `npm run dev` desde `frontend/`.
- Abrir `http://localhost:5173/?demo=1`.
- Desde la pantalla de acceso también está disponible **Ver demostración interactiva del sistema**.

La app Android incluye **Ver demostración del sistema** en la pantalla de acceso. La demostración no escribe ni consulta datos operativos; personas, equipos e identificadores son ficticios.

## Desarrollo local

### Backend

Requisitos: JDK 21, Maven y PostgreSQL 16. Configurar `DB_URL`, `DB_USER` y `DB_PASSWORD`, aplicar todas las migraciones en orden y ejecutar:

```bash
cd backend
mvn spring-boot:run
```

### Web

Requisitos: Node.js 22.

```bash
cd frontend
npm install
npm run dev
```

### Android

Abrir `android/` en Android Studio con JDK 17, Gradle 8.9 y Android SDK Platform 35. Configurar la URL mediante `dimensionTechApiBaseUrl`. Para el emulador en desarrollo puede utilizarse `http://10.0.2.2:8080/` si el build debug permite HTTP.

## Validación y estado de despliegue

La integración Stage 4 de Backend, PostgreSQL, Web y Android se fusionó en `main` mediante [PR #43](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/43). El registro de cierre está en [PR #44](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/44) y [docs/plan/cierre-tecnico-y-habilitacion-produccion.md](docs/plan/cierre-tecnico-y-habilitacion-produccion.md).

**Estado:** código integrado y validaciones automatizadas aprobadas; la instalación productiva, el bootstrap del primer administrador, la firma y distribución release de Android, el backup/restauración en infraestructura real y la aceptación operativa deben completarse antes de abrir el sistema al negocio. Seguimiento: [issue #45](https://github.com/juanriverolinera-coder/dimension-tech-gestion/issues/45).

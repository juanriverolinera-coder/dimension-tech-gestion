# Dimensión Tech — Gestión

Plataforma de gestión para el taller de reparación de celulares y la venta de accesorios de **Dimensión Tech**, Caseros, Buenos Aires.

## Aplicaciones

- **Web:** React + TypeScript + Vite. Acceso operativo con autenticación y permisos.
- **Backend:** Java 21 + Spring Boot + PostgreSQL.
- **Android:** Kotlin + Jetpack Compose. Aplicación móvil conectada al backend.

## Módulos implementados en la plataforma

- Clientes y dispositivos.
- Recepción, órdenes de reparación y evidencias.
- Diagnóstico, intervenciones técnicas, presupuestos y control de calidad.
- Repuestos, inventario, ubicaciones, reservas y custodia física en taller.
- Compras, proveedores, devoluciones y notas de crédito.
- Ventas, caja, cobros, devoluciones y compensaciones.
- Tesorería, cuentas, transferencias y conciliaciones.
- Administración de sucursales, empleados, puestos, permisos y dispositivos vinculados.
- Integraciones fiscales ARCA y Mercado Pago (sujetas a configuración de credenciales y ambiente).

## Vista de demostración

La aplicación web incluye una vista interactiva con información ficticia para recorrer el tablero, órdenes, inventario e informes y para imprimir un comprobante de orden:

- Ejecutar el frontend con `npm run dev` desde `frontend/`.
- Abrir `http://localhost:5173/?demo=1`.
- Desde la pantalla de acceso también está disponible el enlace **Ver demostración interactiva del sistema**.

La app Android incluye una entrada **Ver demostración del sistema** en la pantalla de acceso para recorrer un tablero móvil y una orden ficticia sin conectarse a una cuenta real.

> La demostración no escribe ni consulta datos operativos. Las cifras, personas, equipos e identificadores son ficticios.

## Desarrollo local

### Backend

Requisitos: JDK 21, Maven y PostgreSQL 16.

Configurar `DB_URL`, `DB_USER` y `DB_PASSWORD`, aplicar en orden los archivos de `db/migrations/` y ejecutar:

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

El proxy de Vite envía `/api` a `http://localhost:8080` por defecto. Se puede cambiar mediante `VITE_BACKEND_TARGET`.

### Android

Abrir el directorio `android/` en Android Studio con JDK 17 y Gradle 8.9. Configurar la URL del backend mediante `-PdimensionTechApiBaseUrl=https://HOST/`. Para el emulador Android, el host local del equipo suele ser `http://10.0.2.2:8080/` en una configuración de desarrollo que permita HTTP.

## Base de datos

Las migraciones versionadas están en `db/migrations/`. Las pruebas SQL de integridad están en `db/tests/`. Aplicar todas las migraciones desde una base vacía y ejecutar las pruebas SQL y de integración antes de usar el sistema con datos reales.

## Estado de validación y despliegue

La rama de integración de trabajo es `work/finalization-web-android`; el PR de revisión es [#39](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/39). No se considera aprobado un componente hasta que sus pruebas se ejecuten correctamente. La demostración visual es independiente de la base operativa y no constituye una certificación de producción.

La configuración de una VM, dominio, TLS, secretos y firma de APK requiere completar los parámetros de infraestructura y credenciales del entorno de destino.

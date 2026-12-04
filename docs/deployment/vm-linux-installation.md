# Instalación de Dimensión Tech en VM Linux

**Estado:** runbook de preparación. No implica que una VM haya sido creada, configurada o desplegada.

## 1. Topología recomendada

Una VM Ubuntu Server LTS en la red privada del negocio, con estos componentes:

- PostgreSQL 16 escuchando solo en loopback.
- Backend Spring Boot en Java 21, escuchando solo en loopback en el puerto 8080.
- Nginx sirviendo el build estático de Vite y enviando `/api/` al backend.
- Acceso externo/interno a la Web y API mediante HTTPS en 443.
- Android configurado con la URL HTTPS del mismo origen.

No exponer PostgreSQL (5432) ni el puerto interno del backend (8080) a la LAN/Internet. Abrir SSH solo desde una red administrativa conocida; 80/443 según el uso de HTTP redirect y HTTPS.

## 2. Datos que deben definirse en la instalación

No inventar estos valores. Registrar en el inventario de infraestructura antes de ejecutar los comandos:

- IP fija/reserva DHCP de la VM.
- CIDR de la LAN autorizada.
- Nombre DNS interno o dominio público.
- Certificado TLS válido y su método de renovación.
- Usuario administrativo Linux y método de acceso SSH.
- Contraseñas aleatorias de PostgreSQL y del usuario de servicio.
- Ruta persistente para adjuntos y keystore.
- Responsable de backup y destino externo de las copias.

## 3. Paquetes y versiones

Versiones alineadas con el código/CI inspeccionado:

- Ubuntu Server LTS (versión exacta a confirmar al provisionar).
- PostgreSQL 16.
- OpenJDK 21 para backend.
- Node.js 22 para Web.
- Android SDK Platform 35 y Gradle 8.9 para generar APK.

El repositorio no contiene wrapper Gradle `gradlew`; la CI instala Gradle 8.9. Tampoco contiene lockfile npm, por lo que la instalación Web no es reproducible byte a byte todavía.

## 4. PostgreSQL

1. Instalar PostgreSQL 16 desde un repositorio de paquetes confiable.
2. Crear una base exclusiva para la instalación y un usuario de aplicación con permisos mínimos.
3. Mantener PostgreSQL en loopback; no habilitar 5432 en firewall.
4. Aplicar migraciones SQL en orden ascendente, desde una base vacía, usando `psql -v ON_ERROR_STOP=1`. La CI aplica los archivos de `db/migrations` en orden alfabético.
5. Ejecutar las validaciones de esquema disponibles en `db/tests` y la suite backend sobre PostgreSQL 16.

**Estado verificado:** `main` contiene la secuencia de migraciones `0001–0076`. La CI posterior al merge aplicó el esquema desde bases vacías y aprobó las pruebas PostgreSQL. Aplicar siempre la lista completa vigente; no usar copias locales antiguas ni detenerse en la migración 0067.

No reutilizar bases de pruebas ni las credenciales de CI.

La migración `0076_initial_administration_catalog.sql` crea los catálogos iniciales de áreas, puestos, perfiles y permisos. No crea una cuenta ni contraseñas.

## 5. Primera cuenta administradora

La primera cuenta se crea una sola vez mediante `POST /api/v1/bootstrap/first-administrator`. La función permanece deshabilitada si no existe la variable `DIMENSION_TECH_BOOTSTRAP_TOKEN`, que debe contener un secreto aleatorio de al menos 32 caracteres y cargarse solo en el entorno protegido del backend. Nunca incluirlo en Git, el frontend ni el APK.

Ejemplo de solicitud por HTTPS (usar valores reales solo durante la instalación; no guardar la contraseña en el repositorio ni en el historial del terminal):

```http
POST /api/v1/bootstrap/first-administrator
X-Installation-Bootstrap-Token: <secreto-temporal-de-instalacion>
Content-Type: application/json

{
  "firstName": "<nombre-del-administrador>",
  "lastName": "<apellido-del-administrador>",
  "email": "<correo-administrativo>",
  "password": "<contrasena-fuerte-elegida-por-el-administrador>",
  "organizationLegalName": "<razon-social-legal>",
  "organizationName": "Dimensión Tech",
  "branchCode": "CASEROS",
  "branchName": "Dimensión Tech - Caseros",
  "branchAddress": "<domicilio-del-local>",
  "locality": "Caseros",
  "province": "Buenos Aires"
}
```

La contraseña debe tener entre 12 y 128 caracteres e incluir mayúscula, minúscula y número. La razón social y el domicilio se deben completar con los datos reales del titular; no inventarlos ni usar datos fiscales ficticios. El documento de la persona administradora se registra como identidad de cuenta de sistema, sin inventar ni solicitar un DNI.

La operación crea la organización, la sucursal inicial activa, la cuenta personal del administrador principal y el registro de auditoría dentro de una única transacción. Un bloqueo de base de datos evita dos altas simultáneas. El sistema registra permanentemente que la puesta en marcha fue completada; aunque se revoque el administrador, la ruta no vuelve a habilitarse. Tras recibir confirmación, retirar `DIMENSION_TECH_BOOTSTRAP_TOKEN` del entorno y reiniciar el backend. Si la instalación ya fue inicializada, la operación responde conflicto y no crea otra cuenta.

## 6. Backend Spring Boot

El proyecto declara Spring Boot 3.5.6 y Java 21. El puerto predeterminado es 8080; configurar explícitamente la dirección de escucha loopback y las variables de entorno:

- `DB_URL=jdbc:postgresql://127.0.0.1:5432/<base>`
- `DB_USER=<usuario_aplicacion>`
- `DB_PASSWORD=<secreto>`
- `SERVER_PORT=8080`
- `SERVER_ADDRESS=127.0.0.1`
- `DIMENSION_TECH_STORAGE_ROOT=/var/lib/dimension-tech/files`
- `INTEGRATIONS_KEYSTORE_PATH=<ruta protegida fuera del repositorio>`
- `INTEGRATIONS_KEYSTORE_PASSWORD=<secreto de al menos 24 caracteres>`

La contraseña del keystore la lee directamente `JceksInstallationSecretStore` desde el entorno del proceso. Cargarla mediante el gestor de secretos del servidor, nunca desde Git ni desde `application.yml`.

El artefacto indicado por el workflow es `backend/target/dimension-tech-backend-0.1.0-SNAPSHOT.jar`.

Ejemplo de compilación, una vez sincronizado el código final:
```bash
mvn -B -f backend/pom.xml clean verify
```

Ejemplo de prueba local de salud:
```bash
curl --fail http://127.0.0.1:8080/actuator/health
curl --fail http://127.0.0.1:8080/api/v1/health
curl --fail http://127.0.0.1:8080/api/v1/health/ready
```

El repositorio incluye la plantilla `deploy/systemd/dimension-tech-backend.service`. Revisarla, copiarla a `/etc/systemd/system/` y validarla con `systemd-analyze verify` durante la instalación. La unidad todavía no está instalada ni verificada en una VM real. Crear el usuario de servicio sin shell interactivo, con escritura solo en el directorio de archivos y lectura de configuración.

No incluir secretos en Git, en el APK ni en el frontend.

## 7. Web y Nginx

El frontend tiene scripts `npm run lint`, `npm test` y `npm run build`. En una copia de trabajo:
```bash
cd frontend
npm install --no-audit --no-fund
npm run lint
npm test
npm run build
```

Vite genera el sitio estático en su directorio de salida predeterminado `dist`. Publicar el contenido generado en un directorio de solo lectura para Nginx. Configurar Nginx para:

- Servir la SPA desde el directorio de build.
- Resolver rutas de frontend a `index.html`.
- Proxy de `/api/` hacia `http://127.0.0.1:8080/api/`.
- No publicar `/actuator` al público; si se necesita monitoreo, limitarlo a loopback o red de monitoreo.
- Forzar HTTPS y habilitar certificados TLS válidos.

El proxy de `VITE_BACKEND_TARGET` en `vite.config.ts` es para desarrollo de Vite; no reemplaza el proxy inverso de producción.

## 8. APK Android

El proyecto configura la URL mediante la propiedad Gradle `dimensionTechApiBaseUrl`. Retrofit requiere una URL base con barra final.

Build de depuración para una instalación local:
```bash
cd android
gradle :app:testDebugUnitTest :app:assembleDebug -PdimensionTechApiBaseUrl=https://<host-configurado>/
```

El workflow usa Gradle 8.9, JDK 17 y Android SDK Platform 35. La URL debe ser la URL HTTPS real de la VM, no localhost ni la IP del emulador.

El build `debug` permite HTTP sin TLS; no usarlo para operar con credenciales/datos reales en una red no confiable. El build `release` bloquea cleartext, pero el proyecto inspeccionado no declara configuración de firma release. Para distribuir un APK de producción falta configurar firma segura fuera del repositorio (keystore y contraseñas mediante secretos), generar el APK firmado y verificar su instalación/actualización. No subir el keystore a GitHub.

## 9. Firewall y red

- SSH: permitir únicamente desde IP/CIDR administrativo.
- 80: opcional para redirigir a HTTPS.
- 443: permitir desde los segmentos de usuarios que deban acceder.
- 8080 y 5432: no publicar en la interfaz de red; mantener loopback.
- No abrir puertos de base de datos en el router ni hacer port-forwarding.
- Si la Web se usa desde Internet, usar DNS y certificado TLS públicos, VPN para acceso administrativo y política de backups fuera de la VM.

La regla exacta de UFW depende del CIDR y del método de administración; no aplicar una regla genérica que pueda bloquear el acceso SSH.

## 10. Secretos e integraciones

Las integraciones externas están desactivadas por defecto en `application.yml` y en `.env.example`. La variable correcta para Point es `MP_POINT_ENABLED=false`; no usar `MERCADO_PAGO_ENABLED`. Mantener ARCA y Mercado Pago deshabilitados hasta que el titular configure credenciales/certificados en el gestor de secretos y complete homologación.

## 11. Backups y operación

Antes de abrir el sistema:
- Definir backup diario de PostgreSQL y prueba periódica de restauración.
- Respaldar por separado archivos adjuntos y material del keystore, con cifrado y control de acceso.
- Registrar versión/commit desplegado y número de última migración aplicada.
- Verificar health/readiness, espacio de disco, rotación de logs y alertas de servicio.
- Probar login, permisos por puesto/sucursal, recepción, reparación, inventario, venta, caja, compras y tesorería con cuentas de prueba.

## 12. Criterio de habilitación

La VM solo se considera preparada cuando la base se construye desde cero con todas las migraciones revisadas, los tests y builds están verdes, el backend queda restringido a loopback, Nginx publica HTTPS, el APK release está firmado y validado, y se probó backup/restauración.

A fecha de esta guía, no se ejecutó ninguno de esos pasos en una VM real.

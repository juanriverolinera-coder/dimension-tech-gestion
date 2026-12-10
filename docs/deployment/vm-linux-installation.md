# Instalación de Dimensión Tech en VM Linux

**Estado:** runbook de preparación. El procedimiento operativo vigente para Caseros está en [Operación en Ubuntu](../../deploy/README.md). El anfitrión físico no fue configurado desde este repositorio.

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

El repositorio no contiene wrapper Gradle `gradlew`; la CI instala Gradle 8.9. La rama de auditoría contiene `frontend/package-lock.json`; usar `npm ci` para instalar las dependencias fijadas. Esto no garantiza por sí solo reproducibilidad byte a byte del build.

## 4. PostgreSQL

1. Instalar PostgreSQL 16 desde un repositorio de paquetes confiable.
2. Crear una base exclusiva para la instalación y un usuario de aplicación con permisos mínimos.
3. Mantener PostgreSQL en loopback; no habilitar 5432 en firewall.
4. Inicializar con `scripts/init-db-prod.sh` desde una base dedicada vacía. El despliegue posterior reutiliza el historial con SHA-256. La secuencia está en `db/migrations/`.
5. Ejecutar las validaciones de esquema disponibles en `db/tests` y la suite backend sobre PostgreSQL 16.

No reutilizar bases de pruebas ni las credenciales de CI.

## 5. Backend Spring Boot

El proyecto declara Spring Boot 3.5.6 y Java 21. El puerto predeterminado es 8080; configurar explícitamente la dirección de escucha loopback y las variables de entorno:

- `DB_URL=jdbc:postgresql://127.0.0.1:5432/<base>`
- `DB_USER=<usuario_aplicacion>`
- `DB_PASSWORD=<secreto>`
- `SERVER_PORT=8080`
- `SERVER_ADDRESS=127.0.0.1`
- `DIMENSION_TECH_STORAGE_ROOT=/var/lib/dimension-tech/files`
- `DIMENSION_TECH_RRHH_STORAGE_ROOT=/var/lib/dimension-tech/files/rrhh`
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

La unidad `deploy/systemd/dimension-tech-backend.service` usa Java con heap máximo de 1536 MB. `scripts/deploy-linux.sh` verifica e instala la unidad. Crear el usuario de servicio sin shell interactivo y conservar el almacén bajo `/var/lib/dimension-tech`.

No incluir secretos en Git, en el APK ni en el frontend.

## 6. Web y Nginx

El frontend tiene scripts `npm run lint`, `npm test` y `npm run build`. En una copia de trabajo:
```bash
cd frontend
npm ci --no-audit --no-fund
npm audit --audit-level=high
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

## 7. APK Android

El proyecto configura la URL mediante la propiedad Gradle `dimensionTechApiBaseUrl`. Retrofit requiere una URL base con barra final.

Build de depuración para una instalación local:
```bash
cd android
gradle :app:testDebugUnitTest :app:assembleDebug -PdimensionTechApiBaseUrl=https://dimensiontech.lan/
```

El workflow usa Gradle 8.9, JDK 17 y Android SDK Platform 35. La URL debe ser la URL HTTPS real de la VM, no localhost ni la IP del emulador.

El build `debug` permite HTTP sin TLS; no usarlo para operar con credenciales/datos reales en una red no confiable. El build `release` bloquea cleartext, y declara firma configurable mediante secretos externos. Para distribuir un APK de producción falta provisionar la clave real, generar el APK firmado y verificar su instalación/actualización. No subir el keystore a GitHub.

## 8. Firewall y red

- SSH: permitir únicamente desde IP/CIDR administrativo.
- 80: opcional para redirigir a HTTPS.
- 443: permitir desde los segmentos de usuarios que deban acceder.
- 8080 y 5432: no publicar en la interfaz de red; mantener loopback.
- No abrir puertos de base de datos en el router ni hacer port-forwarding.
- Si la Web se usa desde Internet, usar DNS y certificado TLS públicos, VPN para acceso administrativo y política de backups fuera de la VM.

La regla exacta de UFW depende del CIDR y del método de administración; no aplicar una regla genérica que pueda bloquear el acceso SSH.

## 9. Secretos e integraciones

Las integraciones externas están desactivadas por defecto en `application.yml` y en `.env.example`. La variable correcta para Point es `MP_POINT_ENABLED=false`; no usar `MERCADO_PAGO_ENABLED`. Mantener ARCA y Mercado Pago deshabilitados hasta que el titular configure credenciales/certificados en el gestor de secretos y complete homologación.

## 10. Backups y operación

Antes de abrir el sistema:
- Programar respaldos coordinados de PostgreSQL y del árbol de archivos con `scripts/backup-linux.sh`, y ensayar recuperación con `scripts/restore-linux.sh`. Los adjuntos de RRHH y logotipos se incluyen en el mismo respaldo.
- Respaldar el material del keystore y el TLS por separado con cifrado y control de acceso.
- Registrar versión/commit desplegado y número de última migración aplicada.
- Verificar health/readiness, espacio de disco, rotación de logs y alertas de servicio.
- Probar login, permisos por puesto/sucursal, recepción, reparación, inventario, venta, caja, compras y tesorería con cuentas de prueba.

## 11. Criterio de habilitación

La VM solo se considera preparada cuando la base se construye desde cero con todas las migraciones revisadas, los tests y builds están verdes, el backend queda restringido a loopback, Nginx publica HTTPS, el APK release está firmado y validado, y se probó backup/restauración.

A fecha de esta guía, no se ejecutó ninguno de esos pasos en una VM real.

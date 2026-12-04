# Plantillas de despliegue Linux

Estas plantillas son una base para una VM dedicada. No están instaladas ni verificadas en una VM real. Reemplazar `HOST_VM_O_DNS`, revisar rutas y certificados, y validar con `systemd-analyze verify` y `nginx -t` antes de habilitar servicios.

## Backend systemd

1. Crear usuario de servicio sin login y directorios:
   ```bash
   sudo useradd --system --home /var/lib/dimension-tech --shell /usr/sbin/nologin dimension-tech
   sudo install -d -o dimension-tech -g dimension-tech -m 0750 /var/lib/dimension-tech/files
   sudo install -d -o root -g dimension-tech -m 0750 /etc/dimension-tech
   sudo install -d -o root -g dimension-tech -m 0750 /opt/dimension-tech/backend/target
   ```
2. Copiar el JAR generado a `/opt/dimension-tech/backend/target/dimension-tech-backend-0.1.0-SNAPSHOT.jar`.
3. Crear `/etc/dimension-tech/backend.env` con permisos `0640`, propietario `root:dimension-tech`. Variables mínimas:
   ```dotenv
   DB_URL=jdbc:postgresql://127.0.0.1:5432/BASE_DE_DATOS
   DB_USER=USUARIO_APLICACION
   DB_PASSWORD=SECRETO_ALEATORIO
   SERVER_PORT=8080
   SERVER_ADDRESS=127.0.0.1
   DIMENSION_TECH_STORAGE_ROOT=/var/lib/dimension-tech/files
   ARCA_ENABLED=false
   MP_POINT_ENABLED=false
   ```
   Agregar `INTEGRATIONS_KEYSTORE_PATH` y `INTEGRATIONS_KEYSTORE_PASSWORD` solo desde el gestor de secretos del servidor. La contraseña debe tener al menos 24 caracteres.
4. Instalar `systemd/dimension-tech-backend.service` en `/etc/systemd/system/`, validar y habilitar:
   ```bash
   sudo systemd-analyze verify /etc/systemd/system/dimension-tech-backend.service
   sudo systemctl daemon-reload
   sudo systemctl enable --now dimension-tech-backend
   sudo systemctl status dimension-tech-backend
   ```
   La unidad está versionada en el repositorio; todavía no está instalada ni validada en una VM real.

## PostgreSQL

- Mantener `listen_addresses = 'localhost'`.
- Permitir autenticación local por socket para administración y SCRAM desde `127.0.0.1/32` para el usuario de aplicación.
- No abrir el puerto 5432 en UFW ni en el router.
- Crear una base y rol dedicados. No usar las credenciales de CI.
- Aplicar todas las migraciones vigentes en orden desde una base vacía y ejecutar las pruebas de esquema antes de arrancar el backend.

**Estado verificado:** `main` contiene la secuencia de migraciones `0001–0075`. La CI posterior al merge aplicó el esquema desde bases vacías y aprobó las pruebas PostgreSQL. No usar copias locales antiguas ni detenerse en la migración 0067.

## Web y Nginx

1. Ejecutar `npm install`, `npm run lint`, `npm test`, `npm run build` en `frontend/`.
2. Copiar el contenido de `frontend/dist/` a `/var/www/dimension-tech/`.
3. Reemplazar `HOST_VM_O_DNS` y configurar certificado TLS válido.
4. Instalar `nginx/dimension-tech.conf` en `/etc/nginx/sites-available/dimension-tech`, crear el enlace en `sites-enabled`, verificar con `sudo nginx -t` y recargar Nginx.
5. El backend escucha solo en loopback. Nginx es el único punto de entrada a `/api/`. El endpoint Actuator queda denegado desde Nginx; usar monitoreo local si hace falta.

## Firewall

Primero autorizar el origen administrativo real para SSH; no activar UFW sin verificar que la regla corresponde a la sesión de administración:
```bash
sudo ufw allow from CIDR_ADMINISTRATIVO to any port 22 proto tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw deny 5432/tcp
sudo ufw deny 8080/tcp
sudo ufw status verbose
```
Si el servicio no necesita HTTP público, limitar el puerto 80 a la red interna o quitarlo después de resolver el certificado. No hacer port-forwarding de 5432 ni 8080.

## Android

- Usar la URL HTTPS final del DNS configurado, con barra final:
  `-PdimensionTechApiBaseUrl=https://HOST_VM_O_DNS/`.
- Build de verificación:
  `gradle :app:testDebugUnitTest :app:assembleDebug -PdimensionTechApiBaseUrl=https://HOST_VM_O_DNS/`.
- Para distribución, configurar firma release fuera del repositorio y generar un APK firmado. El proyecto inspeccionado no declara todavía un signingConfig release; no distribuir un APK sin verificar firma e instalación.

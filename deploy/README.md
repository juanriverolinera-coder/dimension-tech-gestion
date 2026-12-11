# Operación de Dimensión Tech en Ubuntu

La configuración del repositorio apunta a Ubuntu 24.04 con 4 GB, PostgreSQL 16 con clientes de la misma versión, Java 21 y Nginx. El dominio de oficina es `dimensiontech.lan` y el backend escucha únicamente en `127.0.0.1:8080`. Arrancá con `deploy/preflight.sh`. La instalación física y la confianza de la CA en los equipos de oficina requieren validación en Caseros.

## Preparación del anfitrión

1. Confirmá que dnsmasq resuelva `dimensiontech.lan` a la IP prevista y que la CA interna sea de confianza en Web y Android. Instalá la cadena y la clave en `/etc/dimension-tech/tls/fullchain.pem` y `/etc/dimension-tech/tls/privkey.pem`. El certificado debe incluir el nombre LAN. Android admite una CA instalada por el usuario únicamente para el nombre exacto `dimensiontech.lan`; en release el transporte es HTTPS.
2. Creá el usuario de sistema `dimension-tech`, el directorio protegido `/etc/dimension-tech` y una base dedicada en PostgreSQL 16. Usá SCRAM y escucha local. El rol de aplicación debe ser propietario de la base dedicada. Mantené los puertos 5432 y 8080 fuera de la red.
3. Instalá `/etc/dimension-tech/backend.env` con permisos `0640` y propietario `root:dimension-tech`. Tomá las variables de [backend/.env.example](../backend/.env.example), completá las credenciales en el anfitrión y usá `DB_URL=jdbc:postgresql://127.0.0.1:5432/<base>`. Mantené ARCA y Point desactivados hasta homologación.
4. Configurá para la shell que ejecuta las herramientas `PGHOST=127.0.0.1`, `PGPORT=5432`, `PGDATABASE` y `PGUSER` de la misma base, y `PGPASSFILE` protegido con modo `0600`. El archivo de systemd y el passfile tienen formatos distintos. Las herramientas no cargan archivos de entorno con `source`.

Web usa el mismo origen que la API en `https://dimensiontech.lan`. Nginx enruta `/api/` al backend sin CORS abierto y no publica Actuator. Android usa `-PdimensionTechApiBaseUrl=https://dimensiontech.lan/`. Nginx admite 11 MB para solicitudes generales y 152 MB en `/api/v1/app/releases`. Spring usa `MULTIPART_MAX_FILE_SIZE=150MB` y `MULTIPART_MAX_REQUEST_SIZE=152MB`. Los límites de negocio son 150 MB por APK, 10 MB por adjunto RRHH y 2 MB por logo.

## Instalación y actualización

Generá los artefactos en CI o en una estación de trabajo con `mvn -B -f backend/pom.xml package` y, en `frontend/`, `npm ci --no-audit --no-fund && npm run build`. Conservá el directorio `dist` y el JAR del mismo commit.

1. Para una actualización, generá primero el respaldo coordinado descrito abajo. Conservá también los datos necesarios para volver a la versión anterior.
2. Con la configuración de PostgreSQL disponible en la shell de root, ejecutá `scripts/deploy-linux.sh RUTA_JAR RUTA_DIST`. El script versiona los artefactos por contenido y activa un enlace `/opt/dimension-tech/current`. Detiene el servicio antes de migrar, comprueba la disponibilidad local y valida Nginx antes de recargarlo. Al fallar la activación, intenta recuperar la versión y configuración previas. Las migraciones son de avance y no se revierten junto con los binarios.
3. `scripts/init-db-prod.sh` registra las migraciones por nombre y SHA-256 en `dimension_deploy.schema_migrations` y aborta ante cambios en una migración aplicada. Usa una transacción y un bloqueo asesor de PostgreSQL. Las migraciones actuales de la secuencia se aplican de una vez o no se aplican. Una base que ya tenga `dimension_tech` sin historial requiere reconciliar su versión con el administrador antes de usar el script. No se marcan migraciones como aplicadas por inferencia.

Los binarios viven en `/opt/dimension-tech/releases`. Los archivos privados quedan bajo `/var/lib/dimension-tech/files`, con `rrhh/` para legajos y `branding/` para logotipos y `android-releases/` para APK. Estos directorios quedan fuera del árbol de artefactos y son escribibles por systemd dentro de `/var/lib/dimension-tech`. Este despliegue es nativo y no requiere Compose. Si se ejecuta el backend en un contenedor, mapeá ese árbol completo a un volumen persistente en el mismo destino y conservá a RRHH bajo el árbol respaldado. El tamaño del heap de producción es 1536 MB.

## Respaldo y restauración

- Creá un destino privado de respaldos fuera del almacén de archivos, preferentemente en un medio distinto. Ejecutá `scripts/backup-linux.sh /ruta/privada/respaldos` con el rol de base indicado y permisos de control del servicio. El script detiene temporalmente el backend para tomar `pg_dump` y el archivo tar del árbol completo. Conserva base, adjuntos RRHH, logos y otros adjuntos del mismo almacén, con SHA-256 y un directorio publicado al terminar. La instalación debe tener una sola instancia escritora en esa ventana.
- Para recuperar un respaldo, provisioná una base PostgreSQL 16 **vacía**, detené el servicio y usá una ruta de archivos **vacía**. Exportá `PGDATABASE` de destino y, para un ensayo aislado, `DT_STORAGE_ROOT` con la ruta absoluta alternativa. Ejecutá `scripts/restore-linux.sh /ruta/al/respaldo`. Verifica la integridad y el contenido del tar antes de cargar la base. Usa el usuario de servicio como propietario de archivos cuando se ejecuta como root. El cambio de base activa y el arranque se hacen después de verificar el destino.
- Guardá la configuración y secretos del anfitrión en su mecanismo de recuperación autorizado. El respaldo de la aplicación contiene información sensible y necesita una política de acceso, cifrado y retención. Probá la recuperación periódicamente en un destino separado.

El ensayo automático `scripts/test-deploy-linux.sh` crea dos bases descartables y verifica migraciones, reejecución, recuperación de la configuración y de archivos de RRHH y Marca, rechazo de corrupción y protección de destinos existentes. Simula el control de systemd y usa PostgreSQL real. En oficina queda verificar la unidad instalada, HTTPS, acceso a ambas variantes y descarga de adjuntos después de reiniciar, más las pruebas físicas de interfaz Android, impresión y lectura QR.

### Distribución Android

Instalá Android SDK Build Tools 35.0.0 en Ubuntu y configurá las rutas de `apksigner` y `aapt2` en `backend.env`. Informá la huella SHA-256 del certificado de distribución, en hexadecimal sin separadores, mediante `DIMENSION_TECH_ANDROID_SIGNER_SHA256`. Sin esa variable, la primera publicación fija el certificado para las siguientes versiones. El backup existente incluye los APK bajo el árbol de archivos. Conservá una copia cifrada del keystore fuera del servidor Web y usá siempre la misma clave de firma.

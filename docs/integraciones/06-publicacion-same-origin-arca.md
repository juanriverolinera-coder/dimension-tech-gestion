# Publicación same-origin del asistente ARCA

## Ruta

El backend Spring Boot sirve los recursos estáticos ubicados en `src/main/resources/static`.
La pantalla se publica en:

- `/admin/arca/` (índice `index.html`)
- `/admin/arca/arca-setup.js`

Los archivos se mantienen también en `frontend/prototipos/` como fuente editable del prototipo. Al modificar el asistente, actualizar ambas copias en el mismo cambio y comprobar que no difieran.

## Mismo origen y HTTPS

La pantalla utiliza rutas relativas al origen actual para consumir `/api/v1`. Debe exponerse detrás del mismo dominio HTTPS que la API; no publicar el asistente en un dominio estático independiente. Si TLS termina en un proxy inverso, este debe reenviar al backend solo tráfico HTTPS validado, preservar el host y configurar correctamente los encabezados forwarded de Spring Boot. El proxy debe redirigir HTTP a HTTPS y no exponer directamente el puerto interno del backend a Internet.

## Seguridad de instalación

Configurar fuera del repositorio, en el servidor de cada instalación:

- `INTEGRATIONS_KEYSTORE_PATH`: ruta absoluta y protegida al almacén JCEKS.
- La contraseña del keystore mediante el mecanismo de secretos del entorno de despliegue (nunca en Git, archivos versionados, logs o parámetros públicos).
- `DB_URL`, `DB_USER` y `DB_PASSWORD` mediante secretos del entorno.

El usuario administrador inicia sesión desde la pantalla. El token se conserva solo en memoria del navegador. Los endpoints fiscales verifican el rol administrador en el backend. El certificado público y la clave privada se transmiten únicamente por HTTPS al backend; el backend almacena los secretos en JCEKS y la base conserva referencias opacas.

## Homologación

1. Configurar los datos fiscales desde la pantalla.
2. Generar localmente la clave privada y el CSR; conservar la clave privada en el equipo seguro del titular.
3. Emitir el certificado de homologación desde WSASS y asociar el certificado al servicio WSFE.
4. Cargar certificado y clave desde la pantalla HTTPS.
5. Ejecutar la verificación remota. Esta realiza autenticación WSAA y consulta de solo lectura `FECompUltimoAutorizado` en WSFEv1.
6. La promoción deja la emisión bloqueada. No habilitar comprobantes de prueba sin una decisión explícita del administrador.

Los certificados, claves privadas, contraseñas, CUIT y credenciales fiscales no deben copiarse al repositorio ni compartirse por chat. Producción permanece bloqueada y fuera del alcance de esta configuración.

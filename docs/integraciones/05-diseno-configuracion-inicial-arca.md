# Configuración inicial de ARCA — diseño funcional

## Objetivo
Incorporar un asistente de configuración fiscal accesible solo para administradores. Debe permitir completar los datos de la empresa, instalar el certificado de homologación, validar la conexión y dejar la emisión bloqueada hasta cumplir todas las condiciones.

## Estado de este entregable
El archivo `frontend/prototipos/configuracion-inicial-arca.html` es una maqueta navegable y adaptable a escritorio/móvil. No forma parte todavía de una aplicación frontend integrada (el repositorio solo contiene la carpeta frontend documental), no envía archivos y no realiza llamadas a ARCA. Los nombres de archivos se muestran únicamente en el navegador para ilustrar el flujo. No ingresar credenciales reales en esta maqueta.

## Flujo de pantalla
1. **Datos fiscales:** CUIT emisor, razón social, condición frente al IVA, punto de venta y domicilio de referencia.
2. **Certificado digital:** certificado público X.509 y clave privada. El usuario selecciona los archivos desde el equipo; el backend deberá recibirlos por canal cifrado y entregarlos directamente al proveedor seguro de secretos. Nunca persistir el contenido de la clave en tablas de negocio, logs, trazas ni respuestas API.
3. **Ambiente:** homologación disponible por defecto. Producción aparece bloqueada y requiere un procedimiento separado, credenciales separadas y autorización expresa.
4. **Verificación:** comprobar formato y vigencia del certificado, correspondencia entre certificado y clave, CUIT emisor, asociación WSFEv1, autenticación WSAA y lectura de parámetros/catálogos de WSFEv1.

## Reglas obligatorias de seguridad
- Acceso exclusivo con permiso de administrador y auditoría de cada alta, reemplazo, renovación, prueba y desactivación.
- Separación estricta por instalación y por ambiente; nunca compartir secretos entre empresas ni entre homologación y producción.
- No guardar CUIT, certificados, claves, tokens WSAA ni secretos en Git, archivos de configuración versionados, base de datos de negocio o logs.
- Usar un gestor de secretos/keystore del entorno (por ejemplo, almacén de credenciales del sistema operativo o un vault administrado). La base de datos guarda solo referencias opacas y metadatos no secretos.
- Claves privadas no recuperables desde la interfaz una vez cargadas. Para reemplazarlas, se carga una nueva clave; no se vuelve a mostrar la anterior.
- Validar el archivo y su tamaño/tipo en servidor; no confiar en extensión ni validación del navegador.
- No registrar el contenido de archivos, tokens, firmas ni respuestas SOAP completas.
- Deshabilitar emisión si falta cualquier requisito o si el certificado está vencido, no coincide, no tiene WSFEv1 asociado o la conexión no se pudo verificar.
- Las acciones de guardar configuración y probar conexión no deben emitir comprobantes.
- Producción permanecerá deshabilitada en esta etapa de desarrollo.

## Estados que deberá mostrar la pantalla real
- Sin configurar.
- Datos fiscales incompletos.
- Certificado cargado, pendiente de verificación.
- Certificado válido / próximo a vencer / vencido.
- Servicio WSFEv1 no asociado.
- Conexión de homologación verificada.
- Error de conexión (con mensaje saneado y código de correlación).
- Configuración lista, emisión aún bloqueada hasta habilitación administrativa.

## Implementación backend incorporada en esta rama

- `GET /api/v1/admin/integrations/arca/configuration`: consulta administrativa del estado y metadatos no secretos.
- `PUT /api/v1/admin/integrations/arca/configuration`: guarda datos fiscales y fuerza el estado `PENDIENTE_VERIFICACION`; cualquier cambio reinicia las verificaciones y mantiene la emisión deshabilitada.
- `POST /api/v1/admin/integrations/arca/credentials` (multipart: `certificate`, `privateKey`): valida certificado X.509 vigente, interpreta clave PEM sin contraseña y comprueba que ambas correspondan mediante firma/verificación de un desafío aleatorio. Archivos limitados a 256 KB cada uno.
- La carga guarda certificado y clave en el almacén JCEKS y persiste únicamente referencias opacas y metadatos. La clave privada no vuelve a salir del backend.
- El reemplazo conserva las referencias anteriores; no las elimina por el mero hecho de que el par coincida localmente. Se deben retirar solo después de completar una verificación remota de ARCA.
- La migración `0040_arca_installation_admin_configuration.sql` crea la configuración aislada por base de datos y su auditoría. La tabla no almacena certificados ni claves: solo se prevén referencias opacas.
- `InstallationSecretStore` define el contrato de almacenamiento de secretos.
- `JceksInstallationSecretStore` implementa un almacén local cifrado JCEKS, con archivo fuera del repositorio, contraseña externa de al menos 24 caracteres, escritura atómica, permisos de propietario en sistemas POSIX y referencias SHA-256 que no revelan el nombre del secreto.
- La implementación se activa solo al configurar `INTEGRATIONS_KEYSTORE_PATH`; su contraseña debe inyectarse directamente como `INTEGRATIONS_KEYSTORE_PASSWORD` desde el gestor de secretos del servidor. No completar estos valores en Git ni enviar la contraseña por chat.
- Se agregó una prueba automatizada para persistencia, separación por instalación/ambiente, reemplazo, borrado y referencias inválidas.

**Alcance todavía pendiente:** verificación remota real WSAA/WSFEv1, comparación del CUIT del certificado con el CUIT fiscal, renovación con retiro seguro de versiones anteriores y conexión del bloqueo de emisión al estado de esta nueva configuración. Por eso la interfaz sigue siendo prototipo y no se deben cargar credenciales reales. La capa JCEKS aún requiere ejecución de CI y validación en el sistema operativo de instalación antes de considerarse lista para producción.

## Verificación remota y bloqueo de emisión incorporados

- `POST /api/v1/admin/integrations/arca/verify`: recupera certificado y clave desde el almacén local, comprueba vigencia y CUIT del titular, solicita un ticket WSAA nuevo con el servicio `wsfe` y consulta `FECompUltimoAutorizado` en WSFEv1 para el punto de venta configurado.
- La conexión queda limitada a HTTPS y a los hosts oficiales exactos de homologación (`wsaahomo.afip.gov.ar` y `wswhomo.afip.gov.ar`). No se permite elegir una URL libre ni usar producción.
- Una verificación correcta deja `estado=VERIFICADA` y registra fecha y auditoría, pero mantiene `emision_habilitada=FALSE`.
- `POST /api/v1/admin/integrations/arca/issuance/enable` habilita emisión solo en homologación, tras una acción explícita de un administrador y si certificado, CUIT, clave, WSAA, WSFEv1 y vencimiento están correctos.
- `POST /api/v1/admin/integrations/arca/issuance/disable` vuelve a bloquearla inmediatamente.
- `ArcaFiscalIssuanceService` comprueba nuevamente la habilitación y todas las condiciones antes de reservar un número y antes de enviar un comprobante. Si falta una condición, devuelve conflicto y no contacta a FECAESolicitar.
- La restricción SQL impide habilitar emisión si no están completas las verificaciones, el CUIT no coincide o no existen referencias a las credenciales. Producción sigue excluida por restricción de base de datos.

## Contrato disponible para la pantalla

| Acción de la pantalla | Endpoint | Resultado |
|---|---|---|
| Leer estado y datos | `GET /api/v1/admin/integrations/arca/configuration` | Datos fiscales y estado; nunca devuelve secretos. |
| Guardar datos fiscales | `PUT /api/v1/admin/integrations/arca/configuration` | Guarda datos y reinicia verificaciones. |
| Cargar o reemplazar credenciales | `POST /api/v1/admin/integrations/arca/credentials` | Multipart con `certificate` y `privateKey`; valida el par y guarda en JCEKS. |
| Verificar contra ARCA | `POST /api/v1/admin/integrations/arca/verify` | Comprueba CUIT, certificado, WSAA y WSFEv1. No emite. |
| Habilitar emisión de prueba | `POST /api/v1/admin/integrations/arca/issuance/enable` | Solo si todas las verificaciones están vigentes; requiere acción administrativa explícita. |
| Bloquear emisión | `POST /api/v1/admin/integrations/arca/issuance/disable` | Deshabilita emisión de inmediato. |

Todas las acciones requieren sesión válida y rol administrador. La pantalla no debe enviar claves privadas por ningún endpoint distinto del de carga, ni intentar guardar credenciales en el navegador.

## Renovación segura y conexión de la pantalla

- La carga de un certificado nuevo crea referencias pendientes independientes; no reemplaza ni invalida las credenciales activas.
- La verificación remota utiliza el par pendiente cuando existe. Solo después de validar vigencia, CUIT, WSAA y WSFEv1 se promueve el nuevo par a referencias activas.
- Las referencias activas anteriores se registran en `arca_secretos_pendientes_limpieza`. La limpieza se ejecuta después del commit; si falla, el registro permanece con contador de intentos y puede reintentarse desde la pantalla.
- Si falla la verificación del candidato, las credenciales activas se conservan. El administrador puede volver a verificar o descartar el candidato; al descartarlo, sus referencias pasan por la misma cola de limpieza.
- La promoción deshabilita la emisión. El administrador debe volver a habilitar expresamente la emisión de prueba luego de revisar el estado.
- La pantalla existente conserva su estructura de cuatro pasos. Ahora usa `arca-setup.js`, inicia sesión mediante `/api/v1/auth/login`, mantiene el token solo en memoria y consume los endpoints administrativos.
- La pantalla permite guardar datos, cargar/reemplazar el par, verificar, descartar una renovación, reintentar limpieza, bloquear emisión y habilitar emisión de homologación con confirmación explícita.
- No se guarda token, contraseña, certificado ni clave privada en localStorage/sessionStorage. La clave privada se transmite únicamente al endpoint multipart autenticado y nunca se devuelve.

## Pendiente externo

- Ejecutar homologación real con certificado de prueba generado por el titular desde ARCA WSASS y asociado al servicio WSFEv1.
- Confirmar el formato exacto del CUIT en el sujeto del certificado real de la instalación; la extracción actual requiere validación con el certificado de homologación.
- Configurar el archivo JCEKS y su contraseña directamente en el servidor de cada instalación, fuera del repositorio.
- La pantalla está conectada al contrato backend, pero todavía debe servirse desde el mismo origen del backend o desde un frontend con proxy/CORS seguro. No hay aún una aplicación frontend general ni se debe publicar este prototipo como pantalla productiva.

## Criterios de aceptación
- Un usuario sin rol administrador no puede consultar ni modificar la configuración.
- No existe endpoint de lectura que devuelva clave privada, certificado sensible o token WSAA.
- Una carga fallida o una prueba de conexión fallida no habilita la emisión.
- La renovación no elimina el certificado anterior hasta validar el nuevo.
- La configuración de homologación nunca puede apuntar a endpoints productivos.
- No se puede habilitar producción desde el asistente de instalación de esta etapa.
- Las pruebas cubren carga inválida, certificado vencido, CUIT no coincidente, clave que no corresponde, servicio WSFEv1 no asociado, timeout de WSAA/WSFEv1, reemplazo y concurrencia de administradores.

## Integración posterior
Cuando se seleccione la tecnología definitiva del frontend, esta maqueta se migrará a componentes de la aplicación y se conectará al backend. No debe tratarse como una pantalla productiva ni usarse para cargar certificados reales.

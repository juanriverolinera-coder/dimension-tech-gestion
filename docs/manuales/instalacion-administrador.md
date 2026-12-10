# Manual de instalación y puesta en marcha para Dimensión Tech

**Versión documental:** 1.0 · 4 de diciembre de 2026  
**Público:** titular del negocio, administrador y personal sin conocimientos informáticos.  
**Aplicación:** Web, Android y servidor central.  
**Estado:** guía de preparación y operación inicial; **no autoriza por sí sola la puesta en producción**.

> **Importante — bloqueo previo a la primera instalación:** el código actual permite administrar sucursales, puestos, empleados, cuentas operativas y terminales una vez iniciada una sesión administrativa. Sin embargo, no incluye una pantalla ni un procedimiento de bootstrap de un solo uso para crear el primer administrador principal (ni un segundo administrador desde la interfaz). La creación de cuentas de empleados exige que ya exista un administrador y, además, no permite asignarles un perfil administrador. Por seguridad, este manual no inventa una contraseña inicial ni recomienda insertar usuarios directamente en la base. Antes de que el titular pueda realizar la primera instalación sin ayuda técnica, debe resolverse el procedimiento de alta inicial registrado en [issue #45](https://github.com/juanriverolinera-coder/dimension-tech-gestion/issues/45).

## 1. Qué se va a instalar

Dimensión Tech funciona como un sistema central:

- **Servidor:** guarda la base de datos, ejecuta las reglas y administra los archivos.
- **Aplicación Web:** se abre desde Chrome, Edge o Firefox en las notebooks.
- **Aplicación Android:** se instala en los teléfonos/tablets habilitados.
- **Conexión:** Web y Android se conectan al mismo servidor mediante HTTPS. Ningún puesto se conecta directamente a PostgreSQL.

La información se comparte entre recepción, taller, caja, inventario y administración. Cada persona debe usar su propia cuenta. No compartir usuarios ni contraseñas.

### Puestos de trabajo contemplados

| Puesto | Equipo previsto | Uso principal |
|---|---|---|
| Recepción | Notebook y, si se autoriza, Android | Clientes, equipos, ingreso, órdenes y consulta |
| Caja y ventas | Notebook y, si se autoriza, Android | Ventas, cobros, caja y devoluciones permitidas |
| Taller técnico | Notebook o Android | Cola de trabajo, intervenciones, repuestos y controles |
| Inventario y compras | Notebook o Android | Existencias, ubicaciones, reservas, compras y recepciones |
| Tesorería | Notebook o Android | Funciones autorizadas de tesorería |
| Administración | Notebook | Sucursales, empleados, puestos, dispositivos, informes e integraciones |

El nombre del puesto identifica la tarea, pero **no concede permisos por sí mismo**. Los permisos efectivos pertenecen al perfil asociado al puesto laboral y los valida el servidor.

## 2. Antes de comenzar

El titular debe tener definidos estos datos. No los publique en GitHub, chats ni documentos compartidos:

- Nombre fiscal/comercial que corresponda a la organización.
- Domicilio y datos de la sucursal.
- Dominio o dirección HTTPS que se utilizará para abrir el sistema.
- Lista de empleados, correo individual, legajo y puesto.
- Persona responsable de custodiar credenciales y aprobar accesos.
- Responsable de copias de seguridad y recuperación.
- Lista de notebooks y teléfonos autorizados.

El responsable técnico debe entregar al titular una hoja de instalación con el dominio definitivo, fecha de instalación, versión desplegada, responsable técnico y canal de soporte. Nunca debe incluir contraseñas, tokens, certificados privados ni claves de recuperación.

### Qué no debe hacer el personal

- No instalar programas descargados de enlaces enviados por desconocidos.
- No aceptar certificados de seguridad vencidos o advertencias del navegador.
- No compartir contraseñas ni códigos temporales.
- No cambiar la sucursal o el puesto de otra persona.
- No realizar operaciones de caja, tesorería o inventario cuando la pantalla indique que no hay conexión.
- No usar la demostración como si fueran datos reales.

## 3. Instalación del servidor (responsable técnico)

Esta parte se ejecuta una sola vez por instalación y requiere una persona técnica. El administrador del negocio no debe copiar comandos ni modificar archivos del servidor por su cuenta.

### 3.1 Infraestructura recomendada

La guía técnica existente recomienda una VM Ubuntu Server LTS dedicada con:

- PostgreSQL 16, accesible solo desde el propio servidor.
- Backend Java 21 / Spring Boot, escuchando solo en loopback.
- Nginx sirviendo la Web y enviando las solicitudes `/api/` al backend.
- HTTPS válido en el puerto 443.
- Directorios persistentes protegidos para archivos adjuntos y almacén de secretos.
- Backups cifrados fuera de la VM y restauración comprobada.

No se deben publicar los puertos PostgreSQL 5432 ni backend 8080 en la red ni en Internet. El único acceso normal de los puestos es HTTPS.

### 3.2 Preparación de la base de datos

El técnico debe:

1. Crear una base y un usuario exclusivos de la instalación.
2. Aplicar **todas** las migraciones `db/migrations/0001–0075`, en orden, sobre una base vacía.
3. Ejecutar las pruebas de esquema PostgreSQL y la suite de backend.
4. Preparar los registros maestros que la interfaz necesita: organización del negocio, áreas, perfiles de permisos, permisos y puestos operativos.
5. **Bloqueo actual:** el repositorio no incluye una carga inicial versionada de esos catálogos ni pantallas para crear la organización, las áreas o los perfiles de permisos. El responsable técnico debe entregar ese proceso y probarlo desde una base vacía antes de que el titular continúe. No pedir al administrador no técnico que ejecute SQL ni invente perfiles.
6. Verificar que no se hayan utilizado credenciales de CI ni datos ficticios de demostración.
6. Guardar el número de última migración aplicado y la versión del código.

No detenerse en migraciones antiguas como 0067: la secuencia actual llega a 0075.

### 3.3 Configuración del backend y la Web

El técnico configura los secretos mediante el entorno seguro del servidor, nunca en archivos públicos del repositorio. Debe verificar:

- Conexión PostgreSQL local.
- Servicio backend activo.
- Nginx sirviendo la aplicación.
- HTTPS con certificado válido y renovación programada.
- `/api/v1/health` y `/api/v1/health/ready` respondiendo correctamente.
- Actuator no expuesto públicamente.
- Integraciones ARCA y Mercado Pago Point deshabilitadas inicialmente.
- Directorios de archivos y keystore con permisos mínimos.

La configuración exacta está en [Instalación técnica de VM Linux](../deployment/vm-linux-installation.md) y [Plantillas de despliegue](../../deploy/README.md). Esos documentos son para personal técnico, no para el operador del local.

### 3.4 Condiciones antes de entregar el acceso

No entregar el sistema al personal hasta que el responsable técnico confirme por escrito:

- HTTPS válido desde una notebook de la red del local.
- Base de datos migrada desde cero.
- Backend y Web disponibles después de reiniciar la VM.
- Backup y restauración probados.
- Usuario administrador inicial creado mediante el mecanismo seguro aprobado.
- Cuentas de prueba por puesto y permisos revisados.
- Operaciones reales todavía deshabilitadas hasta la aceptación del titular.

## 4. Primer administrador y administradores de respaldo

### 4.1 Primer administrador principal

El primer administrador debe ser creado mediante un procedimiento de bootstrap de instalación protegido, de un solo uso y auditado. Ese mecanismo debe:

- Funcionar solamente cuando todavía no existe ningún administrador.
- Recibir la credencial inicial por un canal seguro del servidor.
- No tener una contraseña predeterminada.
- No imprimir la contraseña en logs ni guardarla en Git.
- Impedir que el proceso se ejecute otra vez una vez creado el administrador.
- Obligar a cambiar la credencial inicial al primer ingreso.
- Dejar evidencia de la creación sin registrar el secreto.

**Estado actual:** este mecanismo no está disponible en la versión inspeccionada. No existe un botón “Crear primer administrador” en la Web ni una ruta pública segura para hacerlo. El alta de usuarios del panel exige que el solicitante ya sea administrador. El técnico debe cerrar este punto antes de la instalación definitiva; no se debe improvisar una inserción SQL.

### 4.2 Administrador secundario

Una vez implementado el bootstrap, el administrador principal debe poder crear o solicitar la provisión segura de una segunda cuenta administrativa individual. La cuenta secundaria no debe compartir correo ni contraseña con la principal. Debe probarse que ambas cuentas tienen acceso administrativo y que una cuenta operativa no puede ejecutar funciones reservadas a administración.

**Estado actual:** el panel de empleados crea cuentas operativas y rechaza perfiles de administrador. Por eso, el segundo administrador tampoco se puede crear desde ese formulario. Este punto está incluido en el bloqueo de [issue #45](https://github.com/juanriverolinera-coder/dimension-tech-gestion/issues/45).

## 5. Primer ingreso a la Web

Una vez que el responsable técnico entregue la dirección HTTPS y la cuenta individual:

1. Encender la notebook y conectarla a la red autorizada.
2. Abrir Google Chrome o Microsoft Edge.
3. Escribir en la barra de direcciones la dirección HTTPS entregada por el técnico. No usar direcciones IP o enlaces de pruebas.
4. Comprobar que el navegador muestre el candado de conexión segura.
5. Ingresar el correo y la contraseña individual.
6. Si se trata de una credencial temporal, el sistema solicitará cambiarla antes de continuar.
7. Elegir una contraseña nueva de al menos 12 caracteres, con mayúscula, minúscula y número. No reutilizar la contraseña de correo.
8. Confirmar que la pantalla inicial corresponda al puesto y sucursal asignados.

Si aparece “cuenta bloqueada”, “credencial temporal vencida”, “sin permisos” o una pantalla vacía, no intentar crear otra cuenta. Avisar al administrador para que revise el acceso.

### 5.1 Guardar el acceso como favorito

En Chrome o Edge:

1. Con el sistema abierto, pulsar la estrella de la barra de direcciones.
2. En nombre, escribir `Dimensión Tech – Sistema`.
3. Guardar en la barra de favoritos.
4. Cerrar el navegador y volver a abrir el favorito para comprobarlo.

No guardar la contraseña en una notebook compartida. Bloquear la pantalla al alejarse y cerrar sesión al terminar el turno.

## 6. Configurar sucursal, puestos y empleados

Estas operaciones se realizan desde la Web, con una cuenta administrativa ya habilitada.

### 6.1 Abrir Administración

1. Ingresar con la cuenta administrativa.
2. Abrir el módulo **Administración del negocio**.
3. Se muestran las pestañas: **Sucursales, Empleados, Dispositivos, Puestos, Informes e Integraciones**.
4. Antes de dar altas, verificar que el registro de la organización del negocio ya exista. La pantalla permite elegir una organización al crear una sucursal, pero no crea la organización inicial.
5. En **Puestos**, verificar que estén cargadas las áreas y los perfiles de permisos. El panel permite crear un puesto usando esos catálogos, pero no permite crear áreas, perfiles ni permisos. Si las listas aparecen vacías, detener la configuración y pedir al responsable técnico que complete la carga inicial.

![Referencia visual de Administración](./imagenes/administracion-general.svg)

### 6.2 Crear y habilitar la sucursal

1. Entrar en **Sucursales**.
2. En “Crear sucursal”, elegir la organización correcta.
3. Escribir un código corto, por ejemplo el código interno acordado por el negocio.
4. Escribir el nombre de la sucursal.
5. Completar dirección, localidad y provincia.
6. Pulsar **Crear sucursal**.
7. La sucursal queda inicialmente **SUSPENDIDA**.
8. Revisar el nombre y la dirección en la lista.
9. Pulsar **Habilitar** únicamente cuando los datos sean correctos.

No crear sucursales duplicadas para representar puestos. Recepción, taller y caja son puestos dentro de la sucursal, no sucursales separadas.

### 6.3 Revisar los puestos y perfiles de permisos

1. Abrir **Puestos**.
2. Revisar las áreas y perfiles disponibles.
3. Confirmar que exista un puesto adecuado para cada función: Recepción, Taller técnico, Inventario y compras, Caja y ventas y Tesorería. Si no aparecen áreas o perfiles para seleccionarlos, no se puede completar esta pantalla: la carga inicial de catálogos es un pendiente técnico registrado en [issue #45](https://github.com/juanriverolinera-coder/dimension-tech-gestion/issues/45).
4. Al crear un puesto, seleccionar el área y el perfil de permisos correspondiente, escribir un nombre claro y guardar.
5. No asignar un perfil por semejanza de nombre: verificar los permisos reales que incluye.
6. No conceder permisos de administración a personal operativo.

Los permisos se derivan del perfil asociado al puesto. Cambiar el texto del nombre del puesto no cambia los permisos.

![Referencia visual de puestos](./imagenes/administracion-puestos.svg)

### 6.4 Dar de alta a cada empleado

1. Abrir **Empleados**.
2. En “Alta de empleado y acceso”, escribir nombre y apellido.
3. Ingresar el DNI correcto.
4. Asignar un legajo único.
5. Ingresar un correo individual al que tenga acceso esa persona.
6. Completar teléfono y fecha de ingreso si corresponde.
7. Elegir la sucursal activa.
8. Elegir el puesto laboral correcto.
9. Pulsar **Crear empleado y acceso**.
10. Verificar que aparezca el nombre, legajo, sucursal y puesto en “Equipo de trabajo”.

El formulario crea el legajo y la cuenta de acceso. Si falla la creación del acceso después de crear el legajo, **no volver a crear el empleado**. Buscar el legajo ya creado y completar el acceso desde la fila correspondiente.

### 6.5 Entregar la credencial temporal

Al crear el acceso, la pantalla muestra una credencial temporal una sola vez:

1. Comprobar que el correo mostrado corresponda al empleado.
2. Copiar la credencial temporal.
3. Entregarla personalmente o por un canal privado y seguro.
4. No enviarla a grupos de WhatsApp ni dejarla en una hoja visible.
5. Indicar que debe ingresar y cambiarla antes de operar.
6. Recordar que la credencial temporal vence a las 24 horas.

Si se pierde o vence, Administración debe usar **Restablecer clave** en la fila del empleado y entregar la nueva credencial temporal. El sistema revoca las sesiones anteriores.

### 6.6 Cambiar de sucursal, puesto o dar de baja

- **Transferir:** elegir la nueva sucursal en la fila del empleado y pulsar Transferir. Las sesiones anteriores se revocan.
- **Cambiar puesto:** elegir el nuevo puesto y pulsar Cambiar puesto. La persona debe volver a ingresar; los permisos se actualizan según el nuevo puesto.
- **Dar de baja:** pulsar Dar de baja solo cuando corresponda. Se revocan sus accesos y sesiones; se conserva el historial.

Cada empleado operativo tiene una sola sucursal y un único puesto laboral vigentes. No prestar la cuenta a otro empleado para cubrir un turno.

## 7. Configurar las notebooks de recepción, caja y taller

La aplicación Web no requiere instalar un programa especial en la notebook: se utiliza desde un navegador actualizado y una conexión HTTPS.

### 7.1 Configuración común

En cada notebook:

1. Conectar a la red Wi-Fi o cableada autorizada por el responsable.
2. Abrir Chrome o Edge y comprobar que esté actualizado.
3. Abrir el favorito **Dimensión Tech – Sistema**.
4. Iniciar sesión con el correo individual del empleado.
5. En el primer ingreso de esa notebook, escribir el código de vinculación que Administración generó para esa sucursal y puesto. La pantalla Web muestra el campo **Código de vinculación del equipo (solo empleados)**.
6. Confirmar que la pantalla y las opciones coincidan con el puesto.
7. No guardar contraseñas en perfiles de navegador compartidos.
8. Configurar bloqueo automático de pantalla con contraseña/PIN de Windows.
9. Mantener Windows, navegador y antivirus actualizados.
10. No instalar extensiones de navegador desconocidas.

![Notebook con acceso al sistema](./imagenes/notebook-acceso.svg)

### 7.1.1 Preparación detallada de Windows 11

Estos pasos se realizan una vez por notebook. Si el equipo pertenece a una empresa de soporte informático, debe respetarse su política de administración.

**Conectar a la red del local**

1. En la esquina inferior derecha de Windows, pulsar el símbolo de red (Wi-Fi o Ethernet).
2. Si se utiliza Wi-Fi, seleccionar la red privada indicada por el responsable del local.
3. Pulsar **Conectar** e ingresar la contraseña de esa red.
4. Comprobar que Windows indique **Conectado**.
5. No utilizar redes Wi-Fi públicas para trabajar con información de clientes o caja.

**Crear o comprobar el usuario de Windows**

1. Abrir **Inicio > Configuración > Cuentas**.
2. Entrar en **Otros usuarios**.
3. Si la notebook se comparte entre varias personas, solicitar al responsable técnico una cuenta de Windows individual para cada operador. No compartir una misma cuenta de Windows entre turnos.
4. Cuando el equipo no esté administrado por una organización, el técnico puede elegir **Agregar cuenta > No tengo la información de inicio de sesión de esta persona > Agregar un usuario sin cuenta Microsoft**.
5. La cuenta diaria del empleado debe ser de usuario estándar, no de administrador de Windows.
6. El técnico conserva por separado la cuenta de administración del equipo.

**Configurar un PIN y bloqueo de pantalla**

1. Abrir **Inicio > Configuración > Cuentas > Opciones de inicio de sesión**.
2. Desplegar **PIN (Windows Hello)** y pulsar **Configurar** o **Agregar**.
3. Seguir las indicaciones de Windows para establecer un PIN personal. No usar el DNI, fecha de nacimiento ni el mismo PIN de otra persona.
4. Ir a **Inicio > Configuración > Sistema > Energía y batería > Pantalla y suspensión**.
5. Como punto de partida, configurar que la pantalla se apague después de 5 minutos de inactividad y que el equipo entre en suspensión después de 15 minutos, ajustándolo a la política del local.
6. Volver a **Cuentas > Opciones de inicio de sesión** y configurar que Windows solicite iniciar sesión nuevamente al volver de la ausencia o suspensión.

**Actualizar el navegador**

- En Chrome: abrir el menú de tres puntos > **Ayuda > Información de Google Chrome**. Esperar la comprobación de actualizaciones y reiniciar si lo solicita.
- En Edge: abrir el menú de tres puntos > **Ayuda y comentarios > Acerca de Microsoft Edge**. Esperar la comprobación y reiniciar si lo solicita.
- No instalar extensiones ni programas sugeridos por páginas desconocidas.

**Crear el favorito del sistema**

1. Abrir Chrome o Edge.
2. Escribir la dirección HTTPS exacta entregada por el responsable técnico.
3. Verificar el candado de seguridad.
4. Pulsar **Ctrl + D**.
5. En el nombre escribir `Dimensión Tech – Sistema` y guardar en la barra de favoritos.
6. Cerrar la pestaña y abrir el favorito para comprobar que funciona.

**Impresora (si el puesto necesita imprimir)**

1. Encender la impresora y conectarla por USB o a la misma red autorizada, según las instrucciones del fabricante.
2. Abrir **Inicio > Configuración > Bluetooth y dispositivos > Impresoras y escáneres**.
3. Pulsar **Agregar dispositivo** y seleccionar la impresora correcta.
4. Si Windows no la encuentra, no descargar controladores desde sitios de terceros: solicitar al soporte el controlador oficial del fabricante.
5. Imprimir una página de prueba antes de iniciar la atención. No usar una venta real para probar la impresora.

No desactivar Microsoft Defender, el firewall ni las actualizaciones de Windows para intentar solucionar problemas de conexión.

### 7.2 Notebook de Recepción

La cuenta debe estar asignada al puesto **Recepción** y a la sucursal correspondiente.

Al ingresar, comprobar que puede realizar las tareas autorizadas de atención: localizar o registrar clientes, identificar equipos, registrar la recepción y consultar órdenes. No debe usar la cuenta de caja ni la de un técnico.

Prueba de aceptación: con un cliente de prueba autorizado, consultar o iniciar una recepción de prueba y comprobar que la orden quede asociada a la sucursal correcta. No utilizar datos personales reales para pruebas.

### 7.3 Notebook de Caja y ventas

La cuenta debe estar asignada al puesto **Caja y ventas** y a la sucursal correspondiente.

Al ingresar, comprobar que aparecen únicamente las funciones autorizadas de ventas y caja. La caja debe estar configurada previamente por administración técnica/operativa para la sucursal. Abrir una sesión de caja solo cuando el responsable del negocio haya aprobado la prueba y exista un procedimiento de arqueo.

No registrar cobros de prueba como dinero real. No confirmar pagos externos en una instalación de prueba.

### 7.4 Notebook de Taller técnico

La cuenta debe estar asignada al puesto **Taller técnico** y a la sucursal correspondiente.

Al ingresar, comprobar que se ve la cola de órdenes autorizadas, las intervenciones y las funciones de repuestos que correspondan. El técnico debe confirmar el uso real de un repuesto; una reserva no significa que el repuesto haya sido consumido.

Si una pieza retirada no se usa y está en buen estado, debe devolverse al stock según el flujo correspondiente. Si es defectuosa, debe ir a cuarentena y no quedar disponible para uso.

### 7.5 Vincular la notebook Web como terminal

Las notebooks de empleados **también se registran en Administración > Dispositivos**. El mismo mecanismo de vinculación se utiliza para Web y Android.

1. Antes del primer acceso, el administrador abre **Administración del negocio > Dispositivos**.
2. En “Vincular una terminal”, selecciona la sucursal y el puesto físico de esa notebook (por ejemplo, Recepción).
3. Deja la vigencia prevista y pulsa **Generar código**.
4. Entrega el código únicamente a la persona que va a configurar esa notebook.
5. En la pantalla Web de inicio de sesión, el empleado ingresa correo, contraseña y el valor en **Código de vinculación del equipo (solo empleados)**.
6. El primer acceso registra el navegador como terminal de esa sucursal. Los demás empleados activos de la misma sucursal pueden ingresar con correo y contraseña. El campo del código se oculta al reconocer la terminal.
7. Si se cambia de navegador/perfil, se borra el almacenamiento del navegador o se reemplaza la notebook, puede generarse una nueva identidad de dispositivo y será necesario pedir otro código.
8. Si una persona usa una notebook y un teléfono Android, se genera **un código distinto para cada equipo**. Cada código se consume una sola vez.

El código sirve para la sucursal seleccionada. El puesto físico identifica dónde está la terminal y los permisos los determina el puesto laboral de cada empleado. Administración puede corregir la ubicación o reasignar la sucursal desde Dispositivos.

## 8. Instalar y vincular la aplicación Android

### 8.1 Estado de distribución

La aplicación Android requiere **Android 8.0 o posterior** (API 26) y conexión a Internet para operar contra el servidor central. La configuración inspeccionada todavía no incluye una firma de distribución `release`, y el repositorio no contiene el wrapper Gradle `gradlew`. Por ello, **no hay que distribuir el APK debug como aplicación operativa ni instalar un archivo obtenido de una fuente no verificada**.

Antes de entregar los teléfonos, el responsable técnico debe configurar la firma release fuera del repositorio, generar el APK firmado, comprobar su firma, instalarlo en los modelos autorizados y probar la actualización desde una versión anterior. Esta tarea está registrada en [issue #45](https://github.com/juanriverolinera-coder/dimension-tech-gestion/issues/45).

Una vez que el titular reciba el enlace oficial de distribución:

1. Comprobar que el enlace provenga del responsable técnico y use HTTPS.
2. Descargar el APK únicamente desde esa ubicación.
3. Si Android bloquea la instalación, pulsar **Configuración** desde el aviso y habilitar **Permitir desde esta fuente** únicamente para el navegador o administrador de archivos que se utilizó para descargar el APK. Volver a la instalación.
4. Pulsar **Instalar** y esperar a que Android confirme que la aplicación quedó instalada.
5. Después de instalar, volver a **Ajustes > Aplicaciones > Acceso especial de aplicaciones > Instalar aplicaciones desconocidas**, elegir el navegador/administrador de archivos utilizado y desactivar **Permitir desde esta fuente**. Los nombres pueden variar según el fabricante.
6. Abrir **Dimensión Tech**.
7. Para futuras actualizaciones, usar siempre el enlace oficial y el paquete firmado por la misma clave de distribución. No desinstalar la aplicación ni aceptar un APK con firma diferente sin consultar al soporte.
8. No instalar APK recibidos por mensajería ni archivos renombrados.

Android 8 o superior administra el permiso de instalación por aplicación de origen (por ejemplo, el navegador utilizado para descargar el archivo). Consultar la [guía oficial de distribución de Android](https://developer.android.com/studio/publish).

### 8.2 Generar un código de vinculación

Antes del primer ingreso Android, el administrador debe:

1. Abrir Administración del negocio en la Web.
2. Entrar en **Dispositivos**.
3. En “Vincular una terminal”, elegir la sucursal.
4. Elegir el puesto físico: Recepción, Taller técnico, Inventario y compras, Caja y ventas o Tesorería.
5. Dejar la vigencia prevista o seleccionar entre 5 y 120 minutos.
6. Pulsar **Generar código**.
7. Entregar el código al responsable del equipo. El código tiene vencimiento y se utiliza una sola vez. Generar uno por cada notebook o teléfono que se vincule.

![Referencia visual de vinculación Android](./imagenes/vinculacion-android.svg)

### 8.3 Primer ingreso Android

1. Abrir la aplicación.
2. Escribir el correo individual del empleado.
3. Escribir su contraseña temporal.
4. Ingresar el código de vinculación entregado por Administración.
5. Pulsar Ingresar.
6. Si se solicita cambiar la contraseña, completar el cambio con una contraseña de al menos 12 caracteres, incluyendo mayúscula, minúscula y número.
7. Comprobar que la aplicación muestre la sucursal y el puesto laboral del empleado.
8. Cerrar sesión y comprobar que el campo del código se oculta automáticamente al volver al formulario. Otro empleado activo de la misma sucursal puede iniciar sesión con su correo y contraseña.

La terminal Android queda autorizada para una sucursal. **Vincular otro dispositivo** permite mostrar el campo del código cuando hace falta. Los códigos son de un solo uso. Para reasignar un equipo, Administración debe hacerlo desde la pestaña Dispositivos; las sesiones anteriores se revocan.

### 8.4 Uso sin conexión

Android puede mostrar información previamente consultada y vigente durante un período limitado. Esa información es de solo lectura. No se deben confirmar sin conexión ventas, caja, pagos, tesorería, conciliaciones ni movimientos definitivos de stock. Los borradores de recepción deben revisarse y confirmarse manualmente cuando vuelva la conexión.

Si la aplicación muestra datos desactualizados, esperar a recuperar Internet y actualizar antes de tomar decisiones.

## 9. Seguridad diaria y cierre de turno

- Cada persona inicia sesión con su propia cuenta.
- Bloquear la notebook al levantarse.
- No dejar la pantalla abierta con datos de clientes.
- Cerrar sesión al terminar el turno o al cambiar de operador.
- No compartir códigos de vinculación ni credenciales temporales.
- Avisar inmediatamente si se pierde un teléfono o notebook.
- Administración debe revocar dispositivos perdidos desde **Dispositivos** y revisar la actividad.
- La sesión se cierra por inactividad después de 60 minutos y tiene un límite máximo de 12 horas.
- Las operaciones confirmadas no se corrigen borrando registros: se usan las operaciones de reversa/compensación previstas por el sistema.

## 10. Integraciones: no habilitar por adelantado

### ARCA

La integración fiscal tiene configuración administrativa y ambiente de homologación. El titular debe aportar los certificados y datos fiscales por un canal seguro. No enviar certificado privado, clave privada ni credenciales por correo o chat. La emisión productiva no debe habilitarse hasta completar homologación, pruebas y autorización del titular.

### Mercado Pago Point

La integración Point requiere cuenta, credenciales, webhook y terminal compatibles. La implementación de sandbox no demuestra que la terminal real esté homologada. Mantenerla deshabilitada hasta completar pruebas con el proveedor y autorización expresa.

## 11. Copias de seguridad y recuperación

El responsable técnico debe configurar:

- Backup cifrado diario de PostgreSQL.
- Copia separada de archivos adjuntos.
- Resguardo cifrado del keystore y sus claves de recuperación.
- Copia fuera de la VM y con acceso restringido.
- Prueba periódica de restauración completa.
- Registro de fecha, versión del sistema y resultado de cada restauración.

El administrador del local debe saber a quién llamar ante una caída. No debe restaurar una base ni copiar carpetas manualmente.

## 12. Prueba de aceptación antes de abrir el local

Marcar cada punto únicamente después de probarlo en un entorno de staging o con datos de prueba controlados:

- [ ] El dominio HTTPS abre correctamente desde todas las notebooks.
- [ ] El administrador principal y el secundario ingresan con cuentas individuales.
- [ ] Recepción ve las funciones que le corresponden y no las de tesorería.
- [ ] Caja ve las funciones autorizadas y no puede administrar bancos.
- [ ] Taller ve las órdenes y repuestos de su sucursal.
- [ ] Un empleado no puede cambiar de sucursal por su cuenta.
- [ ] Un empleado de una sucursal no puede consultar ni modificar datos de otra.
- [ ] Las terminales Android quedan vinculadas a la sucursal y puesto correctos.
- [ ] Las operaciones sin conexión quedan en modo consulta y no confirman dinero ni stock.
- [ ] Backup y restauración fueron probados.
- [ ] El titular revisó los procesos y firmó la aceptación.
- [ ] ARCA y Point permanecen deshabilitados hasta su homologación/autorización.

## 13. Resolución de problemas frecuentes

| Qué aparece | Qué hacer |
|---|---|
| No abre la dirección del sistema | Comprobar Internet y la dirección HTTPS. Si continúa, avisar al soporte; no aceptar advertencias del certificado. |
| Correo o contraseña incorrectos | Revisar el correo escrito. No probar repetidamente; los intentos fallidos pueden bloquear temporalmente la cuenta. |
| Credencial temporal vencida | Pedir a Administración que restablezca la clave. |
| No aparecen opciones del puesto | Pedir que revisen el puesto laboral y su perfil de permisos. No usar la cuenta de otra persona. |
| Código Android vencido | Pedir un código nuevo desde Administración > Dispositivos. |
| Android muestra otra sucursal/puesto | No operar. Avisar a Administración para revisar la asignación y revocar/reasignar la terminal. |
| No hay Internet | Usar solo las consultas de lectura que la aplicación permita y esperar la conexión para operaciones definitivas. |
| Se perdió un teléfono | Avisar de inmediato para revocar el dispositivo y las sesiones. |

## 14. Documentos de referencia utilizados

Este manual se elaboró contrastando la documentación existente en el repositorio:

- [Instalación técnica de VM Linux](../deployment/vm-linux-installation.md): topología, versiones, PostgreSQL, backend, Nginx, Android y backups.
- [Plantillas de despliegue](../../deploy/README.md): systemd, Nginx, firewall y configuración Android.
- [Panel de administración](../panel-administracion.md): indicadores, inventario, sugerencias y permisos.
- [Manual Android](../../android/README.md): autenticación, contexto laboral, vinculación de terminales y modo offline.
- [Manual de recepción](../recepcion-ingreso.md) y [documentación de inventario](../inventarios.md): reglas operativas.
- [Cierre técnico y habilitación productiva](../plan/cierre-tecnico-y-habilitacion-produccion.md): diferencia entre CI aprobado y aceptación/despliegue productivo.

### Imágenes incluidas

Las imágenes de esta versión son **esquemas visuales de referencia basados en los nombres y controles reales del código**, no capturas tomadas de una instalación en funcionamiento. Se identifican como esquemas para evitar confundirlas con evidencia de aceptación. Una vez desplegado staging, deben reemplazarse o complementarse con capturas reales anonimizadas de la Web y Android.

## 15. Estado de cierre

El código de Stage 4 está integrado en `main` y las validaciones automatizadas documentadas fueron aprobadas. Eso no acredita una instalación productiva en el local.

Permanecen como condiciones de cierre: bootstrap seguro de administradores, firma y distribución Android release, instalación de VM con TLS, backup/restauración probados, aceptación funcional por puesto y capturas reales anonimizadas. El seguimiento se centraliza en [issue #45](https://github.com/juanriverolinera-coder/dimension-tech-gestion/issues/45).

**No abrir el sistema a operación real hasta cerrar esos puntos y obtener la aceptación expresa del titular.**

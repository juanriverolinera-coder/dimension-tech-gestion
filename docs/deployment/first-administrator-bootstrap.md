# Alta inicial del administrador de Dimensión Tech

Esta operación se realiza una sola vez, después de instalar PostgreSQL y aplicar todas las migraciones, incluida `0076_initial_administration_catalog.sql`.

## Antes de iniciar

El responsable de instalación debe:

1. Cargar en el entorno protegido del backend un secreto aleatorio de al menos 32 caracteres mediante `DIMENSION_TECH_BOOTSTRAP_TOKEN`.
2. Publicar temporalmente el backend solo a través de HTTPS.
3. Tener confirmados el correo del administrador y la razón social legal del titular. No inventar datos fiscales ni documentos personales.
4. Elegir una contraseña de 12 a 128 caracteres con mayúscula, minúscula y número.

Si la variable no está configurada, la puesta en marcha permanece deshabilitada.

## Datos que solicita el alta

- Nombre y apellido del administrador principal.
- Correo que utilizará para ingresar.
- Contraseña elegida por el administrador.
- Razón social legal del titular.
- Nombre comercial (por defecto: Dimensión Tech).
- Sucursal inicial: código CASEROS, nombre Dimensión Tech - Caseros, localidad Caseros, provincia Buenos Aires.
- Domicilio del local (opcional hasta que se confirme el dato).

La cuenta inicial es una cuenta administrativa independiente de un puesto operativo. No requiere inventar DNI ni asignarle una sucursal como si fuera empleado. La sucursal inicial se crea activa y el administrador puede administrar todas las sucursales.

## Operación de un solo uso

El administrador completa el formulario web en `https://<dominio-configurado>/setup`, con el código de instalación entregado por el responsable de la instalación. La página envía los datos al servicio por HTTPS. La contraseña se guarda únicamente como hash Argon2id; nunca se devuelve. El código no queda guardado en el navegador.

La operación crea en una única transacción la organización, la sucursal, la persona de sistema del administrador, su cuenta, el perfil ADMIN_PRINCIPAL, los vínculos de los perfiles iniciales y un evento de auditoría.

Se utiliza un bloqueo transaccional para impedir dos altas simultáneas y un registro permanente `dimension_tech.installation_bootstrap` para impedir que la operación vuelva a ejecutarse, incluso si luego se revoca la cuenta administrativa. Las llamadas posteriores reciben conflicto y no crean otra cuenta.

Al confirmar la creación, quitar `DIMENSION_TECH_BOOTSTRAP_TOKEN` del entorno del backend y reiniciar el servicio. El administrador puede entonces ingresar desde la página principal con el correo y la contraseña que eligió. La cuenta ya creada continúa funcionando; el procedimiento inicial queda cerrado.

## Catálogos iniciales

La migración crea las áreas de Recepción, Taller técnico, Inventario y compras, Caja y ventas, Tesorería y Administración; perfiles operativos; los dos perfiles administrativos; permisos y puestos iniciales. Tesorería no recibe permisos de operación bancaria: esas operaciones siguen reservadas a ADMIN_PRINCIPAL y ADMIN_SECUNDARIO.

La prueba automatizada `db/tests/0046_initial_administration_catalog.sql` verifica los catálogos, los permisos globales administrativos y que el perfil operativo de Tesorería no reciba permisos.

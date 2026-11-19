# Aplicación Android — Dimensión Tech

Primera base funcional de Etapa 4 con Kotlin, Jetpack Compose y conexión a la API central.

## Incluye

- Inicio de sesión contra `POST /api/v1/auth/login`.
- Consulta de permisos efectivos.
- Cambio obligatorio de contraseña provisional.
- Cierre de sesión.
- Token cifrado con AES-GCM y clave protegida por Android Keystore.
- Navegación inicial filtrada por permisos devueltos por el backend.

## Configuración de API

La URL se configura mediante la propiedad Gradle `dimensionTechApiBaseUrl`. Para el emulador Android, el valor predeterminado es `http://10.0.2.2:8080/`.

Para compilar contra otra instalación, agregar en `~/.gradle/gradle.properties`:

```properties
dimensionTechApiBaseUrl=https://HOST_DEL_BACKEND/
```

No guardar credenciales ni tokens en propiedades Gradle. El permiso de tráfico HTTP sin cifrar está desactivado; el valor HTTP predeterminado solo sirve como referencia local de emulador y requiere habilitación controlada en el manifiesto de desarrollo para pruebas locales.

## Compilar y probar

```bash
gradle :app:testDebugUnitTest :app:assembleDebug
```

La app no se conecta a PostgreSQL y no confirma operaciones comerciales sin autorización del backend.

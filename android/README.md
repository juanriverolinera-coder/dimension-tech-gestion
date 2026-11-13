# Aplicación Android — Dimensión Tech

La arquitectura completa de la etapa 4 está documentada en [Etapa 4 — Arquitectura web y Android](../docs/arquitectura/etapa-4-arquitectura-web-android.md).

## Estado
Arquitectura definida. Proyecto Android ejecutable, implementación funcional y pruebas pendientes. No está habilitado para distribución ni producción.

## Stack aprobado
Kotlin, Jetpack Compose, Material 3, ViewModel/StateFlow, Coroutines, Retrofit/OkHttp, Room, Android Keystore y WorkManager.

## Alcance móvil
Inicio de sesión, órdenes asignadas, recepción, detalle e historial, diagnóstico, tareas técnicas, solicitud de consumo de repuestos, evidencias, checklist de calidad y cierre de sesión.

## Reglas
- Consumir exclusivamente la API central; nunca conectar a PostgreSQL.
- Sesiones y secretos protegidos con Android Keystore.
- Room se limita a caché y borradores autorizados.
- Caja, pagos, bancos, stock definitivo, ventas confirmadas y facturación requieren conexión y confirmación del servidor.
- Resolver conflictos de sincronización explícitamente; no usar última escritura gana en datos financieros o inventario.

## CI
El workflow `.github/workflows/android-ci.yml` instala la plataforma Android SDK 35 y Build Tools 35.0.0 con `sdkmanager`, ejecuta las pruebas unitarias y compila el APK de depuración. La ejecución debe quedar verde antes de aceptar esta base.

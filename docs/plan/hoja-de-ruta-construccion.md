# Hoja de ruta de construcción — Dimensión Tech

Estado del proyecto: diccionario y esquema PostgreSQL draft en evolución. Se implementó una migración de versionado histórico de tarifas y se incorporaron comprobaciones estructurales al CI; todavía falta confirmar el resultado de esa ejecución y completar pruebas funcionales. No existe aún backend ejecutable ni aplicación Android/web.

## Objetivo de calidad

Construir un sistema modular, seguro, auditable y mantenible que cubra taller y comercio. Ningún módulo se considera terminado por tener pantallas o tablas: debe cumplir reglas de negocio, permisos, transacciones, trazabilidad, pruebas automatizadas y pruebas de aceptación.

## Situación actual y faltantes

### A. Base de datos
- Diccionario de 172 tablas de origen; la migración agrega `tarifas_versiones`.
- Migraciones draft 0001–0003 y CI para PostgreSQL 16 desde una base vacía.
- El versionado tarifario ya tiene catálogo estable, vigencias temporales sin superposición, detalle por versión y referencias exactas desde presupuestos.
- Se incorporaron comprobaciones estructurales y fixtures SQL tarifarios; la migración 0004 añade índices de idempotencia/deduplicación para pagos, terminales y webhooks. Falta confirmar ejecución verde del CI y ampliar cobertura a snapshots y transacciones de saldos.
- Falta cerrar cardinalidades, constraints y reglas transaccionales de los módulos de pagos, stock, caja, compras, fiscal y sincronización offline.
- Falta documentar estrategia formal de migraciones y recuperación forward-fix.

### B. Datos maestros y reglas comerciales
- Falta recuperar la planilla original de tarifas para verificar importes, moneda, trabajos y excepciones; no cargar importes estimados.
- Falta probar la selección de versión tarifaria en el instante de emisión y la inmutabilidad de presupuestos autorizados en el backend.
- Las reglas fiscales y laborales requieren validación con contador/asesor competente antes de operar en producción.

### C. Backend y seguridad
- No existe backend implementado.
- Falta API REST documentada, autenticación, RBAC servidor, validación de entradas, idempotencia, auditoría, almacenamiento privado de archivos, gestión de secretos y límites de uso.
- Faltan transacciones y bloqueos para secuencias, stock, caja, pagos, cierres y sincronización offline.
- Falta observabilidad: logs estructurados sin datos sensibles, métricas, trazas, alertas y manejo de errores.

### D. Aplicaciones
- No existe frontend web ni aplicación Android ejecutable.
- Falta definir prototipos navegables y contratos API compartidos.
- Falta implementar flujos de recepción, diagnóstico, presupuesto, autorización, reparación, control de calidad, entrega, inventario, POS, caja, compras, proveedores, RRHH, agenda, comunicaciones y administración.
- Falta estrategia offline Android/web con cola de salida, resolución de conflictos e idempotencia. Caja, pagos, stock confirmado y emisión fiscal no se confirman offline.

### E. Integraciones
- Mercado Pago Point Smart N950: la terminal está vinculada a la cuenta, pero el modo PDV, procesamiento, notificaciones y pruebas de extremo a extremo siguen pendientes. No hay integración productiva ni pagos reales ejecutados por el sistema.
- ARCA: falta homologación, validación contable, manejo de certificados/credenciales y pruebas de comprobantes en entorno de homologación.
- WhatsApp Business Platform: falta validar coexistencia con la app actual, alta de la cuenta/API, plantillas, webhooks y consentimiento.
- Google Calendar y otras integraciones quedan detrás de adaptadores, sin convertir servicios externos en fuente principal de datos.

### F. Calidad y operación
- Falta suite de pruebas unitarias, integración, contrato API, UI/E2E, seguridad, carga y recuperación.
- Falta entorno dev/staging/producción, CI/CD, migraciones controladas, backups cifrados, restauración probada, monitoreo y manuales operativos.
- Falta plan de capacitación, permisos por puesto, aceptación de usuarios y despliegue gradual.

## Orden de trabajo

### Etapa 1 — Cerrar modelo y reglas
1. Confirmar CI verde para migraciones 0001–0003.
2. Añadir pruebas funcionales PostgreSQL de vigencias no superpuestas, cambios inmediatos/futuros, snapshots y rechazo de renglones duplicados.
3. Completar pruebas transaccionales de pagos, caja/tesorería y movimientos de inventario; los índices de idempotencia no sustituyen bloqueos ni validaciones de saldos.
4. Recuperar la planilla de tarifas para importar valores verificados.
5. Congelar contratos de datos y publicar una versión revisada del diccionario.

Criterio de salida: migración reproducible, pruebas críticas verdes y decisiones sin contradicciones.

### Etapa 2 — Contratos de API y backend base
1. Crear backend modular Java/Spring Boot.
2. Definir OpenAPI y DTOs, validaciones y errores consistentes.
3. Implementar autenticación, RBAC, auditoría, configuración y archivos privados.
4. Implementar módulos por dominio con transacciones y pruebas.
5. Añadir idempotencia y outbox/inbox para eventos y webhooks.

Criterio de salida: API desplegable en staging, con pruebas automatizadas y permisos verificados.

### Etapa 3 — Aplicación web y Android
1. Web React/TypeScript para administración, recepción, caja e inventario.
2. Android Kotlin para recepción y tareas técnicas, con almacenamiento local protegido.
3. UI accesible, rápida, responsive, con estados claros y prevención de errores.
4. Sincronización offline limitada a operaciones autorizadas y resolución explícita de conflictos.

Criterio de salida: flujos E2E de cada rol en staging y pruebas en dispositivos reales.

### Etapa 4 — Integraciones
1. Mercado Pago Point N950 primero en entorno de pruebas; nunca iniciar cobros reales sin aprobación explícita.
2. ARCA en homologación y revisión contable.
3. WhatsApp Business Platform y Google Calendar con webhooks, reintentos, consentimiento y monitoreo.

Criterio de salida: conciliación, duplicados, rechazos, timeouts y recuperación probados.

### Etapa 5 — Producción
1. Prueba de aceptación con datos controlados.
2. Capacitación y manuales.
3. Backups y restauración ensayados, monitoreo y soporte.
4. Despliegue gradual, plan de reversión y seguimiento.

Criterio de salida: autorización formal del responsable del negocio tras validar escenarios críticos.

## Insumos que se pedirán cuando sean necesarios

- La planilla original de tarifas para verificar importes y asociarlos a códigos de trabajo.
- Confirmación de criterios comerciales que no puedan inferirse de documentos existentes.
- Aprobación explícita antes de habilitar cobros reales, emitir comprobantes reales o fusionar cambios estructurales a la rama principal.

No se requieren contraseñas, tokens ni códigos de verificación en el chat. Los secretos se configuran directamente en un gestor seguro.

### G. Catálogo de equipos y equivalencias
- Migraciones draft 0005–0006 incorporan 12 marcas de teléfonos, más de 120 modelos seleccionables y fichas iniciales de módulos/placas de carga. El selector de modelos no infiere compatibilidades sin relación explícita.
- Las equivalencias se enlazan al modelo exacto y conservan fuente de proveedor; todas ingresan pendientes de validación técnica.
- Los productos se crean sin stock, costos ni precios. La carga de cantidades requiere depósito inicial y movimientos de apertura; no se inventa una existencia.
- Pendiente ampliar equivalencias por demanda real y confirmar CI PostgreSQL 16 para las migraciones 0005–0006.

### H. Ampliación de equivalencias por catálogos de proveedores
- Migración draft 0007 incorpora agrupaciones de módulos y batería PC50 con referencias a Macrocell, Koyology y Comercial Antártica.
- Se amplía el catálogo a Realme, OPPO, HONOR y Alcatel; cada sugerencia se mantiene no validada hasta revisión técnica.
- Wifix publica modelos de placas de carga y variantes específicas (incluye revisiones de A10s/A20s y distintas versiones para modelos concretos); el próximo lote debe mapear esas variantes como SKU separados, no agruparlas por el nombre comercial general.
- CI pendiente: comprobar migraciones 0001–0007 y pruebas de compatibilidad en PostgreSQL 16.

- Migración draft 0008 separa revisiones físicas M15/M16 para Samsung A10s y M12/M14 para A20s, además de dos variantes publicadas para A52. La ficha genérica A10s se inactiva para evitar una selección incorrecta.

- Migración draft 0009 crea vistas de lectura para el selector de equipos y sugerencias de repuestos, con fuentes y stock disponible agregado. Las vistas son la base de la consulta del módulo de recepción; no reemplazan todavía el endpoint ni la pantalla.
- Pendiente validar migraciones 0001–0009 y las pruebas de consulta de recepción en PostgreSQL 16.

# Hoja de ruta de construcción — Dimensión Tech

Estado del proyecto: definición documental y borrador de base de datos. Todavía no existe backend ejecutable ni aplicación Android/web. La rama de auditoría contiene una propuesta de esquema PostgreSQL y validación estructural automatizada; esto no equivale a una aplicación operativa.

## Objetivo de calidad

Construir un sistema modular, seguro, auditable y mantenible que cubra taller y comercio. Ningún módulo se considera terminado por tener pantallas o tablas: debe cumplir reglas de negocio, permisos, transacciones, trazabilidad, pruebas automatizadas y pruebas de aceptación.

## Situación actual y faltantes

### A. Base de datos
- Hay un diccionario de 172 tablas y un DDL inicial.
- La migración draft se aplica en PostgreSQL 16 desde una base vacía en CI.
- Falta cerrar la normalización y las reglas de negocio que cruzan varias filas/módulos.
- Falta corregir el versionado de tarifas: el índice UNIQUE actual sobre tarifas.codigo impide múltiples versiones; se definió el modelo catálogo + tarifas_versiones + detalles de versión.
- Faltan pruebas funcionales de transacciones, concurrencia, saldos, stock, pagos, caja, permisos e idempotencia.
- Falta decidir y documentar estrategia de migraciones versionadas y rollback/forward-fix.

### B. Datos maestros y reglas comerciales
- Falta recuperar la planilla original de tarifas para verificar importes, moneda, trabajos y excepciones; no cargar importes estimados.
- Falta revisar de extremo a extremo los snapshots de presupuestos, impuestos, costos, tipo de cambio, autorización y garantía.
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

## Orden de trabajo recomendado

### Etapa 1 — Cerrar modelo y reglas (siguiente)
1. Revisar tablas y relaciones reales contra todos los flujos de negocio.
2. Resolver hallazgos de integridad y cardinalidad; versionar tarifas sin duplicar el catálogo.
3. Definir constraints, índices, transacciones y reglas de estados.
4. Construir fixtures sintéticos y pruebas PostgreSQL de escenarios completos.
5. No avanzar a producción ni cargar datos reales en CI.

Criterio de salida: migración reproducible desde cero, pruebas funcionales críticas verdes y documentación de decisiones sin contradicciones.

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

## Próximas decisiones / insumos del usuario

Solo pedir información cuando sea imprescindible:
- La planilla original de tarifas para verificar los importes reales y asociarlos a cada código de trabajo.
- Confirmación de criterios comerciales que no puedan inferirse de documentos existentes.
- Aprobación explícita antes de habilitar cobros reales, emitir comprobantes reales o fusionar cambios estructurales a la rama principal.

No se requieren contraseñas, tokens ni códigos de verificación en el chat. Los secretos se configuran directamente en un gestor seguro cuando llegue el momento.

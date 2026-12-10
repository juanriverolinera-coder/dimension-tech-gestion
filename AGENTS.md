# Instrucciones obligatorias para agentes — Dimensión Tech

## Fuente de verdad
Antes de modificar código, leer íntegramente `docs/plan/contrato-maestro-decisiones-aprobadas.md` (Contrato V3 y revisiones aprobadas), sus referencias R01–R18 y documentos fuente aplicables. Las decisiones explícitas posteriores del propietario prevalecen. No sustituir requisitos por referencias externas ni inventar funciones.

## Rama y alcance
Trabajar en `feature/admin-gerencial-accesos-empleados`, PR #56. No fusionar main, desplegar ni publicar releases sin aceptación integral. Mantener Java 21, PostgreSQL 16, React/TypeScript y Android nativo Kotlin. Proteger secretos y tarifas privadas.

## Cola atómica aprobada el 2026-12-09
- A1.1: ficha de empleados y desbloqueo administrativo 423, limpiando intentos_fallidos y bloqueado_hasta, sin cambiar contraseña ni vinculación. Permisos y auditoría obligatorios.
- A1.2: ficha de dispositivos y revocación/regeneración de vínculo.
- A1.3: ficha de clientes y edición.
- A1.4: ficha de equipos y edición.
Continuar después con A2 y restantes filas del contrato. No confundir esta lista con evidencia de implementación.

## Puertas de aceptación
1. Consultar SHA vigente, contrato, matriz y CI antes de intervenir.
2. Implementar una subtarea real, con pruebas positivas y negativas, incluyendo permisos y persistencia cuando corresponda.
3. Ejecutar pruebas pertinentes y registrar comandos, resultados y archivos afectados. No declarar pruebas ejecutadas sin evidencia.
4. Actualizar matriz y contrato cuando corresponda; commit y push a la rama autorizada. Registrar SHA y enlaces a CI; distinguir implementación, validación automática y prueba física.
5. No avanzar una subtarea como aprobada sin evidencia. No repetir pruebas del mismo SHA sin justificación. Informar bloqueos reales y no inventar resultados.

## Ejecución
La automatización horaria de ChatGPT fue pausada por decisión del propietario el 2026-12-09. No reactivarla sin autorización. La siguiente intervención controlada es A1.1. Estas instrucciones no sustituyen controles ejecutables ni constituyen prueba de cumplimiento.

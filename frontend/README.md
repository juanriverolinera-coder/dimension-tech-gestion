# Aplicación web — Dimensión Tech

La arquitectura completa de la etapa 4 está documentada en [Etapa 4 — Arquitectura web y Android](../docs/arquitectura/etapa-4-arquitectura-web-android.md).

## Estado
Arquitectura definida. Implementación funcional y pruebas pendientes. Esta carpeta no debe considerarse lista para producción.

## Stack aprobado
React + TypeScript + Vite, React Router, TanStack Query, Vitest/Testing Library y Playwright.

## Reglas
- Consumir exclusivamente la API versionada `/api/v1`.
- Nunca conectar directamente a PostgreSQL.
- No guardar tokens de sesión en localStorage.
- El backend es la autoridad para roles, permisos, importes, stock y estados.
- No confirmar caja, pagos, bancos, stock ni facturación sin respuesta confirmada del servidor.
- Aplicar la política offline definida en la arquitectura.

## Estructura objetivo
`src/app`, `src/api`, `src/auth`, `src/components`, `src/features`, `src/layouts`, `src/pages`, `src/styles`, `src/test`, `e2e`.

## Comandos objetivo
Se incorporarán al crear el workspace ejecutable: `npm ci`, `npm run lint`, `npm test`, `npm run build` y `npm run e2e`.

# Contrato maestro de decisiones aprobadas — Dimensión Tech

**Prioridad:** este registro reúne las decisiones aprobadas por el responsable del proyecto. No habilita rediseñar, simplificar ni inventar funciones. Si una referencia comercial contradice una decisión aprobada, prevalece la decisión. Los documentos específicos enlazados son la fuente detallada; esta matriz es el índice de control.

**Estados permitidos:** PENDIENTE, IMPLEMENTADO SIN VALIDAR, VALIDADO AUTOMÁTICAMENTE, VALIDADO EN EQUIPOS REALES. Nunca inferir validación de la mera existencia de una pantalla, migración o prueba compilada.

## 1. Referencias obligatorias

| Código | Fuente aprobada | Alcance |
|---|---|---|
| R01 | [Mapa integral de 16 módulos](../arquitectura/00-mapa-modulos-y-cierre-funcional.md) | Fronteras, datos canónicos, dependencias y operación web/Android |
| R02 | [Propuesta visual B](../ux/sistema-visual-web-propuesta-b.md) y demostración `frontend/src/features/demo/DemoPreview.tsx` | Navegación azul marino, superficies blancas, identidad premium, verde solo para éxito |
| R03 | [Recepción](../recepcion-ingreso.md) | Relato del cliente separado del diagnóstico, fotos, orden, etiqueta solo número, entrega |
| R04 | [Inventarios](../inventarios.md) | Dos inventarios, reservas distintas de consumo, trazabilidad, alertas |
| R05 | [Panel gerencial](../panel-administracion.md) | Rankings, filtros, tendencias, alertas, reposición orientativa |
| R06 | [Diccionario de RRHH, reportes y seguridad](../diccionario/05-agenda-comunicaciones-rrhh-reportes-seguridad.md) | Legajos, historial, asistencia, licencias, auditoría y permisos |
| R07 | [Diccionario de identidad](../diccionario/01-identidad-organizaciones-dispositivos.md) | Usuarios, organizaciones, sucursales y dispositivos |
| R08 | [Diccionario de reparaciones](../diccionario/02-recepcion-reparaciones-garantias.md) | Diagnóstico, presupuestos, reparación, garantía |
| R09 | [Diccionario de inventario](../diccionario/03-productos-inventario-costos.md) | SKU, depósitos, movimientos y costos |
| R10 | [Diccionario de compras y ventas](../diccionario/04-compras-ventas-devoluciones.md) | Transacciones, compras, devoluciones |
| R11 | [Diccionario de caja y fiscal](../diccionario/06-caja-fiscal-integraciones-archivos.md) | Cobros, caja, comprobantes e integraciones |
| R12 | [Diccionario de organización y cuenta corriente](../diccionario/07-organizacion-tarifas-cuenta-corriente.md) | Tarifas, cuentas y sucursales |
| R13 | [Integridad y auditoría](../diccionario/08-auditoria-integridad-relacional.md) | Transacciones, referencias, auditoría |
| R14 | [Política de secretos](../seguridad/politica-privacidad-y-secretos.md) | Sin datos ni claves reales en repositorio |
| R15 | [Primer administrador](../deployment/first-administrator-bootstrap.md) | Alta inicial segura y primer ingreso |
| R16 | [Despliegue](../deployment/vm-linux-installation.md) y `deploy/README.md` | Instalación reproducible y pruebas en servidor |
| R17 | [Verificación de pantallas e impresión](verificacion-pantallas-impresion-administracion.md) | Comprobantes, QR, formatos y personal |
| R18 | [Integraciones](../integraciones/00-indice.md) | ARCA, Point y demás adaptadores condicionados a configuración |

## 2. Matriz de aceptación obligatoria

| Área | Condición verificable | Estado al crear este contrato |
|---|---|---|
| Arquitectura | Web y Android usan solo API central; PostgreSQL canónico; transacciones y permisos efectivos | IMPLEMENTADO SIN VALIDAR integralmente |
| Acceso | Primer administrador, credencial temporal, cambio obligatorio, bloqueo, recuperación, vinculación inicial y reingreso | IMPLEMENTADO SIN VALIDAR integralmente |
| Recepción | Cliente, equipo, falla declarada, inspección, fotos, consentimiento, número único, comprobante | IMPLEMENTADO SIN VALIDAR integralmente |
| Taller | Diagnóstico, presupuesto, autorización, intervención, controles, garantía, entrega, historial | IMPLEMENTADO SIN VALIDAR integralmente |
| Etiqueta de equipo | Solo número de orden, legible, sin datos personales | IMPLEMENTADO SIN VALIDAR impresión física |
| Inventarios | Repuestos y accesorios separados; reserva, retiro, consumo, retorno, cuarentena, auditoría | IMPLEMENTADO SIN VALIDAR integralmente |
| Ubicación QR | Un SKU por contenedor, sucursal + SKU, QR gráfico escaneable, formatos de impresión | PENDIENTE |
| Compras | Solicitudes, aprobación, proveedor, orden, recepción, cuentas por pagar y devoluciones | IMPLEMENTADO SIN VALIDAR integralmente |
| Ventas y caja | Ventas, pagos, anulaciones, devoluciones, cierre y conciliación según permisos | IMPLEMENTADO SIN VALIDAR integralmente |
| Tesorería | Cuentas, movimientos, transferencias, conciliación y permisos administrativos | IMPLEMENTADO SIN VALIDAR integralmente |
| Fiscal e integraciones | ARCA desactivada hasta homologación/configuración; Point sin credenciales reales | IMPLEMENTADO SIN VALIDAR integralmente |
| Panel aprobado | Misma dirección visual de la demo; métricas en cero sin operaciones, no datos ficticios | IMPLEMENTADO SIN VALIDAR integralmente |
| Analítica | Rankings de repuestos consumidos confirmados y ventas netas; más/menos, períodos, sin movimientos | IMPLEMENTADO SIN VALIDAR parcialmente; comparación pendiente |
| Alertas y reposición | Mínimos, disponibilidad neta, sugerencias informativas sin compras automáticas | PENDIENTE validación integral |
| Informes | Consultas por período y sucursal, impresión/exportación, datos históricos correctos | IMPLEMENTADO SIN VALIDAR integralmente |
| Empleados | Ficha completa, contacto, sucursal, puesto, historia, asistencia, vacaciones, licencias y sanciones | PENDIENTE |
| Documentos | Modelos y configuración aprobados, vista previa, impresoras y formatos reales | PENDIENTE validación integral |
| Android | Paridad funcional autorizada, compilación, pruebas, APK instalable y acceso a servidor | PENDIENTE validación integral |
| Instalación | Migraciones completas, frontend, backend, HTTPS, backups, restauración y prueba de punta a punta | PENDIENTE |

## 3. Comparación externa: uso limitado

Odoo (Reparaciones/Inventario), Tango Gestión (operaciones comerciales), aplicaciones de órdenes de servicio y El Monitor son **referencias de procesos y usabilidad**, no fuentes de requisitos nuevos. Los repositorios de GitHub se consultan para patrones técnicos comprobables, solo con licencia compatible y sin incorporar código por similitud visual. Registrar por cada comparación: URL exacta, función comparable, licencia cuando corresponda, decisión aprobada relacionada y conclusión. Si no se verificó la fuente, escribir **NO VERIFICADA**, nunca atribuirle funciones.

## 4. Procedimiento obligatorio para cada cambio

1. Identificar requisito R01–R18 y decisión exacta; si hay ambigüedad, no inventar.
2. Localizar interfaz, servicio, autorización, tabla/migración y aplicación Android involucrados.
3. Corregir sobre integración, preservando pantallas y flujos aprobados.
4. Agregar prueba funcional de casos sin datos (cero), casos normales, permisos y errores; probar datos persistentes.
5. Ejecutar CI frontend y backend, pruebas PostgreSQL desde cero y Android; no aceptar una ejecución cancelada como éxito.
6. Revisar impresión real y lectura QR, credenciales iniciales, migraciones y despliegue en el servidor de ensayo.
7. Actualizar la matriz con archivo/commit, evidencia de prueba y estado. Solo marcar VALIDADO EN EQUIPOS REALES tras comprobarlo físicamente.

**Condición de cierre:** todos los requisitos aprobados deben estar verificados, sin datos simulados en producción, con artefactos reproducibles y manual de instalación. El trabajo pendiente no se oculta ni se convierte en un requisito nuevo.

## 5. Continuidad autónoma — decisión aprobada el 2026-12-07

El propietario aprueba una ejecución autónoma por hora, todos los días, durante la auditoría y corrección integral. Esta frecuencia sustituye la programación diaria anterior, sin modificar los requisitos R01–R18 ni las condiciones de aceptación y cierre. Cada ejecución debe retomar el último estado verificable, realizar trabajo concreto, registrar evidencia y pendientes, y continuar sin requerir mensajes de «continuar» del propietario. No se autorizan fusiones a main ni despliegues sin validación. La frecuencia programada no implica ejecución ininterrumpida ni garantiza que cada ejecución finalice dentro de una hora.

## 6. Evidencia de auditoría — 2026-12-07

| Referencia | Evidencia y alcance | Estado |
|---|---|---|
| R05/R07 | Commit `beee7dbcbef97f85c8c7e1753e2ea6673f137699`: prueba unitaria de denegación de informes gerenciales a empleado no administrador. [Backend CI 47816405197](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47816405197) (incluye migraciones, integración PostgreSQL y Android), [frontend 47816405219](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47816405219), [Android API 47816405192](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47816405192): SUCCESS. | VALIDADO AUTOMÁTICAMENTE solo para el alcance unitario; permisos integrales pendientes |
| R05 | Inspección de ManagementReportsController en el mismo commit: el resumen ofrece órdenes, ventas agregadas por moneda, compras, tesorería y conteo de stock bajo; no acredita rankings de consumo confirmado, ventas netas por producto ni comparación de períodos. | PENDIENTE aceptación de analítica |

No se acredita una ejecución PostgreSQL independiente para ese SHA ni validación física. Los resultados anteriores no se trasladan automáticamente a commits posteriores.

### Actualización 2026-12-07 — filtros de informes

| Referencia | Evidencia y alcance | Estado |
|---|---|---|
| R05 | Implementación `8d820546ff6787e6cb80d4a3365f0c8fdaac92c6` y prueba `e1c552a8b263318328406d704afafda8f765f6d5`: hoy, últimos siete días inclusivos, mes actual y edición personalizada; prueba verifica fechas y solicitud HTTP. [Frontend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47872495101), [backend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47872495385), [Android API](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47872495113): SUCCESS, comprobados para e1c552a. | VALIDADO AUTOMÁTICAMENTE para filtros; comparación y rankings PENDIENTES |

No se acredita instalación física ni ejecución PostgreSQL independiente con esta evidencia. La PR #56 continúa abierta en borrador, sin fusionar.

## 7. Mejoras complementarias aprobadas — 2026-12-07

Sin sustituir R01–R18 ni postergar su cumplimiento: navegación web por URL con permisos efectivos y adaptación móvil conservando diseño B; escaneo IMEI/SKU/QR y compresión de fotos preservando evidencia; WhatsApp manual con mensajes prearmados y envío humano autorizado, conservando integración oficial; impresión térmica 58/80 mm; importación Excel/CSV de costos, tarifas y precios con vista previa, confirmación y auditoría, nunca cantidades de stock por lista de precios; seguimiento público mediante token aleatorio revocable, información mínima sin datos personales; despliegue reproducible, HTTPS, migraciones controladas, almacenamiento y backups; demo inaccesible en producción. Etiqueta de equipo exclusivamente número de orden; si el técnico necesita PIN lo solicita, nunca imprimirlo. Evaluar Capacitor/PWA frente a Android nativo y Docker frente a servicios existentes antes de sustituir arquitectura; no duplicar aplicaciones ni servicios. Cada mejora requiere pruebas y evidencia conforme a sección 4. Estado inicial: PENDIENTE de verificación individual; no implica que todo esté ausente.

### Evidencia de mejora: acceso a demostración — 2026-12-07

- SHA `5c050ed0ade9284eea6557dbd29cf4988f9b7985`: enlace y acceso directo condicionados a desarrollo. CI [web](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47915384958), [backend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47915384913), [Android](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/47915385105) completados con éxito. No acredita prueba específica de acceso directo.
- SHA `44d0f7e0829b84c1894b52f935780d716ce80e5e`: política aislada y pruebas de regresión para URL directa en producción y acceso explícito en desarrollo. IMPLEMENTADO SIN VALIDAR hasta confirmar CI de este SHA o descendiente. Pendiente prueba de navegador sobre compilación de producción.

## 8. Control obligatorio de cumplimiento — decisión aprobada el 2026-12-08

**Establecer controles objetivos que permitan detectar incumplimientos, exigir evidencias y evitar aprobaciones injustificadas.**

Esta decisión complementa las secciones 2, 4 y 5 sin sustituir R01–R18 ni modificar funcionalidades aprobadas. Antes de cada intervención e informe, registrar la versión del contrato consultada, requisitos afectados, cambios y pruebas asociados al SHA correspondiente y actualizar la matriz. Todo requisito sin evidencia suficiente permanece no validado conforme a los estados permitidos. No declarar satisfactoria una ejecución sin cumplimiento acreditado. Implementar y verificar controles automatizables en GitHub, incluyendo casos de rechazo ante evidencia ausente o insuficiente; no confundir su aprobación con aceptación funcional o física. No fusionar main ni desplegar sin validación. Estado de implementación de los controles: PENDIENTE hasta acreditar su funcionamiento.


## 9. Preparación instalable y mantenimiento — decisión aprobada el 2026-12-08

Sin sustituir R01–R18: empaquetar frontend compilado y backend versionados bajo Nginx y HTTPS, preservando ARCA y Android nativo Kotlin. Priorizar instalación directa Ubuntu con systemd y PostgreSQL existente; Docker opcional, no obligatorio. Generar APK release firmado y manifiesto de versiones seguro, verificar integridad y compatibilidad, respetar autorización del instalador Android. Implementar `scripts/deploy-linux.sh` idempotente con verificación previa, respaldo comprobado, migraciones registradas, protección de secretos, instalación y actualización, recuperación compatible con esquema y pruebas funcionales posteriores. Producción sin datos ficticios, con /setup y primer administrador. Publicar v1.0.0 solo después de aceptación integral de la rama vigente, sin fusionar main ni desplegar prematuramente. Actualizar matriz y acreditar pruebas CI y Ubuntu por SHA. Estado: PENDIENTE de implementación y validación individual.

## 10. Optimización de validaciones y entrega — decisión aprobada el 2026-12-08

Sin sustituir R01–R18: centralizar validaciones duplicadas de frontend y PostgreSQL, preservando cobertura y controles obligatorios. Usar npm ci y caché del lockfile; conservar dist versionado; Playwright con backend real en escritorio y navegador móvil, sin sustituir pruebas Kotlin; auditoría de vulnerabilidades graves y presupuesto medido de tamaño. PWA complementaria sin sustituir Android nativo, sin caché sensible ni escrituras offline no autorizadas. Compilar y probar Android, conservar APK por SHA, verificar flujos reales y limpiar procesos de prueba aun ante fallos, conservando registros. Descubrir pruebas SQL automáticamente con aislamiento y dependencias explícitas; ordenar migraciones con LC_ALL=C, detectar duplicados y registrar aplicación. Auditar índices de claves foráneas y consultas por teléfono, IMEI y código mediante planes de ejecución y datos representativos; justificar índices. Reutilizar scripts/init-db-prod.sh desde scripts/deploy-linux.sh con PostgreSQL existente y sin fixtures. Docker opcional. No fijar número de tablas ni prometer tiempos sin medición. Mientras CI ejecuta pruebas, avanzar bloques independientes sin conflictos; preservar evidencia por SHA y validar integración final. Actualizar matriz con evidencias positivas y negativas. Estado: PENDIENTE de implementación y validación individual.

### Evidencia 2026-12-08 — R16 y sección 10

Contrato consultado: blob `5bc64ed881441a5a71f7ca2d80a217a0e5f194d5`. SHA `1bfb9696d3a21c749367b9d14cccd048cc537cf9`: [frontend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48087490609), [backend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48087490670), [Android API](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48087490618): SUCCESS según consulta de ejecuciones por SHA. VALIDADO AUTOMÁTICAMENTE al nivel de esos workflows; no acredita E2E integral, artefacto release firmado, PostgreSQL independiente ni instalación física. SHA `7b490cce7a1a52fa86ddf11b08f2eeaab5ad0a75`: guía Ubuntu corregida para npm ci y auditoría high, sin afirmar reproducibilidad binaria; IMPLEMENTADO SIN VALIDAR en Ubuntu. Pendientes: presupuesto medido, E2E, PWA, instalación y restantes requisitos de secciones 2, 8–10.

## 11. Nombre local de instalación — decisión aprobada 2026-12-08

R16: utilizar `dimensiontech.lan` como nombre de acceso local sin depender del DNS del proveedor de Internet. Alojar DNS en Ubuntu, conservar DHCP de la interfaz para adaptación a redes distintas, documentar distribución del DNS a clientes y cambios de subred; no prometer descubrimiento automático al cambiar router. Nginx y Android deben usar el mismo origen HTTPS con certificado de confianza local; no desactivar validación TLS. Restringir DNS a redes autorizadas, evitar conflictos con systemd-resolved y comprobar resolución desde equipos reales. Estado: IMPLEMENTADO SIN VALIDAR parcialmente en servidor de ensayo; pendiente distribución DNS, HTTPS, cambio de red y acceso funcional. Contrato previo: blob `1f99356872342c3eb5fcb6e0929902da020964ae`. SHA `cbbc632c062c5cf97be6fe3c2fe8d55618be4592`: CI [web](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48124066157), [backend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48124066478), [Android API](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48124066165) SUCCESS; no acredita aceptación integral ni DNS físico.


### Evidencia 2026-12-09 — R05/R10, rankings

Contrato consultado: blob `5d6d07b2b840aef59ea1ca4d99a09b35bd2aa90a`. PR #56, SHA `0f1ae9c4b3446cda845c0b5baba692183bc8cbb1`: [frontend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48191312929), [backend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48191312860), [Android API](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/48191312937), SUCCESS según consulta por SHA. No acredita ejecución SQL específica del ranking ni aceptación integral. Corrección `fb737954bb5a3209223d0efd0b03a0fd937d6e53`: totales netos separados ARS/USD, cero inicial y preservación del contrato existente. Prueba `ea51fbe1f7186b6f20a41f6ed6fa3b76c424b8e5`: monedas separadas, importe negativo y ausencia de datos. IMPLEMENTADO SIN VALIDAR hasta verificar CI de la nueva versión; pendiente presentación de totales, comparación, reposición y prueba PostgreSQL con datos reales. No se acredita instalación ni validación física.


## 11. Contrato de auditoría y finalización v2 — aprobado por el propietario el 2026-12-09

Estas decisiones operativas prevalecen sobre pantallas previas e instrucciones de ejecución incompatibles; conservar R01–R18 y demás requisitos compatibles.

| ID | Criterio de aceptación | Estado inicial |
|---|---|---|
| UX-01 | Fichas interactivas en todos los listados de Administración y Recepción: seleccionar empleado, dispositivo, cliente o equipo abre detalle y acciones permitidas, editar, revocar/vincular dispositivo, desbloquear cuenta 423 y resetear intentos fallidos. | PENDIENTE de validación |
| UX-02 | Administrador vincula terminal una única vez a CASEROS, independientemente del empleado. Terminal reconocida en navegador o Android oculta código de vinculación; acceso con correo y contraseña. Errores claros en español: DNI ya registrado, Dispositivo no autorizado, Cuenta bloqueada. | PENDIENTE de validación |
| UX-03 | Recepción continua en una pantalla Web y Android: búsqueda universal DNI, teléfono, nombre o IMEI; cliente existente muestra ficha y equipos asignados, selección en un clic o alta de equipo; cliente nuevo permite alta rápida cliente + equipo y salto directo a orden precargada. | PENDIENTE de validación |
| INFRA-01 | Ubuntu 4GB RAM, 192.168.0.31 / dimensiontech.lan, PostgreSQL 16, Java 21 -Xmx1536m, Nginx HTTPS local, systemd; tarifas reales privadas fuera de GitHub mediante .gitignore. | PENDIENTE de validación |

### Ejecución atómica

Una única subtarea por corrida horaria, sin auditar ni compilar todo el repositorio de golpe. Prioridad A: UX-01, UX-02, UX-03 en Web, backend y Android. Prioridad B: pendientes PR #56, rankings ARS/USD, comparación de períodos, alertas y reposición, cuarentena y QR gráfico imprimible, legajos/RRHH, panel demo con cero inicial. Prioridad C: guía y scripts de actualización Ubuntu y APK firmado. Modificar código real, ejecutar únicamente pruebas unitarias correspondientes, actualizar matriz y hacer commit y push antes de cerrar la corrida. GitHub Actions ejecutará CI integral por cada push; comprobar cobertura de disparadores y evidencia por SHA. No inventar funciones comerciales externas, no desplegar ni fusionar main sin validación integral. Informe de tres párrafos breves: commit y cambio concreto, CI del commit anterior, única subtarea siguiente. No inventar resultados si falta evidencia. Esta regla sustituye las instrucciones previas de ejecución simultánea de múltiples bloques por corrida.

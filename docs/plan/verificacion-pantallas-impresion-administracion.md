# Lista de verificación de cierre — pantallas, impresión y administración

Fuente de requisitos: docs/recepcion-ingreso.md, docs/panel-administracion.md, docs/diccionario/05-agenda-comunicaciones-rrhh-reportes-seguridad.md y decisiones funcionales de Dimensión Tech.
**Regla:** [x] solo cuando existe implementación comprobada y prueba satisfactoria; [ ] no equivale a aprobado.

## Recepción, taller y entrega
- [ ] Pantalla de recepción: buscar cliente, datos mínimos, marca/modelo, IMEI opcional, falla declarada separada del diagnóstico, inspección física, accesorios, fotografías y conformidad.
- [x] A1.3: ficha de clientes con edición confirmada, historial por sucursal autorizada y aviso de documento duplicado. Validada mediante pruebas automáticas locales.
- [x] A1.4: ficha del equipo con historial por sucursal autorizada, edición confirmada y aviso de IMEI o serie duplicados. Validada mediante pruebas automáticas locales.
- [ ] Al confirmar ingreso: generar número único y comprobante de cliente imprimible/PDF con estado físico y condiciones.
- [ ] Etiqueta física del equipo: **solo número de orden**, sin nombre, teléfono ni IMEI.
- [ ] Hoja de ruta del taller: diagnóstico, presupuesto, autorización, intervención, repuestos efectivamente consumidos, controles, estados y responsable/fecha.
- [ ] Hoja de entrega: estado final, conformidad, cobros/saldo, accesorios devueltos y cierre auditable.
- [ ] Comprobar que todos los documentos corresponden a la misma orden sin recapturar datos.

## Inventario y etiquetas
- [ ] Cada contenedor tiene ubicación única dentro de sucursal y un único SKU; no mezclar repuestos similares.
- [ ] QR gráfico legible por lector: resuelve ubicación y SKU mediante el servidor, **no codifica cantidades**.
- [ ] Imprimir etiqueta de contenedor con sucursal, ubicación, SKU, texto y QR real.
- [ ] Seleccionar formato de etiqueta/hoja, copias, previsualización y márgenes; delegar selección de impresora/bandeja a Windows.
- [ ] Pruebas físicas en impresora de hojas y de etiquetas; validar escala y lectura QR.
- [ ] Retiro, devolución, reserva, consumo y cuarentena conservan trazabilidad.

## Administración y personal
- [ ] Panel gerencial: indicadores y rankings de repuestos consumidos (sin contar reservas), ventas netas de devoluciones, períodos y alertas.
- [ ] Ficha individual: datos de contacto, fecha de ingreso, sucursal, puesto, historial laboral y permisos de acceso.
- [x] A1.1: desbloqueo por intentos fallidos desde la ficha del empleado. Pruebas automáticas locales verifican la restricción al administrador, la conservación de la credencial y la vinculación, y la auditoría.
- [x] A1.2: ficha de terminales vinculadas con revocación, reactivación y código de reemplazo. Las pruebas automáticas locales comprueban permisos, auditoría y revocación de sesiones.
- [ ] Horarios y asistencia con fechas y responsables.
- [ ] Vacaciones, licencias y sanciones con registro histórico, autorización y auditoría.
- [ ] Credencial temporal, cambio de contraseña, bloqueo, vinculación de dispositivo y reingreso sin repetir código: pruebas de Recepción y Taller.
- [ ] Configuración de identidad: logo propio, colores de marca, vista previa y persistencia segura.
- [ ] Configuración de documentos: modelo profesional o moderno, encabezado, pie, campos permitidos y formatos de papel; sin exponer datos sensibles.
- [ ] Pruebas automáticas backend/frontend, instalación en servidor de ensayo y pruebas reales antes de aprobar.

## Propuestas de diseño de informes
**Profesional:** A4 blanco, encabezado azul oscuro, logo a la izquierda, número/fecha a la derecha; datos en tablas, líneas finas, firma y condiciones al pie. Prioriza legibilidad y archivo.
**Moderno:** A4 blanco, banda azul lateral o superior, tipografía jerarquizada, tarjetas de estado, código de orden destacado, QR en bloque reservado; mantiene impresión en blanco y negro y accesibilidad.

La selección de estilo afecta únicamente la presentación: no altera la información legal, la autorización, la auditoría ni los permisos.

## Auditoría cruzada inicial (2026-12-06; abierta)

| Decisión aprobada | Fuente | Implementación contrastada | Resultado y acción |
|---|---|---|---|
| Propuesta visual B: azul/blanco/negro; verde solo éxito | docs/ux/sistema-visual-web-propuesta-b.md | frontend/src/features/demo/DemoPreview.tsx y frontend/src/features/admin/AdminPage.tsx | **Diferencia**: panel de demostración y administración real tienen estructuras distintas; pendiente reutilizar diseño sin cifras ficticias |
| Comprobante de recepción imprimible y etiqueta del equipo con solo número | docs/recepcion-ingreso.md | frontend/src/features/orders/OrdersPage.tsx | **Defecto confirmado**: CSS de impresión original solo habilitaba la hoja de demostración; corregida visibilidad de comprobante real; falta prueba física y etiqueta de equipo |
| Repuestos y accesorios separados; reserva ≠ consumo | docs/inventarios.md | frontend/src/features/inventory/InventoryPage.tsx; backend y migraciones por contrastar | **Pendiente**: validar permisos, trazabilidad y transacciones contra datos reales |
| Contenedor asociado a un SKU; QR legible por lector | Decisiones de inventario y API /inventory/locations | frontend/src/features/inventory/printLocationLabel.ts | **Diferencia**: imprime texto del identificador, no QR gráfico; no aprobado |
| Informes gerenciales elegibles por área | Solicitud de administración central | frontend/src/features/admin/ReportsPage.tsx | **Parcial**: selector por área implementado; el backend devuelve agregado; corregido aislamiento de la impresión; falta detalle por entidad y pruebas físicas |
| Ficha laboral completa | docs/diccionario/05-agenda-comunicaciones-rrhh-reportes-seguridad.md | frontend/src/features/admin/AdminPage.tsx | **Diferencia**: ficha básica sin asistencia, licencias, vacaciones, sanciones ni historial completo |
| Acceso de empleado: clave provisional, vinculación una vez y reingreso | Manuales de acceso y reglas de seguridad | frontend/src/auth/AuthContext.tsx y frontend/src/App.tsx | **Pendiente**: prueba integral en navegador y Android, incluidos bloqueo y recuperación |

No confundir la aprobación de compilación con la validación funcional. La matriz se ampliará hasta abarcar las 398 entradas de archivos del árbol (incluye 77 migraciones), contrastando cada requisito aplicable y evitando marcar como probado lo no ejecutado.

### Corrección del panel administrativo — 2026-12-07
Se sustituyó el bloque de indicadores gerenciales por una composición que reutiliza las clases visuales aprobadas de la demostración (encabezado, tarjetas, colores y jerarquía). Se conservan los cinco indicadores reales provistos por /admin/indicators y el desglose por sucursal. No se inventan órdenes listas, gráficos históricos, facturación mensual ni últimas órdenes porque el contrato actual no aporta esos datos. **Pendiente**: validar la nueva compilación y las pantallas en navegador; completar los endpoints históricos antes de reproducir las demás secciones de la demostración.

## Control adicional de requisitos aprobado — 2026-12-07
La revisión directa de `docs/panel-administracion.md` confirma que el panel no se limita a tarjetas y gráficos de órdenes. Son **obligatorios y todavía no comprobados**: rankings independientes de repuestos más/menos consumidos (solo consumos confirmados, no reservas), rankings de accesorios más/menos vendidos netos de devoluciones, productos sin movimiento, filtros hoy/7 días/mes/rango personalizado, comparación de períodos, alertas por mínimos y sugerencias informativas de reposición sin crear compras automáticas. La pantalla gerencial actual ofrece indicadores por sucursal pero no demuestra el cumplimiento de estos requisitos. No marcar el panel como completo ni publicar una versión definitiva hasta contrastar cada consulta, autorización, prueba y presentación con estos criterios. Los gráficos deben mostrarse en cero o vacíos cuando todavía no existen movimientos, sin datos ficticios.

**Estado de validación del 2026-12-07:** para la rama de integración, la última ejecución de Frontend validation consultada estaba aprobada; Validate backend aún figuraba en progreso. La solicitud #56 seguía abierta como borrador. No se había ejecutado una instalación de prueba en el servidor ni una validación Android integral. Estos resultados no autorizan declarar el proyecto terminado.

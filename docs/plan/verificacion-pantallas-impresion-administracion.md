# Lista de verificación de cierre — pantallas, impresión y administración

Fuente de requisitos: docs/recepcion-ingreso.md, docs/panel-administracion.md, docs/diccionario/05-agenda-comunicaciones-rrhh-reportes-seguridad.md y decisiones funcionales de Dimensión Tech.
**Regla:** [x] solo cuando existe implementación comprobada y prueba satisfactoria; [ ] no equivale a aprobado.

## Recepción, taller y entrega
- [ ] Pantalla de recepción: buscar cliente, datos mínimos, marca/modelo, IMEI opcional, falla declarada separada del diagnóstico, inspección física, accesorios, fotografías y conformidad.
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

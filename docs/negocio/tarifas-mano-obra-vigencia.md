# Tarifas de mano de obra — reglas operativas

Estado: motor base implementado en backend y sujeto a CI. La estructura técnica versionada se define en docs/arquitectura/decision-modelo-versionado-tarifas.md. Los importes concretos se importarán desde la planilla original; no se inventan valores.

## 1. Alcance

El sistema administrará cuatro modalidades: Particular, Taller/Local, Comisión y Gremio. Los importes de la planilla son valores diarios de referencia y pueden modificarse durante la operatoria. No son constantes ni porcentajes calculados automáticamente.

Los repuestos, accesorios, insumos y otros cargos se presupuestan por separado de la mano de obra.

## 2. Reglas de vigencia

1. Cada modalidad conserva un catálogo estable y múltiples versiones históricas.
2. Una modificación crea una nueva versión; nunca sobrescribe ni elimina la anterior.
3. Cada versión registra importes, moneda, vigencia desde/hasta, usuario, fecha/hora y motivo opcional.
4. Se permite programar una tarifa futura. Se impiden vigencias superpuestas para una modalidad.
5. La vigencia se interpreta en la zona horaria del negocio (Argentina) y se almacena como TIMESTAMPTZ.
6. La administración muestra valores vigentes, fecha de actualización y autor del cambio.
7. Solo roles administrativos autorizados pueden publicar cambios.

## 3. Aplicación a presupuestos

1. Al presupuestar se selecciona una modalidad; Taller/Local es la predeterminada.
2. El sistema obtiene la versión vigente y el renglón correspondiente al trabajo y equipo.
3. Si falta una tarifa aplicable, se informa y no se inventa ni se completa un valor.
4. La versión del presupuesto conserva una referencia a la versión tarifaria y snapshots de descripción, importe, cantidad, moneda y subtotal.
5. Cambiar la tarifa no modifica presupuestos existentes, autorizados ni pendientes.
6. Para actualizar un presupuesto se crea otra versión; la anterior y sus autorizaciones permanecen intactas.
7. Mano de obra, repuestos y otros conceptos se muestran por separado.
8. No se recalculan retrospectivamente presupuestos, órdenes cerradas, ventas ni comprobantes fiscales.

## 4. Modelo de datos

No crear tablas paralelas tarifas_mano_obra. El repositorio ya dispone de tarifas, tarifas_detalles, presupuesto_versiones y presupuesto_detalles. La decisión técnica es conservar el catálogo estable tarifas, incorporar tarifas_versiones, asociar cada detalle a una versión concreta y hacer que cada presupuesto capture la versión y el renglón exactos aplicados.

Ver: docs/arquitectura/decision-modelo-versionado-tarifas.md.

## 5. Seguridad y auditoría

- Registrar valor anterior, valor nuevo, usuario, fecha/hora y motivo.
- No permitir borrar versiones utilizadas por presupuestos.
- No alterar autorizaciones previas al crear una nueva versión del presupuesto.
- Auditar cambios y accesos administrativos relevantes.

## 6. Alcance técnico del motor y límites pendientes

- Catálogo de cuatro modalidades: Particular, Taller/Local, Comisión y Gremio; Taller/Local es la predeterminada.
- Inicialización del catálogo idempotente, administración de versiones por administrador y consulta de tarifas vigentes por sucursal.
- Publicación de importes directos con moneda ISO, trabajos y ámbito opcional por tipo/marca/modelo.
- Cierre automático de la versión anterior al comenzar la nueva, programación futura y rechazo de vigencias fuera de secuencia o superpuestas.
- Presupuestos pueden pedir la modalidad; el servidor resuelve su versión vigente y guarda snapshots de modalidad, versión, moneda, conceptos y precios.
- En esta entrega solo se habilitan importes directos. Las fórmulas porcentuales o controladas quedan bloqueadas hasta tener una base de cálculo definida y probada.

## 7. Datos reales pendientes

- Recuperar la planilla original de mano de obra.
- Verificar importes de las cuatro modalidades, moneda, trabajos y posibles excepciones por equipo/modelo.
- Importar solo los valores comprobados; no inventar tarifas faltantes.
- Confirmar si la planilla representa un único corte vigente o incluye historial.

## 8. Casos de prueba

1. Crear las cuatro modalidades y cargar sus valores verificados.
2. Emitir presupuesto con Taller/Local y comprobar versión y snapshots.
3. Cambiar una tarifa; el presupuesto anterior debe conservar su importe.
4. Emitir presupuesto nuevo; debe tomar la versión vigente.
5. Programar una versión futura y probar el instante de cambio.
6. Rechazar vigencias superpuestas.
7. Rechazar cambios de usuarios sin permiso y auditar el intento.
8. Rechazar un presupuesto con tarifa faltante sin inventar el importe.
9. Verificar que cada renglón presupuestado apunte al detalle tarifario correcto.

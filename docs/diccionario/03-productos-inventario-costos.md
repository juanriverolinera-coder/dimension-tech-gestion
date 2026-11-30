# Diccionario de datos — Productos, inventario y costos

Estado: especificación relacional detallada. Las migraciones 0020–0023 materializan controles adicionales de reservas, movimientos, devoluciones, catálogo y jerarquía acíclica; las pruebas SQL 0013–0014 usan fixtures sintéticos y ROLLBACK. Los servicios transaccionales, la concurrencia real y la reconciliación periódica siguen pendientes del backend. PostgreSQL; UUID PK; importes NUMERIC(18,2); cantidades NUMERIC(18,4); instantes TIMESTAMPTZ UTC.

## 1. `categorias_productos`
Catálogo jerárquico de categorías.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| categoria_padre_id | UUID | Sí | FK categorias_productos |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(100) | No |  |
| descripcion | TEXT | Sí |  |
| orden_visual | SMALLINT | No |  |
| activa | BOOLEAN | No | Default true |
| creado_en | TIMESTAMPTZ | No | UTC |

No permitir ciclos jerárquicos. La migración 0023 instala un trigger recursivo con advisory lock transaccional para rechazar auto-referencias y ciclos incluso ante cambios concurrentes del árbol. Desactivar categorías con productos históricos; no borrar.

## 2. `marcas_productos`
Marcas comerciales de repuestos/accesorios.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre | VARCHAR(100) | No | UNIQUE normalizado |
| activa | BOOLEAN | No | Default true |
| creado_en | TIMESTAMPTZ | No | UTC |

## 3. `productos`
Identidad única de repuesto, accesorio o servicio inventariable.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sku | VARCHAR(48) | No | UNIQUE |
| codigo_interno | VARCHAR(48) | Sí | UNIQUE parcial |
| nombre | VARCHAR(180) | No |  |
| descripcion | TEXT | Sí |  |
| categoria_id | UUID | No | FK categorias_productos |
| marca_producto_id | UUID | Sí | FK marcas_productos |
| tipo_producto | VARCHAR(24) | No | repuesto, accesorio, consumible, herramienta, servicio |
| unidad_medida | VARCHAR(16) | No | unidad, par, metro, ml, gramo, otro |
| controla_stock | BOOLEAN | No | Default true |
| permite_stock_negativo | BOOLEAN | No | Default false; solo excepción futura controlada |
| requiere_numero_serie | BOOLEAN | No | Default false |
| codigo_barras_principal | VARCHAR(64) | Sí | Normalizado |
| costo_referencia_actual | NUMERIC(18,2) | Sí | Proyección; no fuente histórica |
| moneda_costo_referencia | CHAR(3) | Sí | ISO 4217 |
| precio_venta_actual | NUMERIC(18,2) | Sí | Lista vigente |
| moneda_precio_venta | CHAR(3) | Sí | ISO 4217 |
| stock_minimo | NUMERIC(18,4) | No | >= 0 |
| stock_objetivo | NUMERIC(18,4) | Sí | >= stock_minimo |
| estado | VARCHAR(16) | No | activo, discontinuado, inactivo |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |

El costo/precio actual en productos es una proyección para lectura; su fuente es el historial de costos/listas y precios vigentes. SKU diferente cuando cambian calidad, tecnología, proveedor exclusivo, costo/venta o compatibilidad que altera identidad comercial.

## 4. `productos_compatibilidades`
Relación N:M entre productos y modelos de equipos.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| producto_id | UUID | No | FK productos |
| modelo_id | UUID | No | FK modelos |
| tipo_compatibilidad | VARCHAR(20) | No | compatible, alternativo, requiere_adaptacion |
| observaciones | TEXT | Sí |  |
| validado | BOOLEAN | No | Default false |
| validado_por | UUID | Sí | FK usuarios |
| validado_en | TIMESTAMPTZ | Sí | UTC |

Unique (producto_id,modelo_id,tipo_compatibilidad).

## 5. `productos_codigos_proveedor`
Alias de SKU/código de cada proveedor hacia el producto canónico.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| producto_id | UUID | No | FK productos |
| proveedor_id | UUID | No | FK proveedores |
| codigo_proveedor | VARCHAR(80) | No | Código exacto del proveedor |
| descripcion_proveedor | VARCHAR(180) | Sí |  |
| codigo_barras | VARCHAR(64) | Sí |  |
| activo | BOOLEAN | No | Default true |
| creado_en | TIMESTAMPTZ | No | UTC |

Unique (proveedor_id,codigo_proveedor). La equivalencia sugerida por OCR/importación queda pendiente de aprobación antes de impactar catálogo o stock.

## 6. `depositos`
Ubicaciones físicas/lógicas de stock.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| sucursal_id | UUID | No | FK sucursales |
| codigo | VARCHAR(24) | No | Único por sucursal |
| nombre | VARCHAR(80) | No |  |
| tipo | VARCHAR(20) | No | principal, cuarentena, tecnico, transito |
| permite_venta | BOOLEAN | No | Default false |
| activo | BOOLEAN | No | Default true |

## 7. `inventario_existencias`
Proyección de cantidades por producto y depósito. No es el libro histórico.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| producto_id | UUID | No | FK productos |
| deposito_id | UUID | No | FK depositos |
| cantidad_fisica | NUMERIC(18,4) | No | >= 0 |
| cantidad_reservada | NUMERIC(18,4) | No | >= 0 |
| cantidad_bloqueada | NUMERIC(18,4) | No | >= 0 |
| cantidad_disponible | NUMERIC(18,4) | No | Proyección: física - reservada - bloqueada |
| actualizado_en | TIMESTAMPTZ | No | UTC |
| version | BIGINT | No | Control optimista |

Unique (producto_id,deposito_id). Disponible nunca negativa; actualizar dentro de transacción desde movimientos/reservas. Reconciliable reconstruyendo ledger.

## 8. `inventario_movimientos`
Libro append-only de todo cambio de cantidad física.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| producto_id | UUID | No | FK productos |
| deposito_id | UUID | No | FK depositos |
| tipo_movimiento | VARCHAR(32) | No | recepcion_compra, venta, consumo_reparacion, devolucion_cliente, devolucion_proveedor, transferencia_entrada, transferencia_salida, ajuste, baja, apertura |
| cantidad | NUMERIC(18,4) | No | > 0 |
| sentido | VARCHAR(8) | No | entrada, salida |
| costo_unitario_snapshot | NUMERIC(18,2) | Sí | costo histórico al movimiento |
| moneda_costo | CHAR(3) | Sí | ISO 4217 |
| orden_id | UUID | Sí | FK ordenes; origen de consumo de reparación |
| venta_detalle_id | UUID | Sí | FK ventas_detalles; origen de salida por venta |
| compra_recepcion_detalle_id | UUID | Sí | FK compras_recepciones_detalles; origen de ingreso |
| inventario_devolucion_id | UUID | Sí | FK inventario_devoluciones; origen de devolución |
| motivo_ajuste | TEXT | Sí | Obligatorio para apertura, ajuste o baja sin documento comercial |
| referencia | VARCHAR(100) | Sí |  |
| movimiento_relacionado_id | UUID | Sí | FK inventario_movimientos |
| confirmado_por | UUID | Sí | FK usuarios |
| confirmado_en | TIMESTAMPTZ | No | UTC |
| idempotencia | VARCHAR(128) | Sí | UNIQUE parcial cuando no es NULL |
| reserva_id | UUID | Sí | FK inventario_reservas; vincula el consumo parcial a la reserva concreta |

No editar, borrar ni truncar; la migración 0020 bloquea esas operaciones y exige correcciones mediante movimiento compensatorio. La migración 0021 exige `reserva_id` para todo `consumo_reparacion`. CHECK: alinear tipo, sentido y origen; exigir el FK correspondiente para recepcion_compra, venta, consumo_reparacion y devoluciones. Transferencias/reversiones usan movimiento_relacionado_id. Apertura, ajuste y baja sin origen comercial exigen motivo_ajuste; la autorización del actor se verifica en el servicio. El campo reserva_id permite auditar consumos parciales y el trigger valida producto, depósito, origen, estado y cantidad acumulada. UNIQUE parcial de idempotencia.

## 9. `inventario_reservas`
Bloqueo de stock disponible sin reducir cantidad física.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| producto_id | UUID | No | FK productos |
| deposito_id | UUID | No | FK depositos |
| cantidad | NUMERIC(18,4) | No | > 0 |
| orden_id | UUID | Sí | FK ordenes |
| venta_id | UUID | Sí | FK ventas |
| estado | VARCHAR(16) | No | activa, consumida, liberada, vencida |
| reservada_por | UUID | No | FK usuarios |
| reservada_en | TIMESTAMPTZ | No | UTC |
| vence_en | TIMESTAMPTZ | Sí | UTC |
| liberada_en | TIMESTAMPTZ | Sí | UTC |
| motivo_liberacion | TEXT | Sí | Obligatorio junto con liberada_en cuando estado=liberada |
| idempotencia | VARCHAR(128) | Sí | UNIQUE parcial cuando no es NULL |

CHECK: exactamente uno entre orden_id y venta_id; estado en activa, consumida, liberada o vencida. Una reserva activa resta disponible, no físico. La cantidad conserva el total originalmente reservado; el consumo parcial se registra en inventario_movimientos.reserva_id y el remanente activo se calcula restando los consumos vinculados. La migración 0021 solo permite estado `consumida` cuando el ledger suma exactamente la cantidad original y evita reabrir reservas consumidas/liberadas. La migración 0022 exige que toda reserva nueva se cree en estado `activa`. La liberación no mueve stock físico y exige fecha y motivo. No se modela reserva_cliente hasta que exista su entidad comercial y FK.

## 10. `proveedor_listas_precios`
Cabecera de lista recibida de proveedor.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor_id | UUID | No | FK proveedores |
| nombre_lista | VARCHAR(120) | Sí |  |
| fecha_lista | DATE | No | Fecha informada por proveedor |
| recibida_en | TIMESTAMPTZ | No | UTC |
| moneda | CHAR(3) | No | ISO 4217 |
| vigencia_desde | DATE | Sí |  |
| vigencia_hasta | DATE | Sí |  |
| fuente | VARCHAR(24) | No | manual, pdf, imagen, excel, csv, portal |
| archivo_id | UUID | Sí | FK archivos |
| estado | VARCHAR(16) | No | importada, en_revision, aprobada, rechazada, vencida |
| aprobada_por | UUID | Sí | FK usuarios |
| aprobada_en | TIMESTAMPTZ | Sí | UTC |

La lista importada no altera costo vigente hasta ser revisada/aprobada.

## 11. `proveedor_listas_detalles`
Renglones importados y vinculados a productos canónicos.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| lista_precio_id | UUID | No | FK proveedor_listas_precios |
| producto_id | UUID | Sí | FK productos; nullable hasta resolver |
| codigo_proveedor | VARCHAR(80) | Sí |  |
| descripcion_origen | VARCHAR(240) | No | Texto original |
| costo_unitario | NUMERIC(18,2) | No | >= 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| cantidad_minima | NUMERIC(18,4) | Sí |  |
| observacion | TEXT | Sí |  |
| resultado_vinculacion | VARCHAR(20) | No | pendiente, exacta, sugerida, aprobada, rechazada |

No asignar automáticamente producto por coincidencia difusa sin aprobación.

## 12. `productos_costos_historial`
Historial de costo de referencia y costo real de compra.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| producto_id | UUID | No | FK productos |
| proveedor_id | UUID | Sí | FK proveedores |
| lista_detalle_id | UUID | Sí | FK proveedor_listas_detalles |
| tipo_costo | VARCHAR(20) | No | referencia_reposicion, compra_real, ajuste_manual |
| costo_unitario | NUMERIC(18,2) | No | >= 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| fecha_costo | DATE | No | Fecha económica |
| vigente_desde | TIMESTAMPTZ | No | UTC |
| vigente_hasta | TIMESTAMPTZ | Sí | UTC |
| es_proveedor_referencia | BOOLEAN | No | Snapshot de decisión |
| motivo_ajuste | TEXT | Sí | Requerido para ajuste manual |
| registrado_por | UUID | Sí | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |

Costo de reposición principal: última lista válida del proveedor que el administrador designó como referencia, no el precio más bajo automático. Marcar obsoleto si supera umbral configurable. Costo real se registra desde recepción/factura y no reemplaza retroactivamente el costo histórico de ventas.

## 13. `inventarios_conteos`
Cabecera de inventario físico.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| deposito_id | UUID | No | FK depositos |
| tipo_conteo | VARCHAR(20) | No | semanal, quincenal, mensual, trimestral, extraordinario |
| estado | VARCHAR(16) | No | borrador, contando, en_revision, aprobado, cancelado |
| iniciado_en | TIMESTAMPTZ | No | UTC |
| cerrado_en | TIMESTAMPTZ | Sí | UTC |
| iniciado_por | UUID | No | FK usuarios |
| aprobado_por | UUID | Sí | FK usuarios |
| motivo | TEXT | Sí |  |

## 14. `inventarios_conteos_detalles`
Detalle físico y diferencia calculada contra el libro.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| conteo_id | UUID | No | FK inventarios_conteos |
| producto_id | UUID | No | FK productos |
| cantidad_sistema_snapshot | NUMERIC(18,4) | No | Al momento del corte |
| cantidad_contada | NUMERIC(18,4) | Sí |  |
| diferencia | NUMERIC(18,4) | Sí | Calculada |
| contado_por | UUID | Sí | FK usuarios |
| contado_en | TIMESTAMPTZ | Sí | UTC |
| observaciones | TEXT | Sí |  |
| movimiento_ajuste_id | UUID | Sí | FK inventario_movimientos |

Los movimientos ocurridos durante el conteo se consideran desde el corte; el ajuste se registra solo al aprobar y nunca borra movimientos concurrentes.

## 15. `inventario_devoluciones`
Caso de devolución de cliente o reclamo a proveedor; mantiene separados los procesos y resoluciones.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo_devolucion | VARCHAR(20) | No | cliente, proveedor |
| venta_detalle_id | UUID | Sí | FK ventas_detalles |
| recepcion_compra_detalle_id | UUID | Sí | FK compras_recepciones_detalles |
| producto_id | UUID | No | FK productos |
| cantidad | NUMERIC(18,4) | No | > 0 |
| motivo | TEXT | No |  |
| estado | VARCHAR(20) | No | recibida, cuarentena, evaluacion, aprobada, rechazada, resuelta |
| resolucion | VARCHAR(24) | Sí | reemplazo, credito, reintegro, reparacion, rechazo |
| deposito_cuarentena_id | UUID | Sí | FK depositos |
| movimiento_stock_id | UUID | Sí | FK inventario_movimientos |
| creado_por | UUID | No | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |
| resuelto_en | TIMESTAMPTZ | Sí | UTC |

CHECK exige exactamente un origen según tipo. Producto devuelto entra primero en cuarentena; solo inspección aprobada lo vuelve disponible.

## 16. Reglas de cálculo y operación

- Disponible = físico − reservado − bloqueado. No permitir negativo por defecto.
- Solo recepción confirmada, venta confirmada, consumo técnico confirmado, devolución aprobada, transferencia y ajuste aprobado alteran físico.
- Carrito suspendido no descuenta stock. Reserva no descuenta físico. Venta a crédito confirmada sí descuenta stock.
- La compra/factura por sí sola no incrementa stock; lo hace la recepción validada.
- El libro `inventario_movimientos` es append-only; `inventario_existencias` es proyección reconstruible.
- Costeo: costo histórico registrado al vender/consumir y margen de reposición con costo de referencia vigente; nunca recalcular el margen histórico con el costo actual.
- Conteos bloquean o versionan el corte; no se ignoran movimientos ocurridos durante el conteo.
- Producto defectuoso permanece bloqueado/en cuarentena hasta resolución aprobada.

## 17. Pendientes para cierre
- La migración 0020 completa el vínculo FK entre movimientos y reservas y refuerza los orígenes tipados de movimientos y devoluciones; queda pendiente probar la actualización atómica de la proyección desde los servicios y su concurrencia.
- Definir si códigos de barras secundarios se modelan en tabla separada `productos_codigos_barras`.
- Definir depósito inicial y catálogo de categorías/SKU.
- Confirmar umbral de obsolescencia de lista de precios y moneda de referencia por producto.

## 18. Catálogo inicial de equipos y equivalencias

La migración `0005_device_parts_catalog_seed.sql` precarga marcas de teléfonos (Samsung, Motorola, Xiaomi, Apple, Huawei, TCL, ZTE, Infinix, Tecno, Nokia, LG y Sony), modelos con códigos de fabricante cuando la fuente los publica, y fichas iniciales de módulos y placas de carga.

- `productos_compatibilidades` permite buscar repuestos desde el modelo seleccionado en recepción.
- `productos_compatibilidades_fuentes` conserva proveedor, URL, texto de referencia y fecha de consulta para auditar de dónde salió cada sugerencia.
- Todas las compatibilidades importadas comienzan con `validado=false`: son sugerencias, no una garantía. El técnico debe confirmar código exacto, variante 4G/5G, revisión de placa, flex, marco, tipo de conector y distribución de componentes.
- No se carga stock físico, costo ni precio inventado. Las fichas quedan disponibles en el maestro de productos para completar posteriormente cantidades, costos, precios y depósito.
- Las placas USB-C no se agrupan por cantidad de pines ni por forma del conector. La cantidad de pines por sí sola no acredita compatibilidad eléctrica o mecánica.
- Los modelos A03, A03 Core y A03s se mantienen separados. La compatibilidad de módulo A02s/A03/A03s se precarga como sugerencia de catálogo, pero no se extiende a A03 Core ni A04e.

Fuentes públicas consultadas para el primer lote: [Lalo Cell — módulos](https://lalocell.com.ar/), [Lalo Cell — placas de carga](https://lalocell.com.ar/placas-de-carga), [Wifix Argentina — placas de carga](https://www.wifixargentina.com.ar/placa-de-carga), [Cover Tec — catálogo](https://covertec.ar/cover-tec), [i2C Mayorista — repuestos](https://i2cmayorista.com.ar/repuestos/repuestos-100-originales-de-fabrica/), [Deixus — catálogo mayorista](https://deixuselectronica.com.ar/mayorista). Las listas comerciales cambian; antes de comprar, confirmar disponibilidad, revisión y código exacto con el proveedor.

La ampliación del catálogo debe continuar por frecuencia real de ingreso al taller y evidencia de proveedores. Los modelos sin ficha confiable se pueden seleccionar como equipo, pero no deben mostrar equivalencias inventadas.


La migración `0006_device_model_catalog_expansion.sql` amplía el selector con familias iPhone 8–17, más Samsung Galaxy A/M/S, Motorola E/G/Edge, Xiaomi Redmi/Note y modelos de Huawei, TCL, ZTE, Infinix y Tecno. La selección de un modelo no implica que ya exista una equivalencia de repuesto: el sistema solo sugerirá productos con una relación explícita cargada.


La migración `0007_supplier_equivalences_expansion.sql` amplía el catálogo con referencias comerciales agrupadas de módulos Motorola Edge, Motorola G, Samsung A07, Realme, Infinix/Tecno y ZTE; agrega la batería Motorola PC50 para G14/G54 y las marcas Realme, OPPO, HONOR y Alcatel. Cada modelo recibe una relación propia con el producto compartido y su fuente. Ejemplos de agrupaciones publicadas: Realme C51/C53/Note 50; Infinix Hot 40/Hot 40 Pro/Tecno Spark 20 Pro; ZTE A52/A72 y A34/A54/A74; Motorola Edge 40/40 Neo/Edge 2024, Edge 50/50 Pro y Edge 60/60 Fusion/60s. Estas relaciones se importan como sugerencias no validadas, no como afirmación de intercambiabilidad garantizada.

Fuentes adicionales consultadas: [Wifix Argentina — placas Samsung/Motorola por modelo y variante](https://www.wifixargentina.com.ar/placa-de-carga), [Comercial Antártica — catálogo de módulos](https://www.comercialantartica.com/shop), [Macrocell Mayorista — repuestos](https://www.macrocellmayorista.com.ar/repuestos), [Koyology — repuestos](https://koyology.com/), [i2C — pantallas y repuestos por modelo](https://www.i2cmayorista.com.ar/pantallas/), [Procel — búsqueda por modelo](https://www.procel.com.ar/buscar-por-modelo). La compatibilidad publicada por un comercio no sustituye el cotejo del código de pieza, revisión y forma física.


La migración `0008_charge_board_revision_variants.sql` representa por separado las placas de carga Samsung A10s (M15/M16) y A20s (M12/M14), y las dos presentaciones comerciales publicadas para A52. La placa A10s genérica precargada previamente se marca inactiva para evitar que recepción elija una referencia ambigua. El selector puede mostrar varias opciones para el mismo teléfono, con la instrucción de cotejar la revisión impresa en la placa retirada.


La migración `0009_reception_catalog_views.sql` incorpora las vistas `vw_recepcion_selector_modelos` y `vw_recepcion_repuestos_compatibles`. La primera entrega marca, modelo, código de fabricante y variante para el buscador de recepción. La segunda devuelve los repuestos asociados al modelo, categoría, notas de compatibilidad, estado de validación, fuentes comerciales y stock total disponible por producto. Solo expone marcas, modelos y productos activos; no crea ni modifica existencias. Las vistas usan `security_invoker` para respetar los permisos del usuario que consulta.


## 19. Criterios de integridad materializados en la migración 0020

- La reserva conserva la cantidad original; cada consumo parcial queda vinculado por `inventario_movimientos.reserva_id`. El saldo pendiente de una reserva activa es su cantidad original menos los consumos vinculados.
- El trigger de consumo bloquea la fila de reserva, comprueba el mismo producto, depósito y origen, y rechaza consumos acumulados superiores a la reserva. Esto protege el límite de la reserva; el servicio todavía debe actualizar la proyección de existencias dentro de la misma transacción.
- Una reserva liberada exige fecha y motivo. No se permite consumirla después de liberarla.
- Los movimientos confirmados son append-only: UPDATE, DELETE y TRUNCATE quedan rechazados.
- Las devoluciones deben tener origen tipado según sean de cliente o proveedor. Las cantidades de devolución deben ser positivas.
- Stock mínimo/objetivo, costos y precios de producto no aceptan valores negativos; una compatibilidad marcada como validada requiere actor y fecha.

## 20. Reglas técnicas que continúan en el servicio backend

- Reservar, consumir, liberar y actualizar `inventario_existencias` deben ejecutarse en una sola transacción; bloquear la fila de existencia y actualizar `version` evita carreras entre solicitudes concurrentes.
- La disponibilidad se calcula como físico - reservado - bloqueado. El backend debe mantener esa proyección alineada con reservas y movimientos y ofrecer una reconciliación contra el ledger.
- La expiración de reservas se procesa mediante un servicio; `vence_en` no cambia el estado automáticamente.
- La autorización administrativa de ajustes/aperturas/bajas se valida por permisos y se registra en auditoría; la base conserva motivo y actor.
- La cuarentena y la aprobación de devoluciones deben controlar el depósito y el momento en que la unidad vuelve a estar disponible.
- Los ciclos de `categorias_productos` requieren validación transaccional; no se resuelven con un CHECK de fila.

 
## 21. Requerimientos de repuestos, custodia y ubicaciones internas (migraciones 0063–0068)

La migración `0068_spare_part_relational_integrity.sql` materializa relaciones que ya utiliza el servicio de repuestos y el servicio de inventario:

- Un requerimiento de repuesto debe pertenecer a la misma sucursal de su orden y de su depósito operativo; las FK compuestas impiden cruzar sucursales.
- Cada asociación `orden_repuestos_reservas` conserva el alcance de orden, producto y depósito y debe apuntar a una reserva de ese mismo alcance y de la misma intervención. La cantidad asociada no puede superar la cantidad original reservada.
- La solicitud de compra vinculada a una necesidad debe conservar la misma sucursal y el mismo requerimiento en ambos sentidos.
- La custodia conserva inmutables reserva, orden, intervención, producto, depósito, ubicación de origen, cantidad retirada, clave idempotente y datos de retiro.
- Los movimientos asociados a una custodia deben conservar exactamente su orden, intervención, SKU y depósito. Retiro, consumo y devolución de taller usan la ubicación original de almacenamiento; la cuarentena usa una ubicación activa de cuarentena y una devolución de tipo taller del mismo producto, depósito y ubicación.
- La identidad QR (producto, depósito y token) no se reasigna. Para otro SKU o depósito se crea una ubicación nueva.
- La suma de saldos por ubicación no puede superar el saldo global en físico, reservado, bloqueado o disponible. La comprobación diferida se ejecuta tanto al modificar saldos globales como saldos por ubicación y al cambiar zona/estado de una ubicación.
- Una ubicación de cuarentena mantiene todo su físico bloqueado y disponibilidad cero. Una ubicación inactiva no puede conservar saldo.
- `orden_repuestos_historial`, `inventario_ubicaciones_historial` y `orden_repuestos_reservas` son append-only. Las correcciones se registran como nuevos eventos o movimientos, no editando asociaciones ya confirmadas.

La prueba `0041_spare_part_custody_relational_integrity.sql` usa fixtures sintéticos, casos de rechazo y `ROLLBACK`. La prueba valida las FK compuestas, el vínculo entre custodia y movimiento, la conciliación global/ubicaciones, las reglas de cuarentena y la inmutabilidad de historiales. No sustituye las pruebas de concurrencia del servicio.

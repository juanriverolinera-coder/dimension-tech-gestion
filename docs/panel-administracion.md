# Panel de administración

## Objetivo
El panel debe ofrecer una vista rápida del funcionamiento de Dimensión Tech y permitir detectar tareas pendientes, necesidades de reposición y tendencias de consumo y venta.

## Indicadores de inventario y movimiento

### Rankings de repuestos utilizados
Mostrar dos rankings independientes:
- **Más utilizados:** repuestos con mayor consumo real en reparaciones.
- **Menos utilizados:** repuestos con menor consumo real en reparaciones.

El cálculo se basa en las unidades cuyo uso fue confirmado por el técnico y quedó registrado en una orden de trabajo; las reservas no cuentan como consumo. Los productos sin movimientos en el período deben poder identificarse como tales.

Cada fila debe mostrar:
- Código y nombre del repuesto.
- Unidades utilizadas en el período seleccionado.
- Cantidad disponible y stock mínimo.
- Indicador de stock bajo, cuando corresponda.

### Rankings de productos vendidos
Mostrar dos rankings independientes:
- **Más vendidos:** productos con mayor cantidad de unidades vendidas.
- **Menos vendidos:** productos con menor cantidad de unidades vendidas.

El cálculo se basa en ventas confirmadas, descontando devoluciones registradas para obtener unidades vendidas netas. Los productos sin ventas en el período deben poder identificarse como tales.

Cada fila debe mostrar:
- Código y nombre del producto.
- Unidades vendidas netas en el período.
- Importe de ventas correspondiente.
- Existencia disponible y stock mínimo.

## Filtros y lectura de tendencias
- Permitir consultar períodos predefinidos (hoy, últimos 7 días, mes actual) y un rango de fechas personalizado.
- Mostrar por separado los rankings de repuestos utilizados y los rankings de productos vendidos; no mezclar consumos de reparaciones con ventas.
- Ordenar los rankings de mayor a menor o de menor a mayor movimiento, según corresponda.
- Facilitar la comparación de períodos para detectar aumentos o bajas de consumo y venta, cuando haya datos suficientes.
- Permitir identificar productos sin movimientos durante el período seleccionado.

## Alertas dentro del panel
- Avisos de stock bajo o sin stock, según el mínimo configurado individualmente por cada producto.
- En repuestos, calcular disponibilidad descontando las unidades reservadas.
- En accesorios, considerar las unidades disponibles para la venta.
- Los avisos se muestran dentro del panel de administración; no se define envío automático por WhatsApp.

## Permisos
Esta vista analítica corresponde al administrador, que puede consultar ambos inventarios y sus costos. Los permisos de técnicos y recepción se mantienen según lo definido en la documentación de inventarios y órdenes de trabajo.

## Criterios de registro
- El consumo de un repuesto se contabiliza cuando el técnico confirma que lo utilizó en una reparación.
- Una reserva, liberación o consulta de disponibilidad no se contabiliza como consumo.
- Una venta se contabiliza cuando queda confirmada.
- Una devolución confirmada reduce las unidades vendidas netas.
- Los movimientos deben conservar su vínculo con la orden de trabajo o la venta para poder auditar los resultados.

## Sugerencias de reposición

El panel de administración ofrecerá sugerencias para ayudar a decidir qué repuestos y accesorios conviene volver a comprar. Estas sugerencias serán informativas: **no crearán pedidos ni compras automáticamente**.

Para cada producto, el sistema tendrá en cuenta:
- Stock disponible actual y stock mínimo configurado.
- Unidades consumidas en reparaciones confirmadas, para repuestos.
- Unidades vendidas netas de devoluciones, para accesorios.
- Ritmo de consumo o venta durante el período seleccionado.
- Productos reservados y órdenes que esperan ese repuesto, cuando corresponda.
- Tiempo de reposición estimado, si el administrador lo configuró.

La sugerencia podrá mostrar:
- Producto, código y tipo de inventario.
- Stock disponible y mínimo.
- Consumo o ventas recientes.
- Motivo de la sugerencia (por ejemplo, stock bajo, alta rotación o demanda sostenida).
- Cantidad orientativa a reponer, claramente identificada como estimación.

El administrador podrá revisar la sugerencia y decidir si registra una compra. La decisión final, la carga de la compra y la entrada de mercadería seguirán siendo exclusivas del administrador.

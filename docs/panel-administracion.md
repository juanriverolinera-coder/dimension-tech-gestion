# Panel de administración

## Objetivo
El panel debe ofrecer una vista rápida del funcionamiento de Dimensión Tech y permitir detectar tareas pendientes, necesidades de reposición y tendencias de consumo y venta.

## Indicadores de inventario y movimiento

### Repuestos más utilizados
Mostrar un ranking de los repuestos con mayor consumo real en reparaciones. El cálculo se basa en las unidades cuyo uso fue confirmado por el técnico y quedó registrado en una orden de trabajo; las reservas no cuentan como consumo.

Cada fila debe mostrar:
- Código y nombre del repuesto.
- Unidades utilizadas en el período seleccionado.
- Cantidad disponible y stock mínimo.
- Indicador de stock bajo, cuando corresponda.

### Productos más vendidos
Mostrar un ranking independiente de accesorios y productos vendidos. El cálculo se basa en ventas confirmadas, descontando devoluciones registradas para evitar inflar las cantidades.

Cada fila debe mostrar:
- Código y nombre del producto.
- Unidades vendidas netas en el período.
- Importe de ventas correspondiente.
- Existencia disponible y stock mínimo.

## Filtros y lectura de tendencias
- Permitir consultar períodos predefinidos (hoy, últimos 7 días, mes actual) y un rango de fechas personalizado.
- Mostrar por separado el ranking de repuestos utilizados y el de productos vendidos; no mezclar consumos de reparaciones con ventas.
- Ordenar cada ranking de mayor a menor movimiento.
- Facilitar la comparación de períodos para detectar aumentos o bajas de consumo y venta, cuando haya datos suficientes.

## Alertas dentro del panel
- Avisos de stock bajo o sin stock, según el mínimo configurado individualmente para cada producto.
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

# Inventarios de Dimensión Tech

## Objetivo

El sistema tendrá **dos inventarios diferenciados**, porque cumplen funciones distintas y tienen movimientos diferentes:

1. **Inventario de repuestos:** piezas destinadas principalmente a diagnósticos y reparaciones de equipos.
2. **Inventario de accesorios para venta:** productos ofrecidos directamente a los clientes, como fundas, vidrios templados, cargadores, cables, auriculares y otros accesorios.

Los dos inventarios estarán disponibles desde el panel de administración, pero sus existencias, movimientos, costos y precios se controlarán por separado.

## 1. Inventario de repuestos

Cada repuesto tendrá, como mínimo:
- Código interno o SKU.
- Nombre y descripción.
- Marca, modelo o familia de equipos compatibles.
- Proveedor, si se conoce.
- Ubicación física dentro del taller.
- Costo de compra.
- Precio que se incluirá en el presupuesto al cliente.
- Existencia física.
- Cantidad reservada para órdenes.
- Cantidad disponible.
- Stock mínimo y alerta de reposición.

### Relación con las órdenes de reparación
- Al preparar un presupuesto, el sistema consulta si hay existencias suficientes, pero todavía no descuenta unidades.
- Cuando el cliente autoriza el presupuesto, el sistema puede reservar las piezas disponibles para esa orden.
- La reserva no equivale a consumo: el stock físico se descuenta cuando el técnico confirma que utilizó el repuesto.
- Si no hay unidades suficientes, se informa el faltante y la orden queda a la espera del repuesto cuando sea necesario.
- Si se cancela la reparación o ya no se necesita la pieza, se libera la reserva.
- Si se devuelve una pieza sin utilizar, se registra su devolución al inventario.
- Los repuestos utilizados durante una reparación en garantía también generan un movimiento de salida, asociado al reclamo y a la orden original.

## 2. Inventario de accesorios para venta

Cada accesorio tendrá, como mínimo:
- Código interno o SKU.
- Nombre y descripción.
- Categoría (fundas, protectores, cargadores, cables, audio, etc.).
- Marca y modelo o compatibilidad, cuando corresponda.
- Proveedor.
- Costo de compra.
- Precio de venta al público.
- Existencia física y cantidad disponible.
- Stock mínimo y alerta de reposición.
- Ubicación dentro del local.

### Movimientos de venta
- La venta confirmada descuenta las unidades del inventario de accesorios.
- Se registra fecha, producto, cantidad, precio aplicado, descuento si lo hubiera y usuario que realizó la operación.
- Deben poder registrarse devoluciones, cambios, productos fallados y ajustes de stock, dejando motivo y responsable.
- La venta de un accesorio no debe modificar el inventario de repuestos.

## 3. Movimientos y trazabilidad

Ambos inventarios tendrán un historial de movimientos que permita identificar:
- Ingreso por compra.
- Salida por uso en reparación o por venta, según el inventario.
- Reserva y liberación de reserva, para repuestos.
- Devolución.
- Ajuste por diferencia o rotura.
- Fecha y hora.
- Cantidad.
- Costo registrado cuando corresponda.
- Usuario responsable.
- Orden de trabajo o venta relacionada, cuando corresponda.

No se debe borrar un movimiento confirmado: las correcciones se realizan mediante un movimiento compensatorio o ajuste con motivo, para conservar la trazabilidad.

## 4. Alertas y consultas

El panel permitirá consultar cada inventario por separado y mostrar:
- Productos con stock disponible.
- Productos reservados.
- Productos por debajo del mínimo.
- Productos sin existencias.
- Movimientos recientes.
- Historial de entradas y salidas.
- Necesidades de reposición.

Las alertas de repuestos deben poder relacionarse con órdenes que esperan una pieza. Las alertas de accesorios deben ayudar a reponer productos de venta.

## 5. Costos y precios históricos

Los cambios futuros en el costo de compra o en el precio de venta no deben modificar operaciones anteriores. Cada orden y cada venta conservarán el costo y precio que tenían registrados al momento de la operación.

## 6. Decisiones pendientes

- Definir si un mismo artículo puede existir en ambos inventarios o si cada código pertenece exclusivamente a uno.
- Definir si se registrarán proveedores y datos de compra/factura desde la primera versión.
- Definir si las ventas de accesorios emitirán comprobante desde el sistema o solo quedarán registradas para control interno.
- Definir si se manejarán variantes (por ejemplo, color, modelo o capacidad) como productos separados.


## 7. Búsqueda simple para el técnico y preparación de materiales

Aunque existan dos inventarios separados, el técnico no debe tener que recorrer categorías o buscar manualmente entre cargadores, cables, fundas y repuestos para encontrar lo que necesita para una reparación.

La ficha de cada orden tendrá una sección **Materiales necesarios**, donde se mostrarán únicamente los artículos vinculados a ese trabajo:
- Nombre del artículo y tipo: repuesto o accesorio.
- Compatibilidad con marca y modelo del equipo.
- Cantidad necesaria.
- Cantidad disponible y, si corresponde, reservada.
- Ubicación física en el taller.
- Estado: disponible, reservado, faltante o pendiente de compra.

El sistema ofrecerá una búsqueda única por nombre, código o modelo compatible, con filtros por tipo y categoría. Así se pueden localizar artículos sin mezclar la administración de los dos inventarios.

Al preparar una reparación, el técnico podrá agregar los materiales necesarios a la orden. El sistema verificará existencias y mostrará faltantes antes de confirmar el presupuesto o comenzar el trabajo. No se reservará ni descontará stock por una simple búsqueda.

**Criterio de uso:** inventarios separados para controlar compras, existencias y movimientos; búsqueda integrada y contextual dentro de la orden para que el técnico encuentre rápidamente lo que necesita.


## 8. Acceso a inventarios según el rol

### Técnico
- Puede consultar únicamente el inventario de repuestos.
- Desde sus órdenes puede buscar repuestos compatibles, verificar disponibilidad, cantidades y ubicación.
- No puede consultar el inventario de accesorios para venta.

### Recepción
- Puede consultar ambos inventarios: repuestos y accesorios para venta.
- Puede verificar existencia, disponibilidad y **precio de venta al cliente** para informar cuánto cuesta un repuesto o accesorio.
- No puede ver el costo interno de compra que pagó el taller por los productos.
- Esta consulta no autoriza a modificar existencias, registrar compras, hacer ajustes ni confirmar salidas de stock.
- Puede consultar los precios de venta al público, pero no modificarlos ni registrar compras o entradas de mercadería.
- Las ventas y los movimientos de inventario se registrarán mediante las funciones habilitadas para ese rol, según se definan los permisos del sistema.

### Administrador
- Puede consultar y administrar ambos inventarios, sus costos, precios, movimientos, ajustes y permisos de acceso.
- Es el único rol autorizado para registrar compras y entradas de mercadería.
- Es el único rol autorizado para crear o modificar los precios de venta al público de repuestos y accesorios. Recepción puede consultar esos precios, pero no cambiarlos.

**Criterio de privacidad confirmado:** recepción ve el precio de venta al cliente, pero no el costo interno de compra del taller. El costo interno queda reservado para el administrador.


## 9. Registro de compras y entrada de mercadería

El procedimiento será el mismo para el inventario de repuestos y el inventario de accesorios. **Solo el administrador** podrá registrar compras, dar de alta productos y confirmar entradas de mercadería.

### Carga de productos recibidos
1. El administrador inicia un registro de ingreso y selecciona el inventario correspondiente: repuestos o accesorios.
2. Puede escanear el código de barras del producto para identificarlo, si tiene uno.
3. **El código de barras es opcional.** Si el producto no tiene código o no puede escanearse, el administrador podrá buscarlo por nombre o código interno, o darlo de alta manualmente.
4. El administrador ingresa la cantidad recibida de cada producto.
5. Registra los datos de la compra: proveedor, fecha, factura o comprobante y costo unitario, cuando correspondan.
6. Antes de confirmar, el sistema muestra un resumen de los productos y cantidades ingresadas.
7. Al confirmar, el sistema actualiza las existencias y guarda el movimiento en el historial.

### Identificación de productos
- El código de barras, cuando exista, sirve como medio rápido de búsqueda, pero nunca será un requisito para registrar mercadería.
- Cada producto tendrá un identificador interno obligatorio generado por el sistema, aunque no tenga código de barras.
- Si el producto ya existe, el ingreso suma la cantidad recibida a su stock; no debe crear un producto duplicado.
- Si no existe, el administrador podrá crear su ficha y luego registrar la cantidad recibida.

### Trazabilidad
Cada ingreso confirmado conservará el usuario administrador que lo registró, fecha y hora, inventario, productos, cantidades, proveedor, referencia de factura/comprobante y costos unitarios cargados. Una corrección posterior deberá quedar asentada como ajuste, sin borrar el ingreso original.


## 10. Fotografías de productos

Las fichas de repuestos y accesorios podrán incluir fotografías para facilitar su identificación visual.

- El administrador podrá tomar una foto con la cámara del celular o cargar una imagen existente al crear o editar un producto.
- Las fotos serán opcionales: ningún producto quedará impedido de ingresar al inventario por no tener imagen.
- Se podrán guardar una o varias fotos por producto, procurando que correspondan al artículo y su variante exacta.
- Las imágenes se mostrarán en la ficha del producto y en los resultados de búsqueda para ayudar a distinguir modelos, conectores, colores y presentaciones.
- La fotografía es informativa y no reemplaza el SKU ni los datos de compatibilidad.


### Escaneo desde el celular
El administrador podrá usar la cámara del celular para escanear códigos de barras durante la búsqueda de productos y la recepción de mercadería. El sistema también deberá permitir el uso de un lector externo compatible. Si el artículo no tiene código de barras, se utilizará su código interno o la búsqueda manual.


## 11. Datos principales de la ficha de inventario

Tanto repuestos como accesorios tendrán una ficha con estos datos:
- **Código local:** identificador interno único y obligatorio, asignado por el sistema.
- **Código de barras:** opcional; se podrá escanear con la cámara del celular o un lector externo.
- **Nombre del producto.**
- **Descripción breve.**
- **Cantidad:** existencia física; para repuestos también se distinguirán las unidades reservadas y disponibles.
- **Precio de compra:** costo unitario interno, visible únicamente para el administrador.
- **Precio de venta:** precio al cliente, consultable por recepción y modificable únicamente por el administrador.
- **Aviso de stock bajo:** umbral mínimo configurable por producto. El sistema avisará cuando la cantidad disponible llegue al mínimo o quede por debajo; para repuestos se tendrá en cuenta lo reservado.

El código local será obligatorio aunque el producto tenga código de barras. El código de barras no reemplaza al identificador interno.


### Configuración individual del stock mínimo
El stock mínimo se configurará **por producto**, tanto para repuestos como para accesorios. El administrador podrá establecer y modificar el umbral de cada artículo según su rotación y necesidad de reposición. El sistema generará un aviso cuando la cantidad disponible alcance o quede por debajo de ese mínimo. En repuestos, la cantidad disponible se calcula descontando las unidades reservadas; en accesorios, se considera la existencia disponible para la venta.

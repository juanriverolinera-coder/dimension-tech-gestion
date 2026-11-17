# Diccionario de datos — Compras, ventas y devoluciones comerciales

Estado: especificación relacional detallada. PostgreSQL; UUID PK; dinero NUMERIC(18,2); cantidades NUMERIC(18,4); timestamps UTC.

## A. Compras y proveedores

### 1. `proveedor_evaluaciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor_id | UUID | No | FK proveedores |
| fecha_evaluacion | DATE | No |  |
| evaluado_por | UUID | No | FK usuarios |
| calidad | SMALLINT | Sí | 1..5 |
| cumplimiento_entrega | SMALLINT | Sí | 1..5 |
| precio | SMALLINT | Sí | 1..5 |
| postventa | SMALLINT | Sí | 1..5 |
| resultado | VARCHAR(16) | No | aprobado, observado, suspendido |
| comentario | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

### 2. `solicitudes_compra`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| numero_solicitud | VARCHAR(24) | No | UNIQUE |
| sucursal_id | UUID | No | FK sucursales |
| solicitante_id | UUID | No | FK usuarios |
| estado | VARCHAR(20) | No | borrador, solicitada, cotizando, aprobada, rechazada, convertida, cancelada |
| prioridad | VARCHAR(16) | No | baja, normal, alta, urgente |
| motivo | TEXT | No |  |
| fecha_necesidad | DATE | Sí |  |
| aprobada_por | UUID | Sí | FK usuarios |
| aprobada_en | TIMESTAMPTZ | Sí | UTC |
| creado_en | TIMESTAMPTZ | No | UTC |

### 3. `solicitudes_compra_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| solicitud_compra_id | UUID | No | FK solicitudes_compra |
| producto_id | UUID | No | FK productos |
| cantidad_solicitada | NUMERIC(18,4) | No | > 0 |
| cantidad_aprobada | NUMERIC(18,4) | Sí | >= 0 |
| observaciones | TEXT | Sí |  |

### 4. `cotizaciones_compra`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| solicitud_compra_id | UUID | Sí | FK solicitudes_compra |
| proveedor_id | UUID | No | FK proveedores |
| referencia_proveedor | VARCHAR(100) | Sí |  |
| fecha_cotizacion | DATE | No |  |
| moneda | CHAR(3) | No | ISO 4217 |
| subtotal | NUMERIC(18,2) | No | >= 0 |
| impuestos | NUMERIC(18,2) | No | >= 0 |
| costo_envio | NUMERIC(18,2) | No | >= 0 |
| total | NUMERIC(18,2) | No | >= 0 |
| vigencia_hasta | DATE | Sí |  |
| archivo_id | UUID | Sí | FK archivos |
| estado | VARCHAR(16) | No | recibida, seleccionada, descartada, vencida |
| recibida_en | TIMESTAMPTZ | No | UTC |

### 5. `cotizaciones_compra_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| cotizacion_compra_id | UUID | No | FK cotizaciones_compra |
| producto_id | UUID | Sí | FK productos |
| codigo_proveedor | VARCHAR(80) | Sí |  |
| descripcion_snapshot | VARCHAR(240) | No |  |
| cantidad | NUMERIC(18,4) | No | > 0 |
| costo_unitario | NUMERIC(18,2) | No | >= 0 |
| descuento | NUMERIC(18,2) | No | >= 0 |
| impuesto | NUMERIC(18,2) | No | >= 0 |
| subtotal | NUMERIC(18,2) | No |  |

### 6. `ordenes_compra`
Una orden por proveedor; recepciones parciales y cancelaciones parciales.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| numero_orden_compra | VARCHAR(24) | No | UNIQUE |
| proveedor_id | UUID | No | FK proveedores |
| sucursal_id | UUID | No | FK sucursales |
| cotizacion_compra_id | UUID | Sí | FK cotizaciones_compra |
| estado | VARCHAR(20) | No | borrador, aprobada, enviada, parcial, recibida, cancelada, cerrada |
| moneda | CHAR(3) | No | ISO 4217 |
| subtotal | NUMERIC(18,2) | No | >= 0 |
| impuestos | NUMERIC(18,2) | No | >= 0 |
| envio | NUMERIC(18,2) | No | >= 0 |
| total | NUMERIC(18,2) | No | >= 0 |
| fecha_emision | TIMESTAMPTZ | No | UTC |
| fecha_entrega_estimada | DATE | Sí |  |
| aprobada_por | UUID | Sí | FK usuarios |
| aprobada_en | TIMESTAMPTZ | Sí | UTC |
| observaciones | TEXT | Sí |  |

### 7. `ordenes_compra_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_compra_id | UUID | No | FK ordenes_compra |
| producto_id | UUID | No | FK productos |
| descripcion_snapshot | VARCHAR(240) | No |  |
| cantidad_pedida | NUMERIC(18,4) | No | > 0 |
| cantidad_cancelada | NUMERIC(18,4) | No | Default 0 |
| costo_unitario | NUMERIC(18,2) | No | >= 0 |
| descuento_unitario | NUMERIC(18,2) | No | >= 0 |
| impuesto_unitario | NUMERIC(18,2) | No | >= 0 |
| subtotal | NUMERIC(18,2) | No |  |
| moneda | CHAR(3) | No | ISO 4217 |

### 8. `compras_recepciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| orden_compra_id | UUID | No | FK ordenes_compra |
| numero_recepcion | VARCHAR(24) | No | UNIQUE |
| deposito_id | UUID | No | FK depositos |
| remito_proveedor | VARCHAR(100) | Sí |  |
| recibido_por | UUID | No | FK usuarios |
| estado | VARCHAR(16) | No | borrador, control, confirmada, observada, anulada |
| recibida_en | TIMESTAMPTZ | No | UTC |
| confirmada_en | TIMESTAMPTZ | Sí | UTC |
| observaciones | TEXT | Sí |  |

### 9. `compras_recepciones_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| recepcion_id | UUID | No | FK compras_recepciones |
| orden_compra_detalle_id | UUID | No | FK ordenes_compra_detalles |
| cantidad_esperada | NUMERIC(18,4) | No | Snapshot |
| cantidad_recibida | NUMERIC(18,4) | No | >= 0 |
| cantidad_aceptada | NUMERIC(18,4) | No | >= 0 |
| cantidad_rechazada | NUMERIC(18,4) | No | >= 0 |
| costo_unitario_snapshot | NUMERIC(18,2) | No |  |
| movimiento_stock_id | UUID | Sí | FK inventario_movimientos |
| observaciones | TEXT | Sí |  |

### 10. `proveedor_facturas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor_id | UUID | No | FK proveedores |
| orden_compra_id | UUID | Sí | FK ordenes_compra |
| recepcion_id | UUID | Sí | FK compras_recepciones |
| tipo_comprobante | VARCHAR(16) | No | factura, nota_credito, nota_debito, recibo, otro |
| punto_venta | INTEGER | Sí |  |
| numero_comprobante | VARCHAR(32) | Sí |  |
| fecha_emision | DATE | No |  |
| fecha_vencimiento | DATE | Sí |  |
| moneda | CHAR(3) | No | ISO 4217 |
| neto | NUMERIC(18,2) | No | >= 0 |
| impuestos | NUMERIC(18,2) | No | >= 0 |
| total | NUMERIC(18,2) | No | >= 0 |
| archivo_id | UUID | Sí | FK archivos |
| estado_validacion | VARCHAR(20) | No | pendiente, conciliada, diferencia, rechazada |
| validada_por | UUID | Sí | FK usuarios |
| validada_en | TIMESTAMPTZ | Sí | UTC |
| creado_en | TIMESTAMPTZ | No | UTC |

Factura debe cotejarse con orden y recepciones; no genera stock. Unicidad del comprobante por proveedor/tipo/punto/numero cuando los datos existan.

### 11. `proveedor_pagos`
Cabecera de instrucción/operación de pago al proveedor; el hecho de fondos se registra en operaciones_pago/tesoreria.

| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor_id | UUID | No | FK proveedores |
| operacion_pago_id | UUID | Sí | FK operaciones_pago |
| estado | VARCHAR(20) | No | solicitado, aprobado, pendiente, pagado, rechazado, cancelado |
| importe | NUMERIC(18,2) | No | > 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| fecha_programada | DATE | Sí |  |
| solicitado_por | UUID | No | FK usuarios |
| aprobado_por | UUID | Sí | FK usuarios |
| confirmado_en | TIMESTAMPTZ | Sí | UTC |
| observaciones | TEXT | Sí |  |

### 12. `proveedor_pagos_aplicaciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor_pago_id | UUID | No | FK proveedor_pagos |
| proveedor_factura_id | UUID | No | FK proveedor_facturas |
| importe_aplicado | NUMERIC(18,2) | No | > 0 |
| moneda | CHAR(3) | No | ISO 4217 |
| aplicado_en | TIMESTAMPTZ | No | UTC |
| aplicado_por | UUID | No | FK usuarios |
| reversa_de_id | UUID | Sí | FK proveedor_pagos_aplicaciones |

Las aplicaciones se validan contra importe pagado y saldo de factura; pagos parciales permitidos.

## B. Ventas y POS

### 13. `ventas`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| numero_venta | VARCHAR(24) | No | UNIQUE |
| sucursal_id | UUID | No | FK sucursales |
| caja_id | UUID | No | FK cajas |
| caja_sesion_id | UUID | No | FK caja_sesiones |
| cliente_id | UUID | Sí | FK clientes; nullable para consumidor final según regla fiscal/comercial |
| vendedor_id | UUID | No | FK empleados |
| estado | VARCHAR(20) | No | carrito, suspendida, confirmada, parcialmente_pagada, pagada, anulada, devuelta_parcial, devuelta_total |
| moneda | CHAR(3) | No | ISO 4217 |
| subtotal | NUMERIC(18,2) | No | >= 0 |
| descuentos | NUMERIC(18,2) | No | >= 0 |
| impuestos | NUMERIC(18,2) | No | >= 0 |
| total | NUMERIC(18,2) | No | >= 0 |
| confirmado_en | TIMESTAMPTZ | Sí | UTC |
| confirmado_por | UUID | Sí | FK usuarios |
| anulada_en | TIMESTAMPTZ | Sí | UTC |
| motivo_anulacion | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

La venta confirmada reduce stock incluso si queda saldo a cobrar. Carrito suspendido no reduce stock. Crédito requiere aprobación y control de límite.

### 14. `ventas_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| venta_id | UUID | No | FK ventas |
| producto_id | UUID | No | FK productos |
| deposito_id | UUID | No | FK depositos |
| descripcion_snapshot | VARCHAR(240) | No |  |
| sku_snapshot | VARCHAR(48) | No |  |
| cantidad | NUMERIC(18,4) | No | > 0 |
| costo_unitario_snapshot | NUMERIC(18,2) | No | Costo al confirmar |
| precio_unitario | NUMERIC(18,2) | No |  |
| descuento_unitario | NUMERIC(18,2) | No | >= 0 |
| impuesto_unitario | NUMERIC(18,2) | No | >= 0 |
| subtotal | NUMERIC(18,2) | No |  |
| movimiento_stock_id | UUID | Sí | FK inventario_movimientos |

### 15. `promociones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(32) | No | UNIQUE |
| nombre | VARCHAR(120) | No |  |
| tipo | VARCHAR(20) | No | porcentaje, importe_fijo, precio_especial, combo |
| valor | NUMERIC(18,4) | No | >= 0 |
| moneda | CHAR(3) | Sí | Obligatoria para importe fijo |
| inicia_en | TIMESTAMPTZ | No | UTC |
| termina_en | TIMESTAMPTZ | Sí | UTC |
| reglas | JSONB | No | Condiciones acotadas, validadas por backend |
| usos_maximos | INTEGER | Sí | >= 1 |
| estado | VARCHAR(16) | No | borrador, activa, pausada, finalizada |
| creada_por | UUID | No | FK usuarios |

### 16. `ventas_descuentos`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| venta_id | UUID | No | FK ventas |
| venta_detalle_id | UUID | Sí | FK ventas_detalles |
| promocion_id | UUID | Sí | FK promociones |
| tipo | VARCHAR(20) | No | promocion, manual, comercial |
| importe | NUMERIC(18,2) | No | >= 0 |
| motivo | TEXT | Sí | Requerido para manual |
| autorizado_por | UUID | Sí | FK usuarios |
| creado_en | TIMESTAMPTZ | No | UTC |

### 17. `ventas_devoluciones`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| venta_id | UUID | No | FK ventas |
| numero_devolucion | VARCHAR(24) | No | UNIQUE |
| cliente_id | UUID | Sí | FK clientes |
| estado | VARCHAR(20) | No | solicitada, evaluacion, aprobada, rechazada, ejecutada, cancelada |
| motivo | TEXT | No |  |
| tipo_reintegro | VARCHAR(20) | No | medio_original, credito_cliente, efectivo_autorizado, otro |
| operacion_pago_id | UUID | Sí | FK operaciones_pago |
| aprobada_por | UUID | Sí | FK usuarios |
| ejecutada_en | TIMESTAMPTZ | Sí | UTC |
| creado_en | TIMESTAMPTZ | No | UTC |

### 18. `ventas_devoluciones_detalles`
| Campo | Tipo | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| devolucion_id | UUID | No | FK ventas_devoluciones |
| venta_detalle_id | UUID | No | FK ventas_detalles |
| cantidad | NUMERIC(18,4) | No | > 0 y <= cantidad neta no devuelta |
| importe_reintegrado | NUMERIC(18,2) | No | >= 0 |
| estado_producto | VARCHAR(20) | No | vendible, cuarentena, defectuoso, no_devuelto |
| movimiento_stock_id | UUID | Sí | FK inventario_movimientos |
| creado_en | TIMESTAMPTZ | No | UTC |

## C. Reglas de integridad y cierre

- Una orden de compra pertenece a un solo proveedor; cada proveedor recibe su propia orden.
- Recepciones parciales acumulan cantidades aceptadas; no se permite aceptar más que lo pendiente de orden salvo excepción.
- La factura de proveedor se concilia con orden y recepción; la factura sola no incrementa stock.
- Pago a proveedor y aplicación a factura son entidades separadas; una factura puede pagarse parcialmente y con múltiples operaciones.
- Venta confirmada tiene detalle y snapshots de SKU, descripción, costo, precio, impuestos y moneda.
- Descuentos manuales requieren permiso y motivo; los límites son configurables por rol.
- Devolución no borra venta; genera operación inversa, ajuste de cuenta corriente y movimiento de stock solo cuando el producto vuelve físicamente.
- `inventario_devoluciones` conserva FK tipadas hacia `ventas_detalles` o `compras_recepciones_detalles`; la migración 0017 valida que el origen coincida con el tipo de devolución y la prueba 0012 cubre combinaciones inválidas.
- Producto devuelto entra en cuarentena hasta inspección.
- Promociones deben tener vigencia, reglas validadas en backend y auditoría; no ejecutar fórmulas arbitrarias de JSONB.
- Venta, pago, factura y stock conservan estados independientes y se concilian por referencias.

La migración 0021 materializa los límites numéricos explícitos de cantidades e importes en compras, recepciones, ventas, descuentos manuales, devoluciones, caja y fiscalidad. Los topes entre documentos (por ejemplo, no recibir ni devolver más de lo pendiente) siguen siendo transaccionales y requieren bloqueo/validación en backend.

## D. Pendientes antes de migraciones
- Definir tratamiento exacto de impuestos por renglón y redondeos junto al módulo fiscal/contador.
- Cerrar numeración de ventas, compras, recepciones y devoluciones por sucursal/año.

- Definir si consumidor final se representa como cliente genérico canónico o cliente_id NULL según flujo fiscal; evitar crear múltiples identidades ficticias.

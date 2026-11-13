-- DIMENSION TECH — DDL inicial generado desde el diccionario maestro
-- ESTADO: BORRADOR DE DESARROLLO. No aplicar en producción sin revisión técnica.
-- Cobertura: 172 tablas, 1697 campos, FKs tipadas.
-- Las reglas de negocio que dependen de múltiples filas requieren triggers/servicios y pruebas adicionales.

BEGIN;
CREATE SCHEMA IF NOT EXISTS dimension_tech;

CREATE TABLE dimension_tech."personas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombres" VARCHAR(120) NOT NULL,
  "apellidos" VARCHAR(120) NOT NULL,
  "tipo_documento" VARCHAR(16) NOT NULL,
  "numero_documento" VARCHAR(32) NOT NULL,
  "pais_documento" CHAR(2) NOT NULL,
  "cuil" CHAR(11),
  "fecha_nacimiento" DATE,
  "email_principal" VARCHAR(254),
  "telefono_principal" VARCHAR(32),
  "telefono_alternativo" VARCHAR(32),
  "direccion_linea" VARCHAR(180),
  "localidad" VARCHAR(100),
  "provincia" VARCHAR(100),
  "codigo_postal" VARCHAR(16),
  "pais_residencia" CHAR(2),
  "observaciones" TEXT,
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL,
  "creado_por" UUID,
  "actualizado_por" UUID
);

CREATE TABLE dimension_tech."organizaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "razon_social" VARCHAR(180) NOT NULL,
  "nombre_fantasia" VARCHAR(180),
  "tipo_organizacion" VARCHAR(24) NOT NULL,
  "cuit" CHAR(11),
  "condicion_iva" VARCHAR(32),
  "email_general" VARCHAR(254),
  "telefono_general" VARCHAR(32),
  "sitio_web" VARCHAR(255),
  "direccion_linea" VARCHAR(180),
  "localidad" VARCHAR(100),
  "provincia" VARCHAR(100),
  "codigo_postal" VARCHAR(16),
  "pais" CHAR(2) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."clientes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "persona_id" UUID,
  "organizacion_id" UUID,
  "codigo_cliente" VARCHAR(24) NOT NULL,
  "origen_alta" VARCHAR(24) NOT NULL,
  "categoria" VARCHAR(24) NOT NULL,
  "limite_credito" NUMERIC(18,2) NOT NULL,
  "moneda_credito" CHAR(3) NOT NULL,
  "plazo_credito_dias" SMALLINT NOT NULL,
  "requiere_aprobacion_credito" BOOLEAN NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "motivo_estado" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL,
  "creado_por" UUID
);

CREATE TABLE dimension_tech."proveedores" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "persona_id" UUID,
  "organizacion_id" UUID,
  "codigo_proveedor" VARCHAR(24) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "condicion_pago" VARCHAR(24),
  "plazo_pago_dias" SMALLINT,
  "moneda_preferida" CHAR(3),
  "cuit_validado_en" TIMESTAMPTZ,
  "observaciones" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."proveedor_contactos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "persona_id" UUID,
  "nombre_contacto" VARCHAR(160),
  "rol_contacto" VARCHAR(48),
  "email" VARCHAR(254),
  "telefono" VARCHAR(32),
  "es_principal" BOOLEAN NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."personas_vinculadas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "persona_titular_id" UUID,
  "organizacion_titular_id" UUID,
  "persona_vinculada_id" UUID NOT NULL,
  "tipo_vinculo" VARCHAR(32) NOT NULL,
  "descripcion" VARCHAR(180),
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."autorizaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "persona_titular_id" UUID,
  "organizacion_titular_id" UUID,
  "persona_autorizada_id" UUID NOT NULL,
  "alcance" VARCHAR(32) NOT NULL,
  "valido_desde" TIMESTAMPTZ NOT NULL,
  "valido_hasta" TIMESTAMPTZ,
  "evidencia_archivo_id" UUID,
  "otorgada_por" UUID NOT NULL,
  "revocada_en" TIMESTAMPTZ,
  "revocada_por" UUID,
  "motivo_revocacion" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."autorizaciones_historial" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "autorizacion_id" UUID NOT NULL,
  "accion" VARCHAR(16) NOT NULL,
  "datos_anteriores" JSONB,
  "datos_nuevos" JSONB,
  "actor_usuario_id" UUID,
  "ocurrido_en" TIMESTAMPTZ NOT NULL,
  "motivo" TEXT
);

CREATE TABLE dimension_tech."marcas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."modelos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "marca_id" UUID NOT NULL,
  "nombre" VARCHAR(120) NOT NULL,
  "codigo_fabricante" VARCHAR(80),
  "variante" VARCHAR(80),
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tipos_equipo" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "requiere_imei" BOOLEAN NOT NULL,
  "estado" VARCHAR(16) NOT NULL
);

CREATE TABLE dimension_tech."equipos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tipo_equipo_id" UUID NOT NULL,
  "marca_id" UUID NOT NULL,
  "modelo_id" UUID,
  "fabricante_modelo_texto" VARCHAR(160),
  "color" VARCHAR(48),
  "capacidad" VARCHAR(32),
  "numero_serie" VARCHAR(100),
  "fecha_compra" DATE,
  "observaciones_tecnicas" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."identificadores_equipo" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "equipo_id" UUID NOT NULL,
  "tipo_identificador" VARCHAR(16) NOT NULL,
  "valor_cifrado" BYTEA NOT NULL,
  "valor_hash" BYTEA NOT NULL,
  "valor_mascara" VARCHAR(32) NOT NULL,
  "pais_origen" CHAR(2),
  "estado_verificacion" VARCHAR(20) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."verificaciones_identificadores" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "identificador_equipo_id" UUID NOT NULL,
  "fuente" VARCHAR(40) NOT NULL,
  "resultado" VARCHAR(20) NOT NULL,
  "referencia_consulta" VARCHAR(128),
  "consultado_en" TIMESTAMPTZ NOT NULL,
  "consultado_por" UUID,
  "evidencia_archivo_id" UUID,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."ordenes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "numero_orden" VARCHAR(20) NOT NULL,
  "secuencia_anual" BIGINT NOT NULL,
  "anio" SMALLINT NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "cliente_id" UUID NOT NULL,
  "equipo_id" UUID NOT NULL,
  "estado_orden_id" UUID NOT NULL,
  "prioridad" VARCHAR(16) NOT NULL,
  "canal_ingreso" VARCHAR(20) NOT NULL,
  "fecha_recepcion" TIMESTAMPTZ NOT NULL,
  "fecha_prometida" TIMESTAMPTZ,
  "fecha_cierre" TIMESTAMPTZ,
  "resultado_final" VARCHAR(24),
  "saldo_pendiente_snapshot" NUMERIC(18,2),
  "observaciones_generales" TEXT,
  "creado_por" UUID NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."orden_secuencias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "anio" SMALLINT NOT NULL,
  "ultimo_numero" BIGINT NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."orden_recepciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "recibido_por" UUID NOT NULL,
  "entregado_por_persona_id" UUID,
  "entregado_por_autorizacion_id" UUID,
  "falla_declarada" TEXT NOT NULL,
  "antecedentes_declarados" TEXT,
  "accesorios_declarados" TEXT,
  "patron_bloqueo_declarado" BOOLEAN NOT NULL,
  "consentimiento_diagnostico" BOOLEAN NOT NULL,
  "consentimiento_datos" BOOLEAN NOT NULL,
  "condiciones_aceptadas_version" VARCHAR(32) NOT NULL,
  "firma_archivo_id" UUID,
  "firmado_en" TIMESTAMPTZ,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."orden_elementos_recibidos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "tipo_elemento" VARCHAR(32) NOT NULL,
  "descripcion" VARCHAR(180) NOT NULL,
  "cantidad" NUMERIC(10,2) NOT NULL,
  "estado_recibido" VARCHAR(24) NOT NULL,
  "observaciones" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."orden_condiciones_fisicas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "zona" VARCHAR(32) NOT NULL,
  "condicion" VARCHAR(24) NOT NULL,
  "detalle" TEXT,
  "evidencia_archivo_id" UUID,
  "registrado_por" UUID NOT NULL,
  "registrado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."estados_orden" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(64) NOT NULL,
  "orden_visual" SMALLINT NOT NULL,
  "es_final" BOOLEAN NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."orden_estados_historial" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "estado_anterior_id" UUID,
  "estado_nuevo_id" UUID NOT NULL,
  "actor_usuario_id" UUID,
  "motivo" TEXT,
  "ocurrido_en" TIMESTAMPTZ NOT NULL,
  "correlacion_id" UUID
);

CREATE TABLE dimension_tech."orden_intervenciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "tipo_intervencion" VARCHAR(32) NOT NULL,
  "descripcion" TEXT NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "prioridad" VARCHAR(16) NOT NULL,
  "inicio_estimado" TIMESTAMPTZ,
  "fin_estimado" TIMESTAMPTZ,
  "iniciada_en" TIMESTAMPTZ,
  "completada_en" TIMESTAMPTZ,
  "creado_por" UUID NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."intervencion_participantes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "intervencion_id" UUID NOT NULL,
  "empleado_id" UUID NOT NULL,
  "funcion" VARCHAR(20) NOT NULL,
  "asignado_por" UUID NOT NULL,
  "asignado_en" TIMESTAMPTZ NOT NULL,
  "desasignado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."intervencion_periodos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "intervencion_id" UUID NOT NULL,
  "empleado_id" UUID NOT NULL,
  "inicio_en" TIMESTAMPTZ NOT NULL,
  "fin_en" TIMESTAMPTZ,
  "tipo_periodo" VARCHAR(20) NOT NULL,
  "motivo" TEXT
);

CREATE TABLE dimension_tech."presupuestos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "numero_presupuesto" VARCHAR(24) NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "version_actual_id" UUID,
  "creado_por" UUID NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."presupuesto_versiones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "presupuesto_id" UUID NOT NULL,
  "numero_version" INTEGER NOT NULL,
  "tarifa_id" UUID,
  "moneda" CHAR(3) NOT NULL,
  "subtotal_repuestos" NUMERIC(18,2) NOT NULL,
  "subtotal_mano_obra" NUMERIC(18,2) NOT NULL,
  "descuentos" NUMERIC(18,2) NOT NULL,
  "impuestos" NUMERIC(18,2) NOT NULL,
  "total" NUMERIC(18,2) NOT NULL,
  "vigencia_hasta" TIMESTAMPTZ,
  "condiciones" TEXT,
  "snapshot_costos_precios" JSONB NOT NULL,
  "creada_por" UUID NOT NULL,
  "creada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."presupuesto_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "presupuesto_version_id" UUID NOT NULL,
  "tipo_detalle" VARCHAR(20) NOT NULL,
  "producto_id" UUID,
  "tarifa_id" UUID,
  "descripcion_snapshot" VARCHAR(240) NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "costo_unitario_snapshot" NUMERIC(18,2),
  "precio_unitario" NUMERIC(18,2) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL,
  "garantia_dias" SMALLINT,
  "orden_visual" SMALLINT NOT NULL
);

CREATE TABLE dimension_tech."autorizaciones_presupuesto" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "presupuesto_version_id" UUID NOT NULL,
  "cliente_id" UUID NOT NULL,
  "persona_que_responde_id" UUID,
  "autorizacion_id" UUID,
  "resultado" VARCHAR(16) NOT NULL,
  "canal" VARCHAR(20) NOT NULL,
  "evidencia_archivo_id" UUID,
  "mensaje_externo_id" UUID,
  "respondido_en" TIMESTAMPTZ NOT NULL,
  "registrado_por" UUID
);

CREATE TABLE dimension_tech."catalogo_pruebas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(120) NOT NULL,
  "descripcion" TEXT,
  "categoria" VARCHAR(32) NOT NULL,
  "obligatoria_por_defecto" BOOLEAN NOT NULL,
  "activa" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."controles_calidad" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "intervencion_id" UUID,
  "tipo_control" VARCHAR(16) NOT NULL,
  "resultado_general" VARCHAR(16) NOT NULL,
  "tecnico_revisor_id" UUID NOT NULL,
  "excepcion_aprobada_por" UUID,
  "motivo_excepcion" TEXT,
  "iniciado_en" TIMESTAMPTZ NOT NULL,
  "finalizado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."resultados_pruebas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "control_calidad_id" UUID NOT NULL,
  "catalogo_prueba_id" UUID NOT NULL,
  "resultado" VARCHAR(20) NOT NULL,
  "obligatorio_en_este_caso" BOOLEAN NOT NULL,
  "observaciones" TEXT,
  "evidencia_archivo_id" UUID,
  "probado_por" UUID NOT NULL,
  "probado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."orden_trabajos_externos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "autorizado_por" UUID NOT NULL,
  "alcance" TEXT NOT NULL,
  "costo_acordado" NUMERIC(18,2),
  "moneda" CHAR(3),
  "estado" VARCHAR(20) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."trabajos_externos_movimientos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "trabajo_externo_id" UUID NOT NULL,
  "tipo_movimiento" VARCHAR(20) NOT NULL,
  "ocurrido_en" TIMESTAMPTZ NOT NULL,
  "registrado_por" UUID NOT NULL,
  "detalle" TEXT,
  "evidencia_archivo_id" UUID
);

CREATE TABLE dimension_tech."orden_entregas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "entregado_a_persona_id" UUID NOT NULL,
  "autorizacion_id" UUID,
  "verificacion_identidad" VARCHAR(20) NOT NULL,
  "verificado_por" UUID NOT NULL,
  "pago_saldo_verificado" BOOLEAN NOT NULL,
  "excepcion_cierre" BOOLEAN NOT NULL,
  "excepcion_aprobada_por" UUID,
  "motivo_excepcion" TEXT,
  "firma_archivo_id" UUID,
  "acta_archivo_id" UUID,
  "entregado_en" TIMESTAMPTZ NOT NULL,
  "cerrado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."orden_documentos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "archivo_id" UUID NOT NULL,
  "tipo_documento" VARCHAR(32) NOT NULL,
  "agregado_por" UUID NOT NULL,
  "agregado_en" TIMESTAMPTZ NOT NULL,
  "descripcion" TEXT
);

CREATE TABLE dimension_tech."orden_credenciales_temporales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_id" UUID NOT NULL,
  "tipo_credencial" VARCHAR(16) NOT NULL,
  "valor_cifrado" BYTEA NOT NULL,
  "clave_referencia" VARCHAR(128) NOT NULL,
  "consentimiento_registrado" BOOLEAN NOT NULL,
  "acceso_restringido" BOOLEAN NOT NULL,
  "recibido_por" UUID NOT NULL,
  "recibido_en" TIMESTAMPTZ NOT NULL,
  "eliminado_en" TIMESTAMPTZ,
  "eliminado_por" UUID,
  "motivo_eliminacion" VARCHAR(32)
);

CREATE TABLE dimension_tech."casos_garantia" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_original_id" UUID NOT NULL,
  "orden_nueva_id" UUID,
  "cliente_id" UUID NOT NULL,
  "tipo_reclamo" VARCHAR(24) NOT NULL,
  "descripcion" TEXT NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "dentro_plazo_comercial" BOOLEAN NOT NULL,
  "decision" VARCHAR(20),
  "decidido_por" UUID,
  "motivo_decision" TEXT,
  "recibido_en" TIMESTAMPTZ NOT NULL,
  "resuelto_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."categorias_productos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "categoria_padre_id" UUID,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "descripcion" TEXT,
  "orden_visual" SMALLINT NOT NULL,
  "activa" BOOLEAN NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."marcas_productos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "activa" BOOLEAN NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."productos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sku" VARCHAR(48) NOT NULL,
  "codigo_interno" VARCHAR(48),
  "nombre" VARCHAR(180) NOT NULL,
  "descripcion" TEXT,
  "categoria_id" UUID NOT NULL,
  "marca_producto_id" UUID,
  "tipo_producto" VARCHAR(24) NOT NULL,
  "unidad_medida" VARCHAR(16) NOT NULL,
  "controla_stock" BOOLEAN NOT NULL,
  "permite_stock_negativo" BOOLEAN NOT NULL,
  "requiere_numero_serie" BOOLEAN NOT NULL,
  "codigo_barras_principal" VARCHAR(64),
  "costo_referencia_actual" NUMERIC(18,2),
  "moneda_costo_referencia" CHAR(3),
  "precio_venta_actual" NUMERIC(18,2),
  "moneda_precio_venta" CHAR(3),
  "stock_minimo" NUMERIC(18,4) NOT NULL,
  "stock_objetivo" NUMERIC(18,4),
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."productos_compatibilidades" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "producto_id" UUID NOT NULL,
  "modelo_id" UUID NOT NULL,
  "tipo_compatibilidad" VARCHAR(20) NOT NULL,
  "observaciones" TEXT,
  "validado" BOOLEAN NOT NULL,
  "validado_por" UUID,
  "validado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."productos_codigos_proveedor" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "producto_id" UUID NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "codigo_proveedor" VARCHAR(80) NOT NULL,
  "descripcion_proveedor" VARCHAR(180),
  "codigo_barras" VARCHAR(64),
  "activo" BOOLEAN NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."depositos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "tipo" VARCHAR(20) NOT NULL,
  "permite_venta" BOOLEAN NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."inventario_existencias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "producto_id" UUID NOT NULL,
  "deposito_id" UUID NOT NULL,
  "cantidad_fisica" NUMERIC(18,4) NOT NULL,
  "cantidad_reservada" NUMERIC(18,4) NOT NULL,
  "cantidad_bloqueada" NUMERIC(18,4) NOT NULL,
  "cantidad_disponible" NUMERIC(18,4) NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL,
  "version" BIGINT NOT NULL
);

CREATE TABLE dimension_tech."inventario_movimientos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "producto_id" UUID NOT NULL,
  "deposito_id" UUID NOT NULL,
  "tipo_movimiento" VARCHAR(32) NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "sentido" VARCHAR(8) NOT NULL,
  "costo_unitario_snapshot" NUMERIC(18,2),
  "moneda_costo" CHAR(3),
  "orden_id" UUID,
  "venta_detalle_id" UUID,
  "compra_recepcion_detalle_id" UUID,
  "inventario_devolucion_id" UUID,
  "motivo_ajuste" TEXT,
  "referencia" VARCHAR(100),
  "movimiento_relacionado_id" UUID,
  "confirmado_por" UUID,
  "confirmado_en" TIMESTAMPTZ NOT NULL,
  "idempotencia" VARCHAR(128)
);

CREATE TABLE dimension_tech."inventario_reservas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "producto_id" UUID NOT NULL,
  "deposito_id" UUID NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "orden_id" UUID,
  "venta_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "reservada_por" UUID NOT NULL,
  "reservada_en" TIMESTAMPTZ NOT NULL,
  "vence_en" TIMESTAMPTZ,
  "liberada_en" TIMESTAMPTZ,
  "motivo_liberacion" TEXT
);

CREATE TABLE dimension_tech."proveedor_listas_precios" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "nombre_lista" VARCHAR(120),
  "fecha_lista" DATE NOT NULL,
  "recibida_en" TIMESTAMPTZ NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "vigencia_desde" DATE,
  "vigencia_hasta" DATE,
  "fuente" VARCHAR(24) NOT NULL,
  "archivo_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "aprobada_por" UUID,
  "aprobada_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."proveedor_listas_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "lista_precio_id" UUID NOT NULL,
  "producto_id" UUID,
  "codigo_proveedor" VARCHAR(80),
  "descripcion_origen" VARCHAR(240) NOT NULL,
  "costo_unitario" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "cantidad_minima" NUMERIC(18,4),
  "observacion" TEXT,
  "resultado_vinculacion" VARCHAR(20) NOT NULL
);

CREATE TABLE dimension_tech."productos_costos_historial" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "producto_id" UUID NOT NULL,
  "proveedor_id" UUID,
  "lista_detalle_id" UUID,
  "tipo_costo" VARCHAR(20) NOT NULL,
  "costo_unitario" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "fecha_costo" DATE NOT NULL,
  "vigente_desde" TIMESTAMPTZ NOT NULL,
  "vigente_hasta" TIMESTAMPTZ,
  "es_proveedor_referencia" BOOLEAN NOT NULL,
  "motivo_ajuste" TEXT,
  "registrado_por" UUID,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."inventarios_conteos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "deposito_id" UUID NOT NULL,
  "tipo_conteo" VARCHAR(20) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "iniciado_en" TIMESTAMPTZ NOT NULL,
  "cerrado_en" TIMESTAMPTZ,
  "iniciado_por" UUID NOT NULL,
  "aprobado_por" UUID,
  "motivo" TEXT
);

CREATE TABLE dimension_tech."inventarios_conteos_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "conteo_id" UUID NOT NULL,
  "producto_id" UUID NOT NULL,
  "cantidad_sistema_snapshot" NUMERIC(18,4) NOT NULL,
  "cantidad_contada" NUMERIC(18,4),
  "diferencia" NUMERIC(18,4),
  "contado_por" UUID,
  "contado_en" TIMESTAMPTZ,
  "observaciones" TEXT,
  "movimiento_ajuste_id" UUID
);

CREATE TABLE dimension_tech."inventario_devoluciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tipo_devolucion" VARCHAR(20) NOT NULL,
  "venta_detalle_id" UUID,
  "recepcion_compra_detalle_id" UUID,
  "producto_id" UUID NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "motivo" TEXT NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "resolucion" VARCHAR(24),
  "deposito_cuarentena_id" UUID,
  "movimiento_stock_id" UUID,
  "creado_por" UUID NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "resuelto_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."proveedor_evaluaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "fecha_evaluacion" DATE NOT NULL,
  "evaluado_por" UUID NOT NULL,
  "calidad" SMALLINT,
  "cumplimiento_entrega" SMALLINT,
  "precio" SMALLINT,
  "postventa" SMALLINT,
  "resultado" VARCHAR(16) NOT NULL,
  "comentario" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."solicitudes_compra" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "numero_solicitud" VARCHAR(24) NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "solicitante_id" UUID NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "prioridad" VARCHAR(16) NOT NULL,
  "motivo" TEXT NOT NULL,
  "fecha_necesidad" DATE,
  "aprobada_por" UUID,
  "aprobada_en" TIMESTAMPTZ,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."solicitudes_compra_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "solicitud_compra_id" UUID NOT NULL,
  "producto_id" UUID NOT NULL,
  "cantidad_solicitada" NUMERIC(18,4) NOT NULL,
  "cantidad_aprobada" NUMERIC(18,4),
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."cotizaciones_compra" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "solicitud_compra_id" UUID,
  "proveedor_id" UUID NOT NULL,
  "referencia_proveedor" VARCHAR(100),
  "fecha_cotizacion" DATE NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL,
  "impuestos" NUMERIC(18,2) NOT NULL,
  "costo_envio" NUMERIC(18,2) NOT NULL,
  "total" NUMERIC(18,2) NOT NULL,
  "vigencia_hasta" DATE,
  "archivo_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "recibida_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."cotizaciones_compra_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "cotizacion_compra_id" UUID NOT NULL,
  "producto_id" UUID,
  "codigo_proveedor" VARCHAR(80),
  "descripcion_snapshot" VARCHAR(240) NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "costo_unitario" NUMERIC(18,2) NOT NULL,
  "descuento" NUMERIC(18,2) NOT NULL,
  "impuesto" NUMERIC(18,2) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL
);

CREATE TABLE dimension_tech."ordenes_compra" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "numero_orden_compra" VARCHAR(24) NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "cotizacion_compra_id" UUID,
  "estado" VARCHAR(20) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL,
  "impuestos" NUMERIC(18,2) NOT NULL,
  "envio" NUMERIC(18,2) NOT NULL,
  "total" NUMERIC(18,2) NOT NULL,
  "fecha_emision" TIMESTAMPTZ NOT NULL,
  "fecha_entrega_estimada" DATE,
  "aprobada_por" UUID,
  "aprobada_en" TIMESTAMPTZ,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."ordenes_compra_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_compra_id" UUID NOT NULL,
  "producto_id" UUID NOT NULL,
  "descripcion_snapshot" VARCHAR(240) NOT NULL,
  "cantidad_pedida" NUMERIC(18,4) NOT NULL,
  "cantidad_cancelada" NUMERIC(18,4) NOT NULL,
  "costo_unitario" NUMERIC(18,2) NOT NULL,
  "descuento_unitario" NUMERIC(18,2) NOT NULL,
  "impuesto_unitario" NUMERIC(18,2) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL
);

CREATE TABLE dimension_tech."compras_recepciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "orden_compra_id" UUID NOT NULL,
  "numero_recepcion" VARCHAR(24) NOT NULL,
  "deposito_id" UUID NOT NULL,
  "remito_proveedor" VARCHAR(100),
  "recibido_por" UUID NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "recibida_en" TIMESTAMPTZ NOT NULL,
  "confirmada_en" TIMESTAMPTZ,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."compras_recepciones_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "recepcion_id" UUID NOT NULL,
  "orden_compra_detalle_id" UUID NOT NULL,
  "cantidad_esperada" NUMERIC(18,4) NOT NULL,
  "cantidad_recibida" NUMERIC(18,4) NOT NULL,
  "cantidad_aceptada" NUMERIC(18,4) NOT NULL,
  "cantidad_rechazada" NUMERIC(18,4) NOT NULL,
  "costo_unitario_snapshot" NUMERIC(18,2) NOT NULL,
  "movimiento_stock_id" UUID,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."proveedor_facturas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "orden_compra_id" UUID,
  "recepcion_id" UUID,
  "tipo_comprobante" VARCHAR(16) NOT NULL,
  "punto_venta" INTEGER,
  "numero_comprobante" VARCHAR(32),
  "fecha_emision" DATE NOT NULL,
  "fecha_vencimiento" DATE,
  "moneda" CHAR(3) NOT NULL,
  "neto" NUMERIC(18,2) NOT NULL,
  "impuestos" NUMERIC(18,2) NOT NULL,
  "total" NUMERIC(18,2) NOT NULL,
  "archivo_id" UUID,
  "estado_validacion" VARCHAR(20) NOT NULL,
  "validada_por" UUID,
  "validada_en" TIMESTAMPTZ,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."proveedor_pagos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor_id" UUID NOT NULL,
  "operacion_pago_id" UUID,
  "estado" VARCHAR(20) NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "fecha_programada" DATE,
  "solicitado_por" UUID NOT NULL,
  "aprobado_por" UUID,
  "confirmado_en" TIMESTAMPTZ,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."proveedor_pagos_aplicaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor_pago_id" UUID NOT NULL,
  "proveedor_factura_id" UUID NOT NULL,
  "importe_aplicado" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "aplicado_en" TIMESTAMPTZ NOT NULL,
  "aplicado_por" UUID NOT NULL,
  "reversa_de_id" UUID
);

CREATE TABLE dimension_tech."ventas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "numero_venta" VARCHAR(24) NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "caja_id" UUID NOT NULL,
  "caja_sesion_id" UUID NOT NULL,
  "cliente_id" UUID,
  "vendedor_id" UUID NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL,
  "descuentos" NUMERIC(18,2) NOT NULL,
  "impuestos" NUMERIC(18,2) NOT NULL,
  "total" NUMERIC(18,2) NOT NULL,
  "confirmado_en" TIMESTAMPTZ,
  "confirmado_por" UUID,
  "anulada_en" TIMESTAMPTZ,
  "motivo_anulacion" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."ventas_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "venta_id" UUID NOT NULL,
  "producto_id" UUID NOT NULL,
  "deposito_id" UUID NOT NULL,
  "descripcion_snapshot" VARCHAR(240) NOT NULL,
  "sku_snapshot" VARCHAR(48) NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "costo_unitario_snapshot" NUMERIC(18,2) NOT NULL,
  "precio_unitario" NUMERIC(18,2) NOT NULL,
  "descuento_unitario" NUMERIC(18,2) NOT NULL,
  "impuesto_unitario" NUMERIC(18,2) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL,
  "movimiento_stock_id" UUID
);

CREATE TABLE dimension_tech."promociones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(120) NOT NULL,
  "tipo" VARCHAR(20) NOT NULL,
  "valor" NUMERIC(18,4) NOT NULL,
  "moneda" CHAR(3),
  "inicia_en" TIMESTAMPTZ NOT NULL,
  "termina_en" TIMESTAMPTZ,
  "reglas" JSONB NOT NULL,
  "usos_maximos" INTEGER,
  "estado" VARCHAR(16) NOT NULL,
  "creada_por" UUID NOT NULL
);

CREATE TABLE dimension_tech."ventas_descuentos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "venta_id" UUID NOT NULL,
  "venta_detalle_id" UUID,
  "promocion_id" UUID,
  "tipo" VARCHAR(20) NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "motivo" TEXT,
  "autorizado_por" UUID,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."ventas_devoluciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "venta_id" UUID NOT NULL,
  "numero_devolucion" VARCHAR(24) NOT NULL,
  "cliente_id" UUID,
  "estado" VARCHAR(20) NOT NULL,
  "motivo" TEXT NOT NULL,
  "tipo_reintegro" VARCHAR(20) NOT NULL,
  "operacion_pago_id" UUID,
  "aprobada_por" UUID,
  "ejecutada_en" TIMESTAMPTZ,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."ventas_devoluciones_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "devolucion_id" UUID NOT NULL,
  "venta_detalle_id" UUID NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "importe_reintegrado" NUMERIC(18,2) NOT NULL,
  "estado_producto" VARCHAR(20) NOT NULL,
  "movimiento_stock_id" UUID,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."agenda_eventos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "tipo_evento" VARCHAR(24) NOT NULL,
  "titulo" VARCHAR(160) NOT NULL,
  "descripcion" TEXT,
  "inicio_en" TIMESTAMPTZ NOT NULL,
  "fin_en" TIMESTAMPTZ NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "orden_id" UUID,
  "tarea_id" UUID,
  "cliente_id" UUID,
  "creado_por" UUID NOT NULL,
  "cancelado_por" UUID,
  "motivo_cancelacion" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."agenda_participantes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "evento_id" UUID NOT NULL,
  "empleado_id" UUID,
  "usuario_id" UUID,
  "rol" VARCHAR(20) NOT NULL,
  "respuesta" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."agenda_recursos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "tipo" VARCHAR(24) NOT NULL,
  "capacidad" SMALLINT NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."categorias_tareas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "color_ui" VARCHAR(16),
  "activa" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."tareas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "categoria_id" UUID,
  "titulo" VARCHAR(180) NOT NULL,
  "descripcion" TEXT,
  "estado" VARCHAR(20) NOT NULL,
  "prioridad" VARCHAR(16) NOT NULL,
  "vence_en" TIMESTAMPTZ,
  "orden_id" UUID,
  "venta_id" UUID,
  "orden_compra_id" UUID,
  "responsable_id" UUID,
  "creada_por" UUID NOT NULL,
  "completada_en" TIMESTAMPTZ,
  "cancelada_en" TIMESTAMPTZ,
  "motivo_cancelacion" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tarea_participantes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tarea_id" UUID NOT NULL,
  "empleado_id" UUID NOT NULL,
  "funcion" VARCHAR(20) NOT NULL,
  "asignado_por" UUID NOT NULL,
  "asignado_en" TIMESTAMPTZ NOT NULL,
  "finalizado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."tarea_comentarios" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tarea_id" UUID NOT NULL,
  "autor_usuario_id" UUID NOT NULL,
  "comentario" TEXT NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tarea_historial" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tarea_id" UUID NOT NULL,
  "accion" VARCHAR(24) NOT NULL,
  "valor_anterior" JSONB,
  "valor_nuevo" JSONB,
  "actor_usuario_id" UUID NOT NULL,
  "ocurrido_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tarea_adjuntos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tarea_id" UUID NOT NULL,
  "archivo_id" UUID NOT NULL,
  "agregado_por" UUID NOT NULL,
  "agregado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tarea_plantillas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre" VARCHAR(120) NOT NULL,
  "descripcion" TEXT,
  "categoria_id" UUID,
  "checklist" JSONB NOT NULL,
  "activa" BOOLEAN NOT NULL,
  "creada_por" UUID NOT NULL
);

CREATE TABLE dimension_tech."tarea_recurrencias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tarea_plantilla_id" UUID NOT NULL,
  "regla_rrule" VARCHAR(500) NOT NULL,
  "zona_horaria" VARCHAR(64) NOT NULL,
  "inicia_en" TIMESTAMPTZ NOT NULL,
  "termina_en" TIMESTAMPTZ,
  "activa" BOOLEAN NOT NULL,
  "creada_por" UUID NOT NULL
);

CREATE TABLE dimension_tech."recordatorios" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID,
  "empleado_id" UUID,
  "tarea_id" UUID,
  "evento_id" UUID,
  "programado_en" TIMESTAMPTZ NOT NULL,
  "canal" VARCHAR(16) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "enviado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."canales_comunicacion" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."cuentas_comunicacion" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "canal_id" UUID NOT NULL,
  "sucursal_id" UUID,
  "proveedor" VARCHAR(40) NOT NULL,
  "identificador_externo" VARCHAR(128),
  "referencia_secreto" VARCHAR(128),
  "estado" VARCHAR(16) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."conversaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "canal_id" UUID NOT NULL,
  "cuenta_comunicacion_id" UUID NOT NULL,
  "cliente_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "asignado_usuario_id" UUID,
  "iniciada_en" TIMESTAMPTZ NOT NULL,
  "ultima_actividad_en" TIMESTAMPTZ NOT NULL,
  "ventana_servicio_hasta" TIMESTAMPTZ,
  "referencia_externa" VARCHAR(160)
);

CREATE TABLE dimension_tech."conversacion_participantes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "conversacion_id" UUID NOT NULL,
  "persona_id" UUID,
  "usuario_id" UUID,
  "direccion" VARCHAR(16) NOT NULL,
  "identificador_canal" VARCHAR(160),
  "agregado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."mensajes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "conversacion_id" UUID NOT NULL,
  "canal_id" UUID NOT NULL,
  "mensaje_padre_id" UUID,
  "direccion" VARCHAR(12) NOT NULL,
  "tipo_mensaje" VARCHAR(20) NOT NULL,
  "contenido" TEXT,
  "plantilla_id" UUID,
  "estado" VARCHAR(20) NOT NULL,
  "id_externo" VARCHAR(160),
  "enviado_por" UUID,
  "enviado_en" TIMESTAMPTZ,
  "recibido_en" TIMESTAMPTZ,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."mensajes_adjuntos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "mensaje_id" UUID NOT NULL,
  "archivo_id" UUID NOT NULL,
  "tipo_mime" VARCHAR(120) NOT NULL,
  "nombre_archivo" VARCHAR(180) NOT NULL,
  "checksum_sha256" CHAR(64) NOT NULL
);

CREATE TABLE dimension_tech."plantillas_mensajes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "canal_id" UUID NOT NULL,
  "codigo" VARCHAR(48) NOT NULL,
  "nombre" VARCHAR(120) NOT NULL,
  "categoria_proveedor" VARCHAR(24),
  "idioma" VARCHAR(12) NOT NULL,
  "contenido" TEXT NOT NULL,
  "variables_esquema" JSONB NOT NULL,
  "aprobacion_proveedor" VARCHAR(20) NOT NULL,
  "activa" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."automatizaciones_mensajes" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre" VARCHAR(120) NOT NULL,
  "evento_origen" VARCHAR(40) NOT NULL,
  "plantilla_id" UUID NOT NULL,
  "activa" BOOLEAN NOT NULL,
  "requiere_revision" BOOLEAN NOT NULL,
  "creada_por" UUID NOT NULL
);

CREATE TABLE dimension_tech."mensajes_envios" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "mensaje_id" UUID NOT NULL,
  "cuenta_comunicacion_id" UUID NOT NULL,
  "clave_idempotencia" VARCHAR(128) NOT NULL,
  "intento" SMALLINT NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "costo_estimado" NUMERIC(18,4),
  "moneda" CHAR(3),
  "respuesta_proveedor" JSONB,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."mensajes_respuestas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "mensaje_id" UUID NOT NULL,
  "mensaje_respuesta_id" UUID NOT NULL,
  "presupuesto_version_id" UUID,
  "resultado" VARCHAR(16),
  "interpretacion" VARCHAR(16) NOT NULL,
  "validado_por" UUID,
  "validado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."consentimientos_comunicacion" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "cliente_id" UUID NOT NULL,
  "canal_id" UUID NOT NULL,
  "finalidad" VARCHAR(24) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "evidencia" VARCHAR(180),
  "otorgado_en" TIMESTAMPTZ,
  "revocado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."costos_mensajeria" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "cuenta_comunicacion_id" UUID NOT NULL,
  "mensaje_envio_id" UUID,
  "categoria" VARCHAR(24) NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "costo" NUMERIC(18,4) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "periodo" DATE NOT NULL,
  "fuente" VARCHAR(24) NOT NULL
);

CREATE TABLE dimension_tech."areas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "activa" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."puestos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "area_id" UUID NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "descripcion" TEXT,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."empleados" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "persona_id" UUID NOT NULL,
  "legajo" VARCHAR(24) NOT NULL,
  "fecha_ingreso" DATE NOT NULL,
  "fecha_egreso" DATE,
  "estado_laboral" VARCHAR(20) NOT NULL,
  "tipo_contratacion" VARCHAR(24),
  "contacto_emergencia" VARCHAR(180),
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."asignaciones_laborales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "area_id" UUID NOT NULL,
  "puesto_id" UUID NOT NULL,
  "supervisor_empleado_id" UUID,
  "jornada" VARCHAR(24),
  "vigente_desde" DATE NOT NULL,
  "vigente_hasta" DATE,
  "motivo_cambio" TEXT
);

CREATE TABLE dimension_tech."historial_remuneraciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "importe_bruto_referencial" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "periodicidad" VARCHAR(16) NOT NULL,
  "vigente_desde" DATE NOT NULL,
  "vigente_hasta" DATE,
  "aprobado_por" UUID NOT NULL,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."conceptos_remunerativos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "tipo" VARCHAR(20) NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."solicitudes_licencias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "tipo_licencia" VARCHAR(32) NOT NULL,
  "fecha_desde" DATE NOT NULL,
  "fecha_hasta" DATE NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "solicitada_en" TIMESTAMPTZ NOT NULL,
  "decidida_por" UUID,
  "decidida_en" TIMESTAMPTZ,
  "motivo" TEXT
);

CREATE TABLE dimension_tech."saldos_licencias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "tipo_licencia" VARCHAR(32) NOT NULL,
  "periodo" VARCHAR(9) NOT NULL,
  "dias_asignados" NUMERIC(8,2) NOT NULL,
  "dias_consumidos" NUMERIC(8,2) NOT NULL,
  "dias_disponibles" NUMERIC(8,2) NOT NULL,
  "calculado_en" TIMESTAMPTZ NOT NULL,
  "regla_aplicada" VARCHAR(80) NOT NULL
);

CREATE TABLE dimension_tech."movimientos_licencias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "tipo_licencia" VARCHAR(32) NOT NULL,
  "cantidad_dias" NUMERIC(8,2) NOT NULL,
  "tipo_movimiento" VARCHAR(20) NOT NULL,
  "solicitud_licencia_id" UUID,
  "motivo" TEXT,
  "creado_por" UUID NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."adelantos_empleados" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "fecha_solicitud" DATE NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "aprobado_por" UUID,
  "pago_empleado_id" UUID,
  "periodo_compensacion" VARCHAR(7),
  "motivo" TEXT
);

CREATE TABLE dimension_tech."pagos_empleados" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "operacion_pago_id" UUID,
  "periodo" VARCHAR(7) NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "fecha_pago" TIMESTAMPTZ,
  "estado" VARCHAR(16) NOT NULL,
  "aprobado_por" UUID,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."documentos_empleados" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "empleado_id" UUID NOT NULL,
  "archivo_id" UUID NOT NULL,
  "tipo_documento" VARCHAR(32) NOT NULL,
  "confidencialidad" VARCHAR(16) NOT NULL,
  "fecha_documento" DATE,
  "cargado_por" UUID NOT NULL,
  "cargado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."reportes_definiciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(48) NOT NULL,
  "nombre" VARCHAR(140) NOT NULL,
  "descripcion" TEXT,
  "modulo" VARCHAR(32) NOT NULL,
  "consulta_versionada" TEXT NOT NULL,
  "parametros_esquema" JSONB NOT NULL,
  "activa" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."reportes_permisos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "reporte_id" UUID NOT NULL,
  "rol_id" UUID NOT NULL,
  "alcance_sucursal" BOOLEAN NOT NULL,
  "permite_exportar" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."reportes_filtros_guardados" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "reporte_id" UUID NOT NULL,
  "usuario_id" UUID NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "filtros" JSONB NOT NULL,
  "compartido" BOOLEAN NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."reportes_ejecuciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "reporte_id" UUID NOT NULL,
  "usuario_id" UUID NOT NULL,
  "parametros_snapshot" JSONB NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "iniciada_en" TIMESTAMPTZ NOT NULL,
  "finalizada_en" TIMESTAMPTZ,
  "filas_resultado" BIGINT,
  "error_saneado" TEXT
);

CREATE TABLE dimension_tech."reportes_exportaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "ejecucion_id" UUID NOT NULL,
  "formato" VARCHAR(8) NOT NULL,
  "archivo_id" UUID NOT NULL,
  "generado_por" UUID NOT NULL,
  "generado_en" TIMESTAMPTZ NOT NULL,
  "expira_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."metricas_diarias" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "fecha" DATE NOT NULL,
  "metrica_codigo" VARCHAR(48) NOT NULL,
  "dimension" JSONB NOT NULL,
  "valor" NUMERIC(20,4) NOT NULL,
  "moneda" CHAR(3),
  "calculado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."metricas_mensuales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "periodo" DATE NOT NULL,
  "metrica_codigo" VARCHAR(48) NOT NULL,
  "dimension" JSONB NOT NULL,
  "valor" NUMERIC(20,4) NOT NULL,
  "moneda" CHAR(3),
  "calculado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."metas_comerciales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "metrica_codigo" VARCHAR(48) NOT NULL,
  "periodo_desde" DATE NOT NULL,
  "periodo_hasta" DATE NOT NULL,
  "valor_objetivo" NUMERIC(20,4) NOT NULL,
  "moneda" CHAR(3),
  "creado_por" UUID NOT NULL,
  "aprobado_por" UUID,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."metas_resultados" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "meta_id" UUID NOT NULL,
  "valor_real" NUMERIC(20,4) NOT NULL,
  "calculado_en" TIMESTAMPTZ NOT NULL,
  "fuente_version" VARCHAR(32) NOT NULL
);

CREATE TABLE dimension_tech."roles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(40) NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "descripcion" TEXT,
  "nivel" SMALLINT NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."permisos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(100) NOT NULL,
  "modulo" VARCHAR(40) NOT NULL,
  "accion" VARCHAR(40) NOT NULL,
  "recurso" VARCHAR(60) NOT NULL,
  "descripcion" TEXT
);

CREATE TABLE dimension_tech."rol_permisos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "rol_id" UUID NOT NULL,
  "permiso_id" UUID NOT NULL,
  "alcance" VARCHAR(20) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."usuarios" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "persona_id" UUID NOT NULL,
  "empleado_id" UUID,
  "email_login" VARCHAR(254) NOT NULL,
  "hash_credencial" TEXT NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "mfa_obligatorio" BOOLEAN NOT NULL,
  "ultimo_acceso_en" TIMESTAMPTZ,
  "credencial_actualizada_en" TIMESTAMPTZ NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."usuario_roles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID NOT NULL,
  "rol_id" UUID NOT NULL,
  "sucursal_id" UUID,
  "asignado_por" UUID NOT NULL,
  "asignado_en" TIMESTAMPTZ NOT NULL,
  "revocado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."usuario_permisos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID NOT NULL,
  "permiso_id" UUID NOT NULL,
  "efecto" VARCHAR(8) NOT NULL,
  "sucursal_id" UUID,
  "asignado_por" UUID NOT NULL,
  "asignado_en" TIMESTAMPTZ NOT NULL,
  "vence_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."dispositivos_acceso" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID NOT NULL,
  "identificador_hash" BYTEA NOT NULL,
  "nombre" VARCHAR(100),
  "plataforma" VARCHAR(20) NOT NULL,
  "confianza" VARCHAR(16) NOT NULL,
  "registrado_en" TIMESTAMPTZ NOT NULL,
  "ultimo_acceso_en" TIMESTAMPTZ,
  "revocado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."sesiones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID NOT NULL,
  "token_hash" BYTEA NOT NULL,
  "dispositivo_id" UUID,
  "creada_en" TIMESTAMPTZ NOT NULL,
  "expira_en" TIMESTAMPTZ NOT NULL,
  "revocada_en" TIMESTAMPTZ,
  "ip_hash" BYTEA,
  "motivo_revocacion" VARCHAR(32)
);

CREATE TABLE dimension_tech."intentos_acceso" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "identificador_login_hash" BYTEA NOT NULL,
  "usuario_id" UUID,
  "resultado" VARCHAR(16) NOT NULL,
  "ocurrido_en" TIMESTAMPTZ NOT NULL,
  "origen_hash" BYTEA
);

CREATE TABLE dimension_tech."auditoria_eventos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "actor_usuario_id" UUID,
  "accion" VARCHAR(64) NOT NULL,
  "modulo" VARCHAR(40) NOT NULL,
  "entidad" VARCHAR(80) NOT NULL,
  "entidad_id" UUID,
  "resultado" VARCHAR(16) NOT NULL,
  "motivo" TEXT,
  "datos_antes" JSONB,
  "datos_despues" JSONB,
  "dispositivo_id" UUID,
  "correlacion_id" UUID,
  "ocurrido_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."incidentes_seguridad" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tipo" VARCHAR(40) NOT NULL,
  "severidad" VARCHAR(16) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "detectado_en" TIMESTAMPTZ NOT NULL,
  "reportado_por" UUID,
  "responsable_id" UUID,
  "descripcion" TEXT NOT NULL,
  "resolucion" TEXT,
  "cerrado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."configuraciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "clave" VARCHAR(120) NOT NULL,
  "modulo" VARCHAR(40) NOT NULL,
  "valor" JSONB NOT NULL,
  "tipo_dato" VARCHAR(16) NOT NULL,
  "sensible" BOOLEAN NOT NULL,
  "vigente_desde" TIMESTAMPTZ NOT NULL,
  "vigente_hasta" TIMESTAMPTZ,
  "actualizado_por" UUID NOT NULL
);

CREATE TABLE dimension_tech."configuracion_historial" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "configuracion_id" UUID NOT NULL,
  "valor_anterior" JSONB,
  "valor_nuevo" JSONB NOT NULL,
  "motivo" TEXT NOT NULL,
  "actor_usuario_id" UUID NOT NULL,
  "ocurrido_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."preferencias_usuario" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID NOT NULL,
  "clave" VARCHAR(80) NOT NULL,
  "valor" JSONB NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."alertas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "modulo" VARCHAR(40) NOT NULL,
  "tipo" VARCHAR(48) NOT NULL,
  "severidad" VARCHAR(16) NOT NULL,
  "titulo" VARCHAR(160) NOT NULL,
  "detalle" TEXT,
  "orden_id" UUID,
  "venta_id" UUID,
  "tarea_id" UUID,
  "agenda_evento_id" UUID,
  "cliente_id" UUID,
  "producto_id" UUID,
  "comprobante_fiscal_id" UUID,
  "empleado_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "asignada_a" UUID,
  "creada_en" TIMESTAMPTZ NOT NULL,
  "resuelta_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."notificaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "usuario_id" UUID NOT NULL,
  "tipo" VARCHAR(40) NOT NULL,
  "titulo" VARCHAR(160) NOT NULL,
  "cuerpo" TEXT,
  "orden_id" UUID,
  "venta_id" UUID,
  "tarea_id" UUID,
  "agenda_evento_id" UUID,
  "cliente_id" UUID,
  "producto_id" UUID,
  "comprobante_fiscal_id" UUID,
  "empleado_id" UUID,
  "leida_en" TIMESTAMPTZ,
  "creada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."copias_seguridad" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tipo" VARCHAR(20) NOT NULL,
  "ubicacion_referencia" VARCHAR(255) NOT NULL,
  "checksum_sha256" CHAR(64) NOT NULL,
  "cifrada" BOOLEAN NOT NULL,
  "tamano_bytes" BIGINT NOT NULL,
  "iniciada_en" TIMESTAMPTZ NOT NULL,
  "completada_en" TIMESTAMPTZ,
  "estado" VARCHAR(16) NOT NULL,
  "verificada_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."pruebas_restauracion" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "copia_seguridad_id" UUID NOT NULL,
  "entorno" VARCHAR(32) NOT NULL,
  "iniciada_en" TIMESTAMPTZ NOT NULL,
  "finalizada_en" TIMESTAMPTZ,
  "resultado" VARCHAR(16) NOT NULL,
  "rto_minutos" INTEGER,
  "rpo_minutos" INTEGER,
  "observaciones" TEXT,
  "ejecutada_por" UUID NOT NULL
);

CREATE TABLE dimension_tech."cajas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "moneda_base" CHAR(3) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "requiere_apertura" BOOLEAN NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."puestos_pos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "caja_id" UUID NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "dispositivo_id" UUID,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."caja_sesiones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "caja_id" UUID NOT NULL,
  "puesto_pos_id" UUID NOT NULL,
  "abierta_por" UUID NOT NULL,
  "abierta_en" TIMESTAMPTZ NOT NULL,
  "fondo_inicial" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "cerrada_en" TIMESTAMPTZ,
  "cierre_id" UUID
);

CREATE TABLE dimension_tech."caja_turnos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "caja_sesion_id" UUID NOT NULL,
  "empleado_id" UUID NOT NULL,
  "inicio_en" TIMESTAMPTZ NOT NULL,
  "fin_en" TIMESTAMPTZ,
  "estado" VARCHAR(16) NOT NULL,
  "confirmado_por" UUID
);

CREATE TABLE dimension_tech."caja_entregas_turno" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "caja_sesion_id" UUID NOT NULL,
  "turno_origen_id" UUID NOT NULL,
  "turno_destino_id" UUID NOT NULL,
  "importe_declarado" NUMERIC(18,2) NOT NULL,
  "importe_contado" NUMERIC(18,2) NOT NULL,
  "diferencia" NUMERIC(18,2) NOT NULL,
  "entregado_por" UUID NOT NULL,
  "recibido_por" UUID NOT NULL,
  "entregado_en" TIMESTAMPTZ NOT NULL,
  "observaciones" TEXT
);

CREATE TABLE dimension_tech."caja_cierres" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "caja_sesion_id" UUID NOT NULL,
  "tipo_cierre" VARCHAR(16) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "saldo_teorico" NUMERIC(18,2) NOT NULL,
  "saldo_contado" NUMERIC(18,2) NOT NULL,
  "diferencia" NUMERIC(18,2) NOT NULL,
  "cerrado_por" UUID NOT NULL,
  "cerrado_en" TIMESTAMPTZ NOT NULL,
  "aprobado_por" UUID,
  "motivo_diferencia" TEXT
);

CREATE TABLE dimension_tech."caja_cierres_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "cierre_id" UUID NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "medio_pago_id" UUID NOT NULL,
  "saldo_teorico" NUMERIC(18,2) NOT NULL,
  "saldo_contado" NUMERIC(18,2) NOT NULL,
  "diferencia" NUMERIC(18,2) NOT NULL
);

CREATE TABLE dimension_tech."medios_pago" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "proveedor" VARCHAR(32),
  "requiere_confirmacion" BOOLEAN NOT NULL,
  "afecta_caja_fisica" BOOLEAN NOT NULL,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."gastos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "categoria" VARCHAR(40) NOT NULL,
  "descripcion" VARCHAR(240) NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "operacion_pago_id" UUID,
  "proveedor_id" UUID,
  "comprobante_archivo_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "solicitado_por" UUID NOT NULL,
  "aprobado_por" UUID,
  "fecha_gasto" DATE NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tesoreria_cuentas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID,
  "codigo" VARCHAR(32) NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "tipo" VARCHAR(20) NOT NULL,
  "proveedor" VARCHAR(32),
  "moneda" CHAR(3) NOT NULL,
  "identificador_externo" VARCHAR(128),
  "referencia_secreto" VARCHAR(128),
  "activa" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."tipos_cambio" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "moneda_origen" CHAR(3) NOT NULL,
  "moneda_destino" CHAR(3) NOT NULL,
  "tasa" NUMERIC(18,6) NOT NULL,
  "fuente" VARCHAR(48) NOT NULL,
  "fecha_vigencia" DATE NOT NULL,
  "consultado_en" TIMESTAMPTZ NOT NULL,
  "es_override" BOOLEAN NOT NULL,
  "aprobado_por" UUID,
  "motivo_override" TEXT
);

CREATE TABLE dimension_tech."configuracion_fiscal" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "organizacion_id" UUID NOT NULL,
  "cuit_emisor" CHAR(11) NOT NULL,
  "regimen" VARCHAR(24) NOT NULL,
  "ambiente" VARCHAR(16) NOT NULL,
  "moneda_base" CHAR(3) NOT NULL,
  "vigente_desde" DATE NOT NULL,
  "vigente_hasta" DATE,
  "referencia_certificado" VARCHAR(128),
  "estado" VARCHAR(16) NOT NULL,
  "configurada_por" UUID NOT NULL,
  "creada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."puntos_venta_fiscales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "configuracion_fiscal_id" UUID NOT NULL,
  "numero_punto_venta" INTEGER NOT NULL,
  "modalidad" VARCHAR(20) NOT NULL,
  "ambiente" VARCHAR(16) NOT NULL,
  "vigente_desde" DATE NOT NULL,
  "vigente_hasta" DATE,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."receptores_fiscales_snapshot" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "comprobante_fiscal_id" UUID NOT NULL,
  "tipo_documento" VARCHAR(16) NOT NULL,
  "numero_documento" VARCHAR(32),
  "razon_social" VARCHAR(180),
  "condicion_iva" VARCHAR(32) NOT NULL,
  "domicilio_fiscal" VARCHAR(240),
  "fuente_condicion_iva" VARCHAR(32),
  "consultado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."comprobantes_fiscales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "venta_id" UUID,
  "orden_id" UUID,
  "configuracion_fiscal_id" UUID NOT NULL,
  "punto_venta_fiscal_id" UUID NOT NULL,
  "tipo_comprobante" VARCHAR(8) NOT NULL,
  "numero_comprobante" BIGINT,
  "fecha_emision" DATE NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "tipo_cambio" NUMERIC(18,6),
  "neto" NUMERIC(18,2) NOT NULL,
  "exento" NUMERIC(18,2) NOT NULL,
  "no_gravado" NUMERIC(18,2) NOT NULL,
  "impuestos" NUMERIC(18,2) NOT NULL,
  "total" NUMERIC(18,2) NOT NULL,
  "estado" VARCHAR(24) NOT NULL,
  "cae" VARCHAR(20),
  "cae_vencimiento" DATE,
  "qr_datos" JSONB,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "autorizado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."comprobantes_fiscales_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "comprobante_fiscal_id" UUID NOT NULL,
  "producto_id" UUID,
  "descripcion" VARCHAR(240) NOT NULL,
  "cantidad" NUMERIC(18,4) NOT NULL,
  "unidad_medida" VARCHAR(16),
  "precio_unitario" NUMERIC(18,2) NOT NULL,
  "bonificacion" NUMERIC(18,2) NOT NULL,
  "alicuota_iva" NUMERIC(6,3),
  "importe_iva" NUMERIC(18,2) NOT NULL,
  "subtotal" NUMERIC(18,2) NOT NULL
);

CREATE TABLE dimension_tech."solicitudes_fiscales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "comprobante_fiscal_id" UUID NOT NULL,
  "servicio" VARCHAR(24) NOT NULL,
  "ambiente" VARCHAR(16) NOT NULL,
  "numero_intento" SMALLINT NOT NULL,
  "request_saneado" JSONB NOT NULL,
  "response_saneada" JSONB,
  "estado" VARCHAR(24) NOT NULL,
  "codigo_error" VARCHAR(40),
  "detalle_error" TEXT,
  "iniciada_en" TIMESTAMPTZ NOT NULL,
  "finalizada_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."comprobantes_relaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "comprobante_origen_id" UUID NOT NULL,
  "comprobante_relacionado_id" UUID NOT NULL,
  "tipo_relacion" VARCHAR(20) NOT NULL,
  "motivo" TEXT,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."controladores_fiscales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "punto_venta_fiscal_id" UUID NOT NULL,
  "fabricante" VARCHAR(80) NOT NULL,
  "modelo" VARCHAR(80) NOT NULL,
  "numero_serie" VARCHAR(100) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "instalado_en" DATE,
  "retirado_en" DATE
);

CREATE TABLE dimension_tech."configuracion_integraciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor" VARCHAR(40) NOT NULL,
  "producto" VARCHAR(40) NOT NULL,
  "ambiente" VARCHAR(16) NOT NULL,
  "cuenta_externa_ref" VARCHAR(128),
  "referencia_secreto" VARCHAR(128),
  "endpoint_base" VARCHAR(255),
  "estado" VARCHAR(16) NOT NULL,
  "configurada_por" UUID,
  "creada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."integraciones_terminales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "configuracion_integracion_id" UUID NOT NULL,
  "sucursal_id" UUID NOT NULL,
  "caja_id" UUID NOT NULL,
  "terminal_id_externo" VARCHAR(128) NOT NULL,
  "pos_id_externo" VARCHAR(128),
  "store_id_externo" VARCHAR(128),
  "modelo" VARCHAR(48),
  "operating_mode" VARCHAR(24),
  "estado_vinculacion" VARCHAR(16) NOT NULL,
  "verificado_en" TIMESTAMPTZ,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."integraciones_rrhh" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor" VARCHAR(80) NOT NULL,
  "ambiente" VARCHAR(16) NOT NULL,
  "cuenta_externa_ref" VARCHAR(128),
  "referencia_secreto" VARCHAR(128),
  "estado" VARCHAR(16) NOT NULL,
  "creada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."integraciones_rrhh_mapeos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "integracion_rrhh_id" UUID NOT NULL,
  "entidad_local" VARCHAR(48) NOT NULL,
  "campo_local" VARCHAR(64) NOT NULL,
  "campo_externo" VARCHAR(64) NOT NULL,
  "regla_transformacion" JSONB,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."integraciones_rrhh_envios" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "integracion_rrhh_id" UUID NOT NULL,
  "periodo" VARCHAR(7) NOT NULL,
  "payload_saneado" JSONB NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "referencia_externa" VARCHAR(128),
  "enviado_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."integraciones_rrhh_respuestas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "envio_id" UUID NOT NULL,
  "resultado" VARCHAR(16) NOT NULL,
  "respuesta_saneada" JSONB NOT NULL,
  "recibida_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."integraciones_rrhh_errores" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "envio_id" UUID NOT NULL,
  "codigo" VARCHAR(48),
  "detalle_saneado" TEXT NOT NULL,
  "resuelto_en" TIMESTAMPTZ,
  "resuelto_por" UUID
);

CREATE TABLE dimension_tech."archivos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "nombre_original" VARCHAR(180) NOT NULL,
  "mime_type" VARCHAR(120) NOT NULL,
  "tamano_bytes" BIGINT NOT NULL,
  "checksum_sha256" CHAR(64) NOT NULL,
  "storage_key" VARCHAR(255) NOT NULL,
  "clasificacion" VARCHAR(24) NOT NULL,
  "subido_por" UUID NOT NULL,
  "subido_en" TIMESTAMPTZ NOT NULL,
  "eliminado_logico_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."outbox_eventos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "dispositivo_id" UUID NOT NULL,
  "usuario_id" UUID NOT NULL,
  "evento_tipo" VARCHAR(64) NOT NULL,
  "orden_id" UUID,
  "tarea_id" UUID,
  "agenda_evento_id" UUID,
  "clave_idempotencia" VARCHAR(128) NOT NULL,
  "payload_saneado" JSONB NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "sincronizado_en" TIMESTAMPTZ,
  "estado" VARCHAR(16) NOT NULL,
  "detalle_conflicto" TEXT
);

CREATE TABLE dimension_tech."sucursales" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "organizacion_id" UUID NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(100) NOT NULL,
  "tipo" VARCHAR(20) NOT NULL,
  "direccion_linea" VARCHAR(180),
  "localidad" VARCHAR(100),
  "provincia" VARCHAR(100),
  "codigo_postal" VARCHAR(16),
  "pais" CHAR(2) NOT NULL,
  "telefono" VARCHAR(32),
  "email" VARCHAR(254),
  "zona_horaria" VARCHAR(64) NOT NULL,
  "estado" VARCHAR(16) NOT NULL,
  "creada_en" TIMESTAMPTZ NOT NULL,
  "actualizada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tarifas" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "codigo" VARCHAR(24) NOT NULL,
  "nombre" VARCHAR(80) NOT NULL,
  "descripcion" TEXT,
  "moneda" CHAR(3) NOT NULL,
  "formula_tipo" VARCHAR(24) NOT NULL,
  "formula_config" JSONB NOT NULL,
  "vigente_desde" DATE NOT NULL,
  "vigente_hasta" DATE,
  "es_predeterminada" BOOLEAN NOT NULL,
  "activa" BOOLEAN NOT NULL,
  "creada_por" UUID NOT NULL,
  "creada_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."tarifas_detalles" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tarifa_id" UUID NOT NULL,
  "codigo_trabajo" VARCHAR(48) NOT NULL,
  "descripcion" VARCHAR(160) NOT NULL,
  "tipo_equipo_id" UUID,
  "marca_id" UUID,
  "modelo_id" UUID,
  "importe" NUMERIC(18,2),
  "porcentaje" NUMERIC(8,4),
  "minimo" NUMERIC(18,2),
  "maximo" NUMERIC(18,2),
  "vigente_desde" DATE NOT NULL,
  "vigente_hasta" DATE,
  "activo" BOOLEAN NOT NULL
);

CREATE TABLE dimension_tech."transferencias_tesoreria" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "cuenta_origen_id" UUID NOT NULL,
  "cuenta_destino_id" UUID NOT NULL,
  "importe_origen" NUMERIC(18,2) NOT NULL,
  "moneda_origen" CHAR(3) NOT NULL,
  "importe_destino" NUMERIC(18,2) NOT NULL,
  "moneda_destino" CHAR(3) NOT NULL,
  "tipo_cambio_id" UUID,
  "estado" VARCHAR(16) NOT NULL,
  "referencia" VARCHAR(128),
  "movimiento_salida_id" UUID,
  "movimiento_entrada_id" UUID,
  "creada_por" UUID NOT NULL,
  "creada_en" TIMESTAMPTZ NOT NULL,
  "confirmada_en" TIMESTAMPTZ
);

CREATE TABLE dimension_tech."operaciones_pago" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tipo_operacion" VARCHAR(32) NOT NULL,
  "estado" VARCHAR(24) NOT NULL,
  "medio_pago_id" UUID,
  "cuenta_tesoreria_id" UUID,
  "terminal_operacion_id" UUID,
  "proveedor" VARCHAR(32) NOT NULL,
  "ambiente" VARCHAR(12) NOT NULL,
  "cuenta_proveedor_ref" VARCHAR(128),
  "id_externo" VARCHAR(128),
  "referencia_interna" VARCHAR(64) NOT NULL,
  "clave_idempotencia" VARCHAR(128),
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "iniciado_en" TIMESTAMPTZ NOT NULL,
  "confirmado_en" TIMESTAMPTZ,
  "creado_por" UUID,
  "creado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."documentos_cuenta_corriente" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "tipo" VARCHAR(24) NOT NULL,
  "cliente_id" UUID,
  "proveedor_id" UUID,
  "venta_id" UUID,
  "orden_id" UUID,
  "proveedor_factura_id" UUID,
  "numero_documento" VARCHAR(32) NOT NULL,
  "creado_por" UUID,
  "documento_relacionado_id" UUID,
  "fecha_emision" DATE NOT NULL,
  "fecha_vencimiento" DATE,
  "importe_original" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "estado" VARCHAR(20) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."pagos_aplicaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "operacion_pago_id" UUID NOT NULL,
  "documento_cuenta_corriente_id" UUID NOT NULL,
  "importe_aplicado_pago" NUMERIC(18,2) NOT NULL,
  "moneda_pago" CHAR(3) NOT NULL,
  "importe_aplicado_documento" NUMERIC(18,2) NOT NULL,
  "moneda_documento" CHAR(3) NOT NULL,
  "tipo_cambio_snapshot" NUMERIC(18,6),
  "aplicado_en" TIMESTAMPTZ NOT NULL,
  "aplicado_por" UUID NOT NULL,
  "reversa_de_id" UUID
);

CREATE TABLE dimension_tech."tesoreria_movimientos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "cuenta_tesoreria_id" UUID NOT NULL,
  "operacion_pago_id" UUID,
  "transferencia_id" UUID,
  "tipo_movimiento" VARCHAR(32) NOT NULL,
  "sentido" VARCHAR(8) NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "fecha_hora" TIMESTAMPTZ NOT NULL,
  "referencia_externa" VARCHAR(128),
  "movimiento_reversa_id" UUID,
  "creado_por" UUID NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

CREATE TABLE dimension_tech."terminal_operaciones" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "integracion_terminal_id" UUID NOT NULL,
  "proveedor" VARCHAR(32) NOT NULL,
  "ambiente" VARCHAR(12) NOT NULL,
  "orden_externa_id" VARCHAR(128),
  "terminal_id_externo" VARCHAR(128),
  "referencia_externa" VARCHAR(64) NOT NULL,
  "clave_idempotencia" VARCHAR(128) NOT NULL,
  "importe" NUMERIC(18,2) NOT NULL,
  "moneda" CHAR(3) NOT NULL,
  "estado" VARCHAR(24) NOT NULL,
  "expira_en" TIMESTAMPTZ,
  "solicitado_en" TIMESTAMPTZ NOT NULL,
  "actualizado_en" TIMESTAMPTZ NOT NULL,
  "request_saneado" JSONB NOT NULL,
  "response_saneada" JSONB
);

CREATE TABLE dimension_tech."webhook_eventos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "proveedor" VARCHAR(32) NOT NULL,
  "cuenta_proveedor_ref" VARCHAR(128),
  "id_evento_externo" VARCHAR(160) NOT NULL,
  "tipo_evento" VARCHAR(80) NOT NULL,
  "recurso_externo_id" VARCHAR(160),
  "firma_valida" BOOLEAN NOT NULL,
  "recibido_en" TIMESTAMPTZ NOT NULL,
  "procesado_en" TIMESTAMPTZ,
  "estado_procesamiento" VARCHAR(20) NOT NULL,
  "intentos" INTEGER NOT NULL,
  "error_saneado" TEXT,
  "payload_saneado" JSONB
);

CREATE TABLE dimension_tech."caja_movimientos" (
  "id" UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "caja_id" UUID NOT NULL,
  "caja_sesion_id" UUID NOT NULL,
  "tesoreria_movimiento_id" UUID NOT NULL,
  "tipo_movimiento" VARCHAR(32) NOT NULL,
  "creado_en" TIMESTAMPTZ NOT NULL
);

ALTER TABLE dimension_tech."personas" ADD CONSTRAINT "fk_personas_creado_por_1" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."personas" ADD CONSTRAINT "fk_personas_actualizado_por_2" FOREIGN KEY ("actualizado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."clientes" ADD CONSTRAINT "fk_clientes_persona_id_3" FOREIGN KEY ("persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."clientes" ADD CONSTRAINT "fk_clientes_organizacion_id_4" FOREIGN KEY ("organizacion_id") REFERENCES dimension_tech."organizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."clientes" ADD CONSTRAINT "fk_clientes_creado_por_5" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedores" ADD CONSTRAINT "fk_proveedores_persona_id_6" FOREIGN KEY ("persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedores" ADD CONSTRAINT "fk_proveedores_organizacion_id_7" FOREIGN KEY ("organizacion_id") REFERENCES dimension_tech."organizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_contactos" ADD CONSTRAINT "fk_proveedor_contactos_proveedor_id_8" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_contactos" ADD CONSTRAINT "fk_proveedor_contactos_persona_id_9" FOREIGN KEY ("persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."personas_vinculadas" ADD CONSTRAINT "fk_personas_vinculadas_persona_titular_id_10" FOREIGN KEY ("persona_titular_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."personas_vinculadas" ADD CONSTRAINT "fk_personas_vinculadas_organizacion_titular_i_11" FOREIGN KEY ("organizacion_titular_id") REFERENCES dimension_tech."organizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."personas_vinculadas" ADD CONSTRAINT "fk_personas_vinculadas_persona_vinculada_id_12" FOREIGN KEY ("persona_vinculada_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones" ADD CONSTRAINT "fk_autorizaciones_persona_titular_id_13" FOREIGN KEY ("persona_titular_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones" ADD CONSTRAINT "fk_autorizaciones_organizacion_titular_i_14" FOREIGN KEY ("organizacion_titular_id") REFERENCES dimension_tech."organizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones" ADD CONSTRAINT "fk_autorizaciones_persona_autorizada_id_15" FOREIGN KEY ("persona_autorizada_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones" ADD CONSTRAINT "fk_autorizaciones_evidencia_archivo_id_16" FOREIGN KEY ("evidencia_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones" ADD CONSTRAINT "fk_autorizaciones_otorgada_por_17" FOREIGN KEY ("otorgada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones" ADD CONSTRAINT "fk_autorizaciones_revocada_por_18" FOREIGN KEY ("revocada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_historial" ADD CONSTRAINT "fk_autorizaciones_histori_autorizacion_id_19" FOREIGN KEY ("autorizacion_id") REFERENCES dimension_tech."autorizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_historial" ADD CONSTRAINT "fk_autorizaciones_histori_actor_usuario_id_20" FOREIGN KEY ("actor_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."modelos" ADD CONSTRAINT "fk_modelos_marca_id_21" FOREIGN KEY ("marca_id") REFERENCES dimension_tech."marcas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."equipos" ADD CONSTRAINT "fk_equipos_tipo_equipo_id_22" FOREIGN KEY ("tipo_equipo_id") REFERENCES dimension_tech."tipos_equipo" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."equipos" ADD CONSTRAINT "fk_equipos_marca_id_23" FOREIGN KEY ("marca_id") REFERENCES dimension_tech."marcas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."equipos" ADD CONSTRAINT "fk_equipos_modelo_id_24" FOREIGN KEY ("modelo_id") REFERENCES dimension_tech."modelos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."identificadores_equipo" ADD CONSTRAINT "fk_identificadores_equipo_equipo_id_25" FOREIGN KEY ("equipo_id") REFERENCES dimension_tech."equipos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."verificaciones_identificadores" ADD CONSTRAINT "fk_verificaciones_identif_identificador_equipo_i_26" FOREIGN KEY ("identificador_equipo_id") REFERENCES dimension_tech."identificadores_equipo" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."verificaciones_identificadores" ADD CONSTRAINT "fk_verificaciones_identif_consultado_por_27" FOREIGN KEY ("consultado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."verificaciones_identificadores" ADD CONSTRAINT "fk_verificaciones_identif_evidencia_archivo_id_28" FOREIGN KEY ("evidencia_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_ordenes_numero_orden_1" ON dimension_tech."ordenes" ("numero_orden");

ALTER TABLE dimension_tech."ordenes" ADD CONSTRAINT "fk_ordenes_sucursal_id_29" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes" ADD CONSTRAINT "fk_ordenes_cliente_id_30" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes" ADD CONSTRAINT "fk_ordenes_equipo_id_31" FOREIGN KEY ("equipo_id") REFERENCES dimension_tech."equipos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes" ADD CONSTRAINT "fk_ordenes_estado_orden_id_32" FOREIGN KEY ("estado_orden_id") REFERENCES dimension_tech."estados_orden" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes" ADD CONSTRAINT "fk_ordenes_creado_por_33" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_secuencias" ADD CONSTRAINT "fk_orden_secuencias_sucursal_id_34" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_recepciones" ADD CONSTRAINT "fk_orden_recepciones_orden_id_35" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_orden_recepciones_orden_id_2" ON dimension_tech."orden_recepciones" ("orden_id");

ALTER TABLE dimension_tech."orden_recepciones" ADD CONSTRAINT "fk_orden_recepciones_recibido_por_36" FOREIGN KEY ("recibido_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_recepciones" ADD CONSTRAINT "fk_orden_recepciones_entregado_por_persona__37" FOREIGN KEY ("entregado_por_persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_recepciones" ADD CONSTRAINT "fk_orden_recepciones_entregado_por_autoriza_38" FOREIGN KEY ("entregado_por_autorizacion_id") REFERENCES dimension_tech."autorizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_recepciones" ADD CONSTRAINT "fk_orden_recepciones_firma_archivo_id_39" FOREIGN KEY ("firma_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_elementos_recibidos" ADD CONSTRAINT "fk_orden_elementos_recibi_orden_id_40" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_condiciones_fisicas" ADD CONSTRAINT "fk_orden_condiciones_fisi_orden_id_41" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_condiciones_fisicas" ADD CONSTRAINT "fk_orden_condiciones_fisi_evidencia_archivo_id_42" FOREIGN KEY ("evidencia_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_condiciones_fisicas" ADD CONSTRAINT "fk_orden_condiciones_fisi_registrado_por_43" FOREIGN KEY ("registrado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_estados_orden_codigo_3" ON dimension_tech."estados_orden" ("codigo");

ALTER TABLE dimension_tech."orden_estados_historial" ADD CONSTRAINT "fk_orden_estados_historia_orden_id_44" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_estados_historial" ADD CONSTRAINT "fk_orden_estados_historia_estado_anterior_id_45" FOREIGN KEY ("estado_anterior_id") REFERENCES dimension_tech."estados_orden" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_estados_historial" ADD CONSTRAINT "fk_orden_estados_historia_estado_nuevo_id_46" FOREIGN KEY ("estado_nuevo_id") REFERENCES dimension_tech."estados_orden" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_estados_historial" ADD CONSTRAINT "fk_orden_estados_historia_actor_usuario_id_47" FOREIGN KEY ("actor_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_intervenciones" ADD CONSTRAINT "fk_orden_intervenciones_orden_id_48" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_intervenciones" ADD CONSTRAINT "fk_orden_intervenciones_creado_por_49" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."intervencion_participantes" ADD CONSTRAINT "fk_intervencion_participa_intervencion_id_50" FOREIGN KEY ("intervencion_id") REFERENCES dimension_tech."orden_intervenciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."intervencion_participantes" ADD CONSTRAINT "fk_intervencion_participa_empleado_id_51" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."intervencion_participantes" ADD CONSTRAINT "fk_intervencion_participa_asignado_por_52" FOREIGN KEY ("asignado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."intervencion_periodos" ADD CONSTRAINT "fk_intervencion_periodos_intervencion_id_53" FOREIGN KEY ("intervencion_id") REFERENCES dimension_tech."orden_intervenciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."intervencion_periodos" ADD CONSTRAINT "fk_intervencion_periodos_empleado_id_54" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuestos" ADD CONSTRAINT "fk_presupuestos_orden_id_55" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuestos" ADD CONSTRAINT "fk_presupuestos_version_actual_id_56" FOREIGN KEY ("version_actual_id") REFERENCES dimension_tech."presupuesto_versiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuestos" ADD CONSTRAINT "fk_presupuestos_creado_por_57" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuesto_versiones" ADD CONSTRAINT "fk_presupuesto_versiones_presupuesto_id_58" FOREIGN KEY ("presupuesto_id") REFERENCES dimension_tech."presupuestos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuesto_versiones" ADD CONSTRAINT "fk_presupuesto_versiones_tarifa_id_59" FOREIGN KEY ("tarifa_id") REFERENCES dimension_tech."tarifas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuesto_versiones" ADD CONSTRAINT "fk_presupuesto_versiones_creada_por_60" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuesto_detalles" ADD CONSTRAINT "fk_presupuesto_detalles_presupuesto_version_id_61" FOREIGN KEY ("presupuesto_version_id") REFERENCES dimension_tech."presupuesto_versiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuesto_detalles" ADD CONSTRAINT "fk_presupuesto_detalles_producto_id_62" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."presupuesto_detalles" ADD CONSTRAINT "fk_presupuesto_detalles_tarifa_id_63" FOREIGN KEY ("tarifa_id") REFERENCES dimension_tech."tarifas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_presupuesto_version_id_64" FOREIGN KEY ("presupuesto_version_id") REFERENCES dimension_tech."presupuesto_versiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_cliente_id_65" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_persona_que_responde_i_66" FOREIGN KEY ("persona_que_responde_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_autorizacion_id_67" FOREIGN KEY ("autorizacion_id") REFERENCES dimension_tech."autorizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_evidencia_archivo_id_68" FOREIGN KEY ("evidencia_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_mensaje_externo_id_69" FOREIGN KEY ("mensaje_externo_id") REFERENCES dimension_tech."mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."autorizaciones_presupuesto" ADD CONSTRAINT "fk_autorizaciones_presupu_registrado_por_70" FOREIGN KEY ("registrado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_catalogo_pruebas_codigo_4" ON dimension_tech."catalogo_pruebas" ("codigo");

ALTER TABLE dimension_tech."controles_calidad" ADD CONSTRAINT "fk_controles_calidad_orden_id_71" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."controles_calidad" ADD CONSTRAINT "fk_controles_calidad_intervencion_id_72" FOREIGN KEY ("intervencion_id") REFERENCES dimension_tech."orden_intervenciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."controles_calidad" ADD CONSTRAINT "fk_controles_calidad_tecnico_revisor_id_73" FOREIGN KEY ("tecnico_revisor_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."controles_calidad" ADD CONSTRAINT "fk_controles_calidad_excepcion_aprobada_por_74" FOREIGN KEY ("excepcion_aprobada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."resultados_pruebas" ADD CONSTRAINT "fk_resultados_pruebas_control_calidad_id_75" FOREIGN KEY ("control_calidad_id") REFERENCES dimension_tech."controles_calidad" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."resultados_pruebas" ADD CONSTRAINT "fk_resultados_pruebas_catalogo_prueba_id_76" FOREIGN KEY ("catalogo_prueba_id") REFERENCES dimension_tech."catalogo_pruebas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."resultados_pruebas" ADD CONSTRAINT "fk_resultados_pruebas_evidencia_archivo_id_77" FOREIGN KEY ("evidencia_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."resultados_pruebas" ADD CONSTRAINT "fk_resultados_pruebas_probado_por_78" FOREIGN KEY ("probado_por") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_trabajos_externos" ADD CONSTRAINT "fk_orden_trabajos_externo_orden_id_79" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_trabajos_externos" ADD CONSTRAINT "fk_orden_trabajos_externo_proveedor_id_80" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_trabajos_externos" ADD CONSTRAINT "fk_orden_trabajos_externo_autorizado_por_81" FOREIGN KEY ("autorizado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."trabajos_externos_movimientos" ADD CONSTRAINT "fk_trabajos_externos_movi_trabajo_externo_id_82" FOREIGN KEY ("trabajo_externo_id") REFERENCES dimension_tech."orden_trabajos_externos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."trabajos_externos_movimientos" ADD CONSTRAINT "fk_trabajos_externos_movi_registrado_por_83" FOREIGN KEY ("registrado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."trabajos_externos_movimientos" ADD CONSTRAINT "fk_trabajos_externos_movi_evidencia_archivo_id_84" FOREIGN KEY ("evidencia_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_orden_id_85" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_entregado_a_persona_id_86" FOREIGN KEY ("entregado_a_persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_autorizacion_id_87" FOREIGN KEY ("autorizacion_id") REFERENCES dimension_tech."autorizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_verificado_por_88" FOREIGN KEY ("verificado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_excepcion_aprobada_por_89" FOREIGN KEY ("excepcion_aprobada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_firma_archivo_id_90" FOREIGN KEY ("firma_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_entregas" ADD CONSTRAINT "fk_orden_entregas_acta_archivo_id_91" FOREIGN KEY ("acta_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_documentos" ADD CONSTRAINT "fk_orden_documentos_orden_id_92" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_documentos" ADD CONSTRAINT "fk_orden_documentos_archivo_id_93" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_documentos" ADD CONSTRAINT "fk_orden_documentos_agregado_por_94" FOREIGN KEY ("agregado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_credenciales_temporales" ADD CONSTRAINT "fk_orden_credenciales_tem_orden_id_95" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_credenciales_temporales" ADD CONSTRAINT "fk_orden_credenciales_tem_recibido_por_96" FOREIGN KEY ("recibido_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."orden_credenciales_temporales" ADD CONSTRAINT "fk_orden_credenciales_tem_eliminado_por_97" FOREIGN KEY ("eliminado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."casos_garantia" ADD CONSTRAINT "fk_casos_garantia_orden_original_id_98" FOREIGN KEY ("orden_original_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."casos_garantia" ADD CONSTRAINT "fk_casos_garantia_orden_nueva_id_99" FOREIGN KEY ("orden_nueva_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."casos_garantia" ADD CONSTRAINT "fk_casos_garantia_cliente_id_100" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."casos_garantia" ADD CONSTRAINT "fk_casos_garantia_decidido_por_101" FOREIGN KEY ("decidido_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."categorias_productos" ADD CONSTRAINT "fk_categorias_productos_categoria_padre_id_102" FOREIGN KEY ("categoria_padre_id") REFERENCES dimension_tech."categorias_productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_categorias_productos_codigo_5" ON dimension_tech."categorias_productos" ("codigo");

CREATE UNIQUE INDEX "uq_marcas_productos_nombre_6" ON dimension_tech."marcas_productos" ("nombre");

CREATE UNIQUE INDEX "uq_productos_sku_7" ON dimension_tech."productos" ("sku");

ALTER TABLE dimension_tech."productos" ADD CONSTRAINT "fk_productos_categoria_id_103" FOREIGN KEY ("categoria_id") REFERENCES dimension_tech."categorias_productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos" ADD CONSTRAINT "fk_productos_marca_producto_id_104" FOREIGN KEY ("marca_producto_id") REFERENCES dimension_tech."marcas_productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_compatibilidades" ADD CONSTRAINT "fk_productos_compatibilid_producto_id_105" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_compatibilidades" ADD CONSTRAINT "fk_productos_compatibilid_modelo_id_106" FOREIGN KEY ("modelo_id") REFERENCES dimension_tech."modelos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_compatibilidades" ADD CONSTRAINT "fk_productos_compatibilid_validado_por_107" FOREIGN KEY ("validado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_codigos_proveedor" ADD CONSTRAINT "fk_productos_codigos_prov_producto_id_108" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_codigos_proveedor" ADD CONSTRAINT "fk_productos_codigos_prov_proveedor_id_109" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."depositos" ADD CONSTRAINT "fk_depositos_sucursal_id_110" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_existencias" ADD CONSTRAINT "fk_inventario_existencias_producto_id_111" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_existencias" ADD CONSTRAINT "fk_inventario_existencias_deposito_id_112" FOREIGN KEY ("deposito_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_producto_id_113" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_deposito_id_114" FOREIGN KEY ("deposito_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_orden_id_115" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_venta_detalle_id_116" FOREIGN KEY ("venta_detalle_id") REFERENCES dimension_tech."ventas_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_compra_recepcion_detal_117" FOREIGN KEY ("compra_recepcion_detalle_id") REFERENCES dimension_tech."compras_recepciones_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_inventario_devolucion__118" FOREIGN KEY ("inventario_devolucion_id") REFERENCES dimension_tech."inventario_devoluciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_movimiento_relacionado_119" FOREIGN KEY ("movimiento_relacionado_id") REFERENCES dimension_tech."inventario_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_movimientos" ADD CONSTRAINT "fk_inventario_movimientos_confirmado_por_120" FOREIGN KEY ("confirmado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_reservas" ADD CONSTRAINT "fk_inventario_reservas_producto_id_121" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_reservas" ADD CONSTRAINT "fk_inventario_reservas_deposito_id_122" FOREIGN KEY ("deposito_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_reservas" ADD CONSTRAINT "fk_inventario_reservas_orden_id_123" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_reservas" ADD CONSTRAINT "fk_inventario_reservas_venta_id_124" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_reservas" ADD CONSTRAINT "fk_inventario_reservas_reservada_por_125" FOREIGN KEY ("reservada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_listas_precios" ADD CONSTRAINT "fk_proveedor_listas_preci_proveedor_id_126" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_listas_precios" ADD CONSTRAINT "fk_proveedor_listas_preci_archivo_id_127" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_listas_precios" ADD CONSTRAINT "fk_proveedor_listas_preci_aprobada_por_128" FOREIGN KEY ("aprobada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_listas_detalles" ADD CONSTRAINT "fk_proveedor_listas_detal_lista_precio_id_129" FOREIGN KEY ("lista_precio_id") REFERENCES dimension_tech."proveedor_listas_precios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_listas_detalles" ADD CONSTRAINT "fk_proveedor_listas_detal_producto_id_130" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_costos_historial" ADD CONSTRAINT "fk_productos_costos_histo_producto_id_131" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_costos_historial" ADD CONSTRAINT "fk_productos_costos_histo_proveedor_id_132" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_costos_historial" ADD CONSTRAINT "fk_productos_costos_histo_lista_detalle_id_133" FOREIGN KEY ("lista_detalle_id") REFERENCES dimension_tech."proveedor_listas_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."productos_costos_historial" ADD CONSTRAINT "fk_productos_costos_histo_registrado_por_134" FOREIGN KEY ("registrado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos" ADD CONSTRAINT "fk_inventarios_conteos_deposito_id_135" FOREIGN KEY ("deposito_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos" ADD CONSTRAINT "fk_inventarios_conteos_iniciado_por_136" FOREIGN KEY ("iniciado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos" ADD CONSTRAINT "fk_inventarios_conteos_aprobado_por_137" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos_detalles" ADD CONSTRAINT "fk_inventarios_conteos_de_conteo_id_138" FOREIGN KEY ("conteo_id") REFERENCES dimension_tech."inventarios_conteos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos_detalles" ADD CONSTRAINT "fk_inventarios_conteos_de_producto_id_139" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos_detalles" ADD CONSTRAINT "fk_inventarios_conteos_de_contado_por_140" FOREIGN KEY ("contado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventarios_conteos_detalles" ADD CONSTRAINT "fk_inventarios_conteos_de_movimiento_ajuste_id_141" FOREIGN KEY ("movimiento_ajuste_id") REFERENCES dimension_tech."inventario_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_devoluciones" ADD CONSTRAINT "fk_inventario_devolucione_venta_detalle_id_142" FOREIGN KEY ("venta_detalle_id") REFERENCES dimension_tech."ventas_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_devoluciones" ADD CONSTRAINT "fk_inventario_devolucione_recepcion_compra_detal_143" FOREIGN KEY ("recepcion_compra_detalle_id") REFERENCES dimension_tech."compras_recepciones_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_devoluciones" ADD CONSTRAINT "fk_inventario_devolucione_producto_id_144" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_devoluciones" ADD CONSTRAINT "fk_inventario_devolucione_deposito_cuarentena_id_145" FOREIGN KEY ("deposito_cuarentena_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_devoluciones" ADD CONSTRAINT "fk_inventario_devolucione_movimiento_stock_id_146" FOREIGN KEY ("movimiento_stock_id") REFERENCES dimension_tech."inventario_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."inventario_devoluciones" ADD CONSTRAINT "fk_inventario_devolucione_creado_por_147" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_evaluaciones" ADD CONSTRAINT "fk_proveedor_evaluaciones_proveedor_id_148" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_evaluaciones" ADD CONSTRAINT "fk_proveedor_evaluaciones_evaluado_por_149" FOREIGN KEY ("evaluado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_solicitudes_compra_numero_solicitud_8" ON dimension_tech."solicitudes_compra" ("numero_solicitud");

ALTER TABLE dimension_tech."solicitudes_compra" ADD CONSTRAINT "fk_solicitudes_compra_sucursal_id_150" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."solicitudes_compra" ADD CONSTRAINT "fk_solicitudes_compra_solicitante_id_151" FOREIGN KEY ("solicitante_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."solicitudes_compra" ADD CONSTRAINT "fk_solicitudes_compra_aprobada_por_152" FOREIGN KEY ("aprobada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."solicitudes_compra_detalles" ADD CONSTRAINT "fk_solicitudes_compra_det_solicitud_compra_id_153" FOREIGN KEY ("solicitud_compra_id") REFERENCES dimension_tech."solicitudes_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."solicitudes_compra_detalles" ADD CONSTRAINT "fk_solicitudes_compra_det_producto_id_154" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cotizaciones_compra" ADD CONSTRAINT "fk_cotizaciones_compra_solicitud_compra_id_155" FOREIGN KEY ("solicitud_compra_id") REFERENCES dimension_tech."solicitudes_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cotizaciones_compra" ADD CONSTRAINT "fk_cotizaciones_compra_proveedor_id_156" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cotizaciones_compra" ADD CONSTRAINT "fk_cotizaciones_compra_archivo_id_157" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cotizaciones_compra_detalles" ADD CONSTRAINT "fk_cotizaciones_compra_de_cotizacion_compra_id_158" FOREIGN KEY ("cotizacion_compra_id") REFERENCES dimension_tech."cotizaciones_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cotizaciones_compra_detalles" ADD CONSTRAINT "fk_cotizaciones_compra_de_producto_id_159" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_ordenes_compra_numero_orden_compra_9" ON dimension_tech."ordenes_compra" ("numero_orden_compra");

ALTER TABLE dimension_tech."ordenes_compra" ADD CONSTRAINT "fk_ordenes_compra_proveedor_id_160" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes_compra" ADD CONSTRAINT "fk_ordenes_compra_sucursal_id_161" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes_compra" ADD CONSTRAINT "fk_ordenes_compra_cotizacion_compra_id_162" FOREIGN KEY ("cotizacion_compra_id") REFERENCES dimension_tech."cotizaciones_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes_compra" ADD CONSTRAINT "fk_ordenes_compra_aprobada_por_163" FOREIGN KEY ("aprobada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes_compra_detalles" ADD CONSTRAINT "fk_ordenes_compra_detalle_orden_compra_id_164" FOREIGN KEY ("orden_compra_id") REFERENCES dimension_tech."ordenes_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ordenes_compra_detalles" ADD CONSTRAINT "fk_ordenes_compra_detalle_producto_id_165" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."compras_recepciones" ADD CONSTRAINT "fk_compras_recepciones_orden_compra_id_166" FOREIGN KEY ("orden_compra_id") REFERENCES dimension_tech."ordenes_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_compras_recepciones_numero_recepcion_10" ON dimension_tech."compras_recepciones" ("numero_recepcion");

ALTER TABLE dimension_tech."compras_recepciones" ADD CONSTRAINT "fk_compras_recepciones_deposito_id_167" FOREIGN KEY ("deposito_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."compras_recepciones" ADD CONSTRAINT "fk_compras_recepciones_recibido_por_168" FOREIGN KEY ("recibido_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."compras_recepciones_detalles" ADD CONSTRAINT "fk_compras_recepciones_de_recepcion_id_169" FOREIGN KEY ("recepcion_id") REFERENCES dimension_tech."compras_recepciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."compras_recepciones_detalles" ADD CONSTRAINT "fk_compras_recepciones_de_orden_compra_detalle_i_170" FOREIGN KEY ("orden_compra_detalle_id") REFERENCES dimension_tech."ordenes_compra_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."compras_recepciones_detalles" ADD CONSTRAINT "fk_compras_recepciones_de_movimiento_stock_id_171" FOREIGN KEY ("movimiento_stock_id") REFERENCES dimension_tech."inventario_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_facturas" ADD CONSTRAINT "fk_proveedor_facturas_proveedor_id_172" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_facturas" ADD CONSTRAINT "fk_proveedor_facturas_orden_compra_id_173" FOREIGN KEY ("orden_compra_id") REFERENCES dimension_tech."ordenes_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_facturas" ADD CONSTRAINT "fk_proveedor_facturas_recepcion_id_174" FOREIGN KEY ("recepcion_id") REFERENCES dimension_tech."compras_recepciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_facturas" ADD CONSTRAINT "fk_proveedor_facturas_archivo_id_175" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_facturas" ADD CONSTRAINT "fk_proveedor_facturas_validada_por_176" FOREIGN KEY ("validada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos" ADD CONSTRAINT "fk_proveedor_pagos_proveedor_id_177" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos" ADD CONSTRAINT "fk_proveedor_pagos_operacion_pago_id_178" FOREIGN KEY ("operacion_pago_id") REFERENCES dimension_tech."operaciones_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos" ADD CONSTRAINT "fk_proveedor_pagos_solicitado_por_179" FOREIGN KEY ("solicitado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos" ADD CONSTRAINT "fk_proveedor_pagos_aprobado_por_180" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos_aplicaciones" ADD CONSTRAINT "fk_proveedor_pagos_aplica_proveedor_pago_id_181" FOREIGN KEY ("proveedor_pago_id") REFERENCES dimension_tech."proveedor_pagos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos_aplicaciones" ADD CONSTRAINT "fk_proveedor_pagos_aplica_proveedor_factura_id_182" FOREIGN KEY ("proveedor_factura_id") REFERENCES dimension_tech."proveedor_facturas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos_aplicaciones" ADD CONSTRAINT "fk_proveedor_pagos_aplica_aplicado_por_183" FOREIGN KEY ("aplicado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."proveedor_pagos_aplicaciones" ADD CONSTRAINT "fk_proveedor_pagos_aplica_reversa_de_id_184" FOREIGN KEY ("reversa_de_id") REFERENCES dimension_tech."proveedor_pagos_aplicaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_ventas_numero_venta_11" ON dimension_tech."ventas" ("numero_venta");

ALTER TABLE dimension_tech."ventas" ADD CONSTRAINT "fk_ventas_sucursal_id_185" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas" ADD CONSTRAINT "fk_ventas_caja_id_186" FOREIGN KEY ("caja_id") REFERENCES dimension_tech."cajas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas" ADD CONSTRAINT "fk_ventas_caja_sesion_id_187" FOREIGN KEY ("caja_sesion_id") REFERENCES dimension_tech."caja_sesiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas" ADD CONSTRAINT "fk_ventas_cliente_id_188" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas" ADD CONSTRAINT "fk_ventas_vendedor_id_189" FOREIGN KEY ("vendedor_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas" ADD CONSTRAINT "fk_ventas_confirmado_por_190" FOREIGN KEY ("confirmado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_detalles" ADD CONSTRAINT "fk_ventas_detalles_venta_id_191" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_detalles" ADD CONSTRAINT "fk_ventas_detalles_producto_id_192" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_detalles" ADD CONSTRAINT "fk_ventas_detalles_deposito_id_193" FOREIGN KEY ("deposito_id") REFERENCES dimension_tech."depositos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_detalles" ADD CONSTRAINT "fk_ventas_detalles_movimiento_stock_id_194" FOREIGN KEY ("movimiento_stock_id") REFERENCES dimension_tech."inventario_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_promociones_codigo_12" ON dimension_tech."promociones" ("codigo");

ALTER TABLE dimension_tech."promociones" ADD CONSTRAINT "fk_promociones_creada_por_195" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_descuentos" ADD CONSTRAINT "fk_ventas_descuentos_venta_id_196" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_descuentos" ADD CONSTRAINT "fk_ventas_descuentos_venta_detalle_id_197" FOREIGN KEY ("venta_detalle_id") REFERENCES dimension_tech."ventas_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_descuentos" ADD CONSTRAINT "fk_ventas_descuentos_promocion_id_198" FOREIGN KEY ("promocion_id") REFERENCES dimension_tech."promociones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_descuentos" ADD CONSTRAINT "fk_ventas_descuentos_autorizado_por_199" FOREIGN KEY ("autorizado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_devoluciones" ADD CONSTRAINT "fk_ventas_devoluciones_venta_id_200" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_ventas_devoluciones_numero_devolucion_13" ON dimension_tech."ventas_devoluciones" ("numero_devolucion");

ALTER TABLE dimension_tech."ventas_devoluciones" ADD CONSTRAINT "fk_ventas_devoluciones_cliente_id_201" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_devoluciones" ADD CONSTRAINT "fk_ventas_devoluciones_operacion_pago_id_202" FOREIGN KEY ("operacion_pago_id") REFERENCES dimension_tech."operaciones_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_devoluciones" ADD CONSTRAINT "fk_ventas_devoluciones_aprobada_por_203" FOREIGN KEY ("aprobada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_devoluciones_detalles" ADD CONSTRAINT "fk_ventas_devoluciones_de_devolucion_id_204" FOREIGN KEY ("devolucion_id") REFERENCES dimension_tech."ventas_devoluciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_devoluciones_detalles" ADD CONSTRAINT "fk_ventas_devoluciones_de_venta_detalle_id_205" FOREIGN KEY ("venta_detalle_id") REFERENCES dimension_tech."ventas_detalles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."ventas_devoluciones_detalles" ADD CONSTRAINT "fk_ventas_devoluciones_de_movimiento_stock_id_206" FOREIGN KEY ("movimiento_stock_id") REFERENCES dimension_tech."inventario_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_eventos" ADD CONSTRAINT "fk_agenda_eventos_sucursal_id_207" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_eventos" ADD CONSTRAINT "fk_agenda_eventos_orden_id_208" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_eventos" ADD CONSTRAINT "fk_agenda_eventos_tarea_id_209" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_eventos" ADD CONSTRAINT "fk_agenda_eventos_cliente_id_210" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_eventos" ADD CONSTRAINT "fk_agenda_eventos_creado_por_211" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_eventos" ADD CONSTRAINT "fk_agenda_eventos_cancelado_por_212" FOREIGN KEY ("cancelado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_participantes" ADD CONSTRAINT "fk_agenda_participantes_evento_id_213" FOREIGN KEY ("evento_id") REFERENCES dimension_tech."agenda_eventos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_participantes" ADD CONSTRAINT "fk_agenda_participantes_empleado_id_214" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_participantes" ADD CONSTRAINT "fk_agenda_participantes_usuario_id_215" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."agenda_recursos" ADD CONSTRAINT "fk_agenda_recursos_sucursal_id_216" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_categorias_tareas_nombre_14" ON dimension_tech."categorias_tareas" ("nombre");

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_sucursal_id_217" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_categoria_id_218" FOREIGN KEY ("categoria_id") REFERENCES dimension_tech."categorias_tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_orden_id_219" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_venta_id_220" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_orden_compra_id_221" FOREIGN KEY ("orden_compra_id") REFERENCES dimension_tech."ordenes_compra" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_responsable_id_222" FOREIGN KEY ("responsable_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tareas" ADD CONSTRAINT "fk_tareas_creada_por_223" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_participantes" ADD CONSTRAINT "fk_tarea_participantes_tarea_id_224" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_participantes" ADD CONSTRAINT "fk_tarea_participantes_empleado_id_225" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_participantes" ADD CONSTRAINT "fk_tarea_participantes_asignado_por_226" FOREIGN KEY ("asignado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_comentarios" ADD CONSTRAINT "fk_tarea_comentarios_tarea_id_227" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_comentarios" ADD CONSTRAINT "fk_tarea_comentarios_autor_usuario_id_228" FOREIGN KEY ("autor_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_historial" ADD CONSTRAINT "fk_tarea_historial_tarea_id_229" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_historial" ADD CONSTRAINT "fk_tarea_historial_actor_usuario_id_230" FOREIGN KEY ("actor_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_adjuntos" ADD CONSTRAINT "fk_tarea_adjuntos_tarea_id_231" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_adjuntos" ADD CONSTRAINT "fk_tarea_adjuntos_archivo_id_232" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_adjuntos" ADD CONSTRAINT "fk_tarea_adjuntos_agregado_por_233" FOREIGN KEY ("agregado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_plantillas" ADD CONSTRAINT "fk_tarea_plantillas_categoria_id_234" FOREIGN KEY ("categoria_id") REFERENCES dimension_tech."categorias_tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_plantillas" ADD CONSTRAINT "fk_tarea_plantillas_creada_por_235" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_recurrencias" ADD CONSTRAINT "fk_tarea_recurrencias_tarea_plantilla_id_236" FOREIGN KEY ("tarea_plantilla_id") REFERENCES dimension_tech."tarea_plantillas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarea_recurrencias" ADD CONSTRAINT "fk_tarea_recurrencias_creada_por_237" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."recordatorios" ADD CONSTRAINT "fk_recordatorios_usuario_id_238" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."recordatorios" ADD CONSTRAINT "fk_recordatorios_empleado_id_239" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."recordatorios" ADD CONSTRAINT "fk_recordatorios_tarea_id_240" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."recordatorios" ADD CONSTRAINT "fk_recordatorios_evento_id_241" FOREIGN KEY ("evento_id") REFERENCES dimension_tech."agenda_eventos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_canales_comunicacion_codigo_15" ON dimension_tech."canales_comunicacion" ("codigo");

ALTER TABLE dimension_tech."cuentas_comunicacion" ADD CONSTRAINT "fk_cuentas_comunicacion_canal_id_242" FOREIGN KEY ("canal_id") REFERENCES dimension_tech."canales_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cuentas_comunicacion" ADD CONSTRAINT "fk_cuentas_comunicacion_sucursal_id_243" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversaciones" ADD CONSTRAINT "fk_conversaciones_canal_id_244" FOREIGN KEY ("canal_id") REFERENCES dimension_tech."canales_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversaciones" ADD CONSTRAINT "fk_conversaciones_cuenta_comunicacion_id_245" FOREIGN KEY ("cuenta_comunicacion_id") REFERENCES dimension_tech."cuentas_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversaciones" ADD CONSTRAINT "fk_conversaciones_cliente_id_246" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversaciones" ADD CONSTRAINT "fk_conversaciones_asignado_usuario_id_247" FOREIGN KEY ("asignado_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversacion_participantes" ADD CONSTRAINT "fk_conversacion_participa_conversacion_id_248" FOREIGN KEY ("conversacion_id") REFERENCES dimension_tech."conversaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversacion_participantes" ADD CONSTRAINT "fk_conversacion_participa_persona_id_249" FOREIGN KEY ("persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."conversacion_participantes" ADD CONSTRAINT "fk_conversacion_participa_usuario_id_250" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes" ADD CONSTRAINT "fk_mensajes_conversacion_id_251" FOREIGN KEY ("conversacion_id") REFERENCES dimension_tech."conversaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes" ADD CONSTRAINT "fk_mensajes_canal_id_252" FOREIGN KEY ("canal_id") REFERENCES dimension_tech."canales_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes" ADD CONSTRAINT "fk_mensajes_mensaje_padre_id_253" FOREIGN KEY ("mensaje_padre_id") REFERENCES dimension_tech."mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes" ADD CONSTRAINT "fk_mensajes_plantilla_id_254" FOREIGN KEY ("plantilla_id") REFERENCES dimension_tech."plantillas_mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes" ADD CONSTRAINT "fk_mensajes_enviado_por_255" FOREIGN KEY ("enviado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_adjuntos" ADD CONSTRAINT "fk_mensajes_adjuntos_mensaje_id_256" FOREIGN KEY ("mensaje_id") REFERENCES dimension_tech."mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_adjuntos" ADD CONSTRAINT "fk_mensajes_adjuntos_archivo_id_257" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."plantillas_mensajes" ADD CONSTRAINT "fk_plantillas_mensajes_canal_id_258" FOREIGN KEY ("canal_id") REFERENCES dimension_tech."canales_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."automatizaciones_mensajes" ADD CONSTRAINT "fk_automatizaciones_mensa_plantilla_id_259" FOREIGN KEY ("plantilla_id") REFERENCES dimension_tech."plantillas_mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."automatizaciones_mensajes" ADD CONSTRAINT "fk_automatizaciones_mensa_creada_por_260" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_envios" ADD CONSTRAINT "fk_mensajes_envios_mensaje_id_261" FOREIGN KEY ("mensaje_id") REFERENCES dimension_tech."mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_envios" ADD CONSTRAINT "fk_mensajes_envios_cuenta_comunicacion_id_262" FOREIGN KEY ("cuenta_comunicacion_id") REFERENCES dimension_tech."cuentas_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_respuestas" ADD CONSTRAINT "fk_mensajes_respuestas_mensaje_id_263" FOREIGN KEY ("mensaje_id") REFERENCES dimension_tech."mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_respuestas" ADD CONSTRAINT "fk_mensajes_respuestas_mensaje_respuesta_id_264" FOREIGN KEY ("mensaje_respuesta_id") REFERENCES dimension_tech."mensajes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_respuestas" ADD CONSTRAINT "fk_mensajes_respuestas_presupuesto_version_id_265" FOREIGN KEY ("presupuesto_version_id") REFERENCES dimension_tech."presupuesto_versiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."mensajes_respuestas" ADD CONSTRAINT "fk_mensajes_respuestas_validado_por_266" FOREIGN KEY ("validado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."consentimientos_comunicacion" ADD CONSTRAINT "fk_consentimientos_comuni_cliente_id_267" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."consentimientos_comunicacion" ADD CONSTRAINT "fk_consentimientos_comuni_canal_id_268" FOREIGN KEY ("canal_id") REFERENCES dimension_tech."canales_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."costos_mensajeria" ADD CONSTRAINT "fk_costos_mensajeria_cuenta_comunicacion_id_269" FOREIGN KEY ("cuenta_comunicacion_id") REFERENCES dimension_tech."cuentas_comunicacion" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."costos_mensajeria" ADD CONSTRAINT "fk_costos_mensajeria_mensaje_envio_id_270" FOREIGN KEY ("mensaje_envio_id") REFERENCES dimension_tech."mensajes_envios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_areas_nombre_16" ON dimension_tech."areas" ("nombre");

ALTER TABLE dimension_tech."puestos" ADD CONSTRAINT "fk_puestos_area_id_271" FOREIGN KEY ("area_id") REFERENCES dimension_tech."areas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."empleados" ADD CONSTRAINT "fk_empleados_persona_id_272" FOREIGN KEY ("persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_empleados_persona_id_17" ON dimension_tech."empleados" ("persona_id");

CREATE UNIQUE INDEX "uq_empleados_legajo_18" ON dimension_tech."empleados" ("legajo");

ALTER TABLE dimension_tech."asignaciones_laborales" ADD CONSTRAINT "fk_asignaciones_laborales_empleado_id_273" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."asignaciones_laborales" ADD CONSTRAINT "fk_asignaciones_laborales_sucursal_id_274" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."asignaciones_laborales" ADD CONSTRAINT "fk_asignaciones_laborales_area_id_275" FOREIGN KEY ("area_id") REFERENCES dimension_tech."areas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."asignaciones_laborales" ADD CONSTRAINT "fk_asignaciones_laborales_puesto_id_276" FOREIGN KEY ("puesto_id") REFERENCES dimension_tech."puestos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."asignaciones_laborales" ADD CONSTRAINT "fk_asignaciones_laborales_supervisor_empleado_id_277" FOREIGN KEY ("supervisor_empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."historial_remuneraciones" ADD CONSTRAINT "fk_historial_remuneracion_empleado_id_278" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."historial_remuneraciones" ADD CONSTRAINT "fk_historial_remuneracion_aprobado_por_279" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_conceptos_remunerativos_codigo_19" ON dimension_tech."conceptos_remunerativos" ("codigo");

ALTER TABLE dimension_tech."solicitudes_licencias" ADD CONSTRAINT "fk_solicitudes_licencias_empleado_id_280" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."solicitudes_licencias" ADD CONSTRAINT "fk_solicitudes_licencias_decidida_por_281" FOREIGN KEY ("decidida_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."saldos_licencias" ADD CONSTRAINT "fk_saldos_licencias_empleado_id_282" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."movimientos_licencias" ADD CONSTRAINT "fk_movimientos_licencias_empleado_id_283" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."movimientos_licencias" ADD CONSTRAINT "fk_movimientos_licencias_solicitud_licencia_id_284" FOREIGN KEY ("solicitud_licencia_id") REFERENCES dimension_tech."solicitudes_licencias" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."movimientos_licencias" ADD CONSTRAINT "fk_movimientos_licencias_creado_por_285" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."adelantos_empleados" ADD CONSTRAINT "fk_adelantos_empleados_empleado_id_286" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."adelantos_empleados" ADD CONSTRAINT "fk_adelantos_empleados_aprobado_por_287" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."adelantos_empleados" ADD CONSTRAINT "fk_adelantos_empleados_pago_empleado_id_288" FOREIGN KEY ("pago_empleado_id") REFERENCES dimension_tech."pagos_empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_empleados" ADD CONSTRAINT "fk_pagos_empleados_empleado_id_289" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_empleados" ADD CONSTRAINT "fk_pagos_empleados_operacion_pago_id_290" FOREIGN KEY ("operacion_pago_id") REFERENCES dimension_tech."operaciones_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_empleados" ADD CONSTRAINT "fk_pagos_empleados_aprobado_por_291" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_empleados" ADD CONSTRAINT "fk_documentos_empleados_empleado_id_292" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_empleados" ADD CONSTRAINT "fk_documentos_empleados_archivo_id_293" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_empleados" ADD CONSTRAINT "fk_documentos_empleados_cargado_por_294" FOREIGN KEY ("cargado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_reportes_definiciones_codigo_20" ON dimension_tech."reportes_definiciones" ("codigo");

ALTER TABLE dimension_tech."reportes_permisos" ADD CONSTRAINT "fk_reportes_permisos_reporte_id_295" FOREIGN KEY ("reporte_id") REFERENCES dimension_tech."reportes_definiciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_permisos" ADD CONSTRAINT "fk_reportes_permisos_rol_id_296" FOREIGN KEY ("rol_id") REFERENCES dimension_tech."roles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_filtros_guardados" ADD CONSTRAINT "fk_reportes_filtros_guard_reporte_id_297" FOREIGN KEY ("reporte_id") REFERENCES dimension_tech."reportes_definiciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_filtros_guardados" ADD CONSTRAINT "fk_reportes_filtros_guard_usuario_id_298" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_ejecuciones" ADD CONSTRAINT "fk_reportes_ejecuciones_reporte_id_299" FOREIGN KEY ("reporte_id") REFERENCES dimension_tech."reportes_definiciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_ejecuciones" ADD CONSTRAINT "fk_reportes_ejecuciones_usuario_id_300" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_exportaciones" ADD CONSTRAINT "fk_reportes_exportaciones_ejecucion_id_301" FOREIGN KEY ("ejecucion_id") REFERENCES dimension_tech."reportes_ejecuciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_exportaciones" ADD CONSTRAINT "fk_reportes_exportaciones_archivo_id_302" FOREIGN KEY ("archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."reportes_exportaciones" ADD CONSTRAINT "fk_reportes_exportaciones_generado_por_303" FOREIGN KEY ("generado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."metricas_diarias" ADD CONSTRAINT "fk_metricas_diarias_sucursal_id_304" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."metricas_mensuales" ADD CONSTRAINT "fk_metricas_mensuales_sucursal_id_305" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."metas_comerciales" ADD CONSTRAINT "fk_metas_comerciales_sucursal_id_306" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."metas_comerciales" ADD CONSTRAINT "fk_metas_comerciales_creado_por_307" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."metas_comerciales" ADD CONSTRAINT "fk_metas_comerciales_aprobado_por_308" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."metas_resultados" ADD CONSTRAINT "fk_metas_resultados_meta_id_309" FOREIGN KEY ("meta_id") REFERENCES dimension_tech."metas_comerciales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_roles_codigo_21" ON dimension_tech."roles" ("codigo");

CREATE UNIQUE INDEX "uq_permisos_codigo_22" ON dimension_tech."permisos" ("codigo");

ALTER TABLE dimension_tech."rol_permisos" ADD CONSTRAINT "fk_rol_permisos_rol_id_310" FOREIGN KEY ("rol_id") REFERENCES dimension_tech."roles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."rol_permisos" ADD CONSTRAINT "fk_rol_permisos_permiso_id_311" FOREIGN KEY ("permiso_id") REFERENCES dimension_tech."permisos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuarios" ADD CONSTRAINT "fk_usuarios_persona_id_312" FOREIGN KEY ("persona_id") REFERENCES dimension_tech."personas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuarios" ADD CONSTRAINT "fk_usuarios_empleado_id_313" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_usuarios_empleado_id_23" ON dimension_tech."usuarios" ("empleado_id");

CREATE UNIQUE INDEX "uq_usuarios_email_login_24" ON dimension_tech."usuarios" ("email_login");

ALTER TABLE dimension_tech."usuario_roles" ADD CONSTRAINT "fk_usuario_roles_usuario_id_314" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_roles" ADD CONSTRAINT "fk_usuario_roles_rol_id_315" FOREIGN KEY ("rol_id") REFERENCES dimension_tech."roles" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_roles" ADD CONSTRAINT "fk_usuario_roles_sucursal_id_316" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_roles" ADD CONSTRAINT "fk_usuario_roles_asignado_por_317" FOREIGN KEY ("asignado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_permisos" ADD CONSTRAINT "fk_usuario_permisos_usuario_id_318" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_permisos" ADD CONSTRAINT "fk_usuario_permisos_permiso_id_319" FOREIGN KEY ("permiso_id") REFERENCES dimension_tech."permisos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_permisos" ADD CONSTRAINT "fk_usuario_permisos_sucursal_id_320" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."usuario_permisos" ADD CONSTRAINT "fk_usuario_permisos_asignado_por_321" FOREIGN KEY ("asignado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."dispositivos_acceso" ADD CONSTRAINT "fk_dispositivos_acceso_usuario_id_322" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."sesiones" ADD CONSTRAINT "fk_sesiones_usuario_id_323" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."sesiones" ADD CONSTRAINT "fk_sesiones_dispositivo_id_324" FOREIGN KEY ("dispositivo_id") REFERENCES dimension_tech."dispositivos_acceso" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."intentos_acceso" ADD CONSTRAINT "fk_intentos_acceso_usuario_id_325" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."auditoria_eventos" ADD CONSTRAINT "fk_auditoria_eventos_actor_usuario_id_326" FOREIGN KEY ("actor_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."auditoria_eventos" ADD CONSTRAINT "fk_auditoria_eventos_dispositivo_id_327" FOREIGN KEY ("dispositivo_id") REFERENCES dimension_tech."dispositivos_acceso" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."incidentes_seguridad" ADD CONSTRAINT "fk_incidentes_seguridad_reportado_por_328" FOREIGN KEY ("reportado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."incidentes_seguridad" ADD CONSTRAINT "fk_incidentes_seguridad_responsable_id_329" FOREIGN KEY ("responsable_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_configuraciones_clave_25" ON dimension_tech."configuraciones" ("clave");

ALTER TABLE dimension_tech."configuraciones" ADD CONSTRAINT "fk_configuraciones_actualizado_por_330" FOREIGN KEY ("actualizado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."configuracion_historial" ADD CONSTRAINT "fk_configuracion_historia_configuracion_id_331" FOREIGN KEY ("configuracion_id") REFERENCES dimension_tech."configuraciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."configuracion_historial" ADD CONSTRAINT "fk_configuracion_historia_actor_usuario_id_332" FOREIGN KEY ("actor_usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."preferencias_usuario" ADD CONSTRAINT "fk_preferencias_usuario_usuario_id_333" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_orden_id_334" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_venta_id_335" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_tarea_id_336" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_agenda_evento_id_337" FOREIGN KEY ("agenda_evento_id") REFERENCES dimension_tech."agenda_eventos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_cliente_id_338" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_producto_id_339" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_comprobante_fiscal_id_340" FOREIGN KEY ("comprobante_fiscal_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_empleado_id_341" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."alertas" ADD CONSTRAINT "fk_alertas_asignada_a_342" FOREIGN KEY ("asignada_a") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_usuario_id_343" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_orden_id_344" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_venta_id_345" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_tarea_id_346" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_agenda_evento_id_347" FOREIGN KEY ("agenda_evento_id") REFERENCES dimension_tech."agenda_eventos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_cliente_id_348" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_producto_id_349" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_comprobante_fiscal_id_350" FOREIGN KEY ("comprobante_fiscal_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."notificaciones" ADD CONSTRAINT "fk_notificaciones_empleado_id_351" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pruebas_restauracion" ADD CONSTRAINT "fk_pruebas_restauracion_copia_seguridad_id_352" FOREIGN KEY ("copia_seguridad_id") REFERENCES dimension_tech."copias_seguridad" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pruebas_restauracion" ADD CONSTRAINT "fk_pruebas_restauracion_ejecutada_por_353" FOREIGN KEY ("ejecutada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."cajas" ADD CONSTRAINT "fk_cajas_sucursal_id_354" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."puestos_pos" ADD CONSTRAINT "fk_puestos_pos_sucursal_id_355" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."puestos_pos" ADD CONSTRAINT "fk_puestos_pos_caja_id_356" FOREIGN KEY ("caja_id") REFERENCES dimension_tech."cajas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."puestos_pos" ADD CONSTRAINT "fk_puestos_pos_dispositivo_id_357" FOREIGN KEY ("dispositivo_id") REFERENCES dimension_tech."dispositivos_acceso" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_sesiones" ADD CONSTRAINT "fk_caja_sesiones_caja_id_358" FOREIGN KEY ("caja_id") REFERENCES dimension_tech."cajas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_sesiones" ADD CONSTRAINT "fk_caja_sesiones_puesto_pos_id_359" FOREIGN KEY ("puesto_pos_id") REFERENCES dimension_tech."puestos_pos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_sesiones" ADD CONSTRAINT "fk_caja_sesiones_abierta_por_360" FOREIGN KEY ("abierta_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_sesiones" ADD CONSTRAINT "fk_caja_sesiones_cierre_id_361" FOREIGN KEY ("cierre_id") REFERENCES dimension_tech."caja_cierres" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_turnos" ADD CONSTRAINT "fk_caja_turnos_caja_sesion_id_362" FOREIGN KEY ("caja_sesion_id") REFERENCES dimension_tech."caja_sesiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_turnos" ADD CONSTRAINT "fk_caja_turnos_empleado_id_363" FOREIGN KEY ("empleado_id") REFERENCES dimension_tech."empleados" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_turnos" ADD CONSTRAINT "fk_caja_turnos_confirmado_por_364" FOREIGN KEY ("confirmado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_entregas_turno" ADD CONSTRAINT "fk_caja_entregas_turno_caja_sesion_id_365" FOREIGN KEY ("caja_sesion_id") REFERENCES dimension_tech."caja_sesiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_entregas_turno" ADD CONSTRAINT "fk_caja_entregas_turno_turno_origen_id_366" FOREIGN KEY ("turno_origen_id") REFERENCES dimension_tech."caja_turnos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_entregas_turno" ADD CONSTRAINT "fk_caja_entregas_turno_turno_destino_id_367" FOREIGN KEY ("turno_destino_id") REFERENCES dimension_tech."caja_turnos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_entregas_turno" ADD CONSTRAINT "fk_caja_entregas_turno_entregado_por_368" FOREIGN KEY ("entregado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_entregas_turno" ADD CONSTRAINT "fk_caja_entregas_turno_recibido_por_369" FOREIGN KEY ("recibido_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_cierres" ADD CONSTRAINT "fk_caja_cierres_caja_sesion_id_370" FOREIGN KEY ("caja_sesion_id") REFERENCES dimension_tech."caja_sesiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_cierres" ADD CONSTRAINT "fk_caja_cierres_cerrado_por_371" FOREIGN KEY ("cerrado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_cierres" ADD CONSTRAINT "fk_caja_cierres_aprobado_por_372" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_cierres_detalles" ADD CONSTRAINT "fk_caja_cierres_detalles_cierre_id_373" FOREIGN KEY ("cierre_id") REFERENCES dimension_tech."caja_cierres" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_cierres_detalles" ADD CONSTRAINT "fk_caja_cierres_detalles_medio_pago_id_374" FOREIGN KEY ("medio_pago_id") REFERENCES dimension_tech."medios_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_medios_pago_codigo_26" ON dimension_tech."medios_pago" ("codigo");

ALTER TABLE dimension_tech."gastos" ADD CONSTRAINT "fk_gastos_sucursal_id_375" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."gastos" ADD CONSTRAINT "fk_gastos_operacion_pago_id_376" FOREIGN KEY ("operacion_pago_id") REFERENCES dimension_tech."operaciones_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."gastos" ADD CONSTRAINT "fk_gastos_proveedor_id_377" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."gastos" ADD CONSTRAINT "fk_gastos_comprobante_archivo_id_378" FOREIGN KEY ("comprobante_archivo_id") REFERENCES dimension_tech."archivos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."gastos" ADD CONSTRAINT "fk_gastos_solicitado_por_379" FOREIGN KEY ("solicitado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."gastos" ADD CONSTRAINT "fk_gastos_aprobado_por_380" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tesoreria_cuentas" ADD CONSTRAINT "fk_tesoreria_cuentas_sucursal_id_381" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_tesoreria_cuentas_codigo_27" ON dimension_tech."tesoreria_cuentas" ("codigo");

ALTER TABLE dimension_tech."tipos_cambio" ADD CONSTRAINT "fk_tipos_cambio_aprobado_por_382" FOREIGN KEY ("aprobado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."configuracion_fiscal" ADD CONSTRAINT "fk_configuracion_fiscal_organizacion_id_383" FOREIGN KEY ("organizacion_id") REFERENCES dimension_tech."organizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."configuracion_fiscal" ADD CONSTRAINT "fk_configuracion_fiscal_configurada_por_384" FOREIGN KEY ("configurada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."puntos_venta_fiscales" ADD CONSTRAINT "fk_puntos_venta_fiscales_configuracion_fiscal_i_385" FOREIGN KEY ("configuracion_fiscal_id") REFERENCES dimension_tech."configuracion_fiscal" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."receptores_fiscales_snapshot" ADD CONSTRAINT "fk_receptores_fiscales_sn_comprobante_fiscal_id_386" FOREIGN KEY ("comprobante_fiscal_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_fiscales" ADD CONSTRAINT "fk_comprobantes_fiscales_venta_id_387" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_fiscales" ADD CONSTRAINT "fk_comprobantes_fiscales_orden_id_388" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_fiscales" ADD CONSTRAINT "fk_comprobantes_fiscales_configuracion_fiscal_i_389" FOREIGN KEY ("configuracion_fiscal_id") REFERENCES dimension_tech."configuracion_fiscal" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_fiscales" ADD CONSTRAINT "fk_comprobantes_fiscales_punto_venta_fiscal_id_390" FOREIGN KEY ("punto_venta_fiscal_id") REFERENCES dimension_tech."puntos_venta_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_fiscales_detalles" ADD CONSTRAINT "fk_comprobantes_fiscales__comprobante_fiscal_id_391" FOREIGN KEY ("comprobante_fiscal_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_fiscales_detalles" ADD CONSTRAINT "fk_comprobantes_fiscales__producto_id_392" FOREIGN KEY ("producto_id") REFERENCES dimension_tech."productos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."solicitudes_fiscales" ADD CONSTRAINT "fk_solicitudes_fiscales_comprobante_fiscal_id_393" FOREIGN KEY ("comprobante_fiscal_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_relaciones" ADD CONSTRAINT "fk_comprobantes_relacione_comprobante_origen_id_394" FOREIGN KEY ("comprobante_origen_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."comprobantes_relaciones" ADD CONSTRAINT "fk_comprobantes_relacione_comprobante_relacionad_395" FOREIGN KEY ("comprobante_relacionado_id") REFERENCES dimension_tech."comprobantes_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."controladores_fiscales" ADD CONSTRAINT "fk_controladores_fiscales_sucursal_id_396" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."controladores_fiscales" ADD CONSTRAINT "fk_controladores_fiscales_punto_venta_fiscal_id_397" FOREIGN KEY ("punto_venta_fiscal_id") REFERENCES dimension_tech."puntos_venta_fiscales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."configuracion_integraciones" ADD CONSTRAINT "fk_configuracion_integrac_configurada_por_398" FOREIGN KEY ("configurada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_terminales" ADD CONSTRAINT "fk_integraciones_terminal_configuracion_integrac_399" FOREIGN KEY ("configuracion_integracion_id") REFERENCES dimension_tech."configuracion_integraciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_terminales" ADD CONSTRAINT "fk_integraciones_terminal_sucursal_id_400" FOREIGN KEY ("sucursal_id") REFERENCES dimension_tech."sucursales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_terminales" ADD CONSTRAINT "fk_integraciones_terminal_caja_id_401" FOREIGN KEY ("caja_id") REFERENCES dimension_tech."cajas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_rrhh_mapeos" ADD CONSTRAINT "fk_integraciones_rrhh_map_integracion_rrhh_id_402" FOREIGN KEY ("integracion_rrhh_id") REFERENCES dimension_tech."integraciones_rrhh" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_rrhh_envios" ADD CONSTRAINT "fk_integraciones_rrhh_env_integracion_rrhh_id_403" FOREIGN KEY ("integracion_rrhh_id") REFERENCES dimension_tech."integraciones_rrhh" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_rrhh_respuestas" ADD CONSTRAINT "fk_integraciones_rrhh_res_envio_id_404" FOREIGN KEY ("envio_id") REFERENCES dimension_tech."integraciones_rrhh_envios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_rrhh_errores" ADD CONSTRAINT "fk_integraciones_rrhh_err_envio_id_405" FOREIGN KEY ("envio_id") REFERENCES dimension_tech."integraciones_rrhh_envios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."integraciones_rrhh_errores" ADD CONSTRAINT "fk_integraciones_rrhh_err_resuelto_por_406" FOREIGN KEY ("resuelto_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."archivos" ADD CONSTRAINT "fk_archivos_subido_por_407" FOREIGN KEY ("subido_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."outbox_eventos" ADD CONSTRAINT "fk_outbox_eventos_dispositivo_id_408" FOREIGN KEY ("dispositivo_id") REFERENCES dimension_tech."dispositivos_acceso" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."outbox_eventos" ADD CONSTRAINT "fk_outbox_eventos_usuario_id_409" FOREIGN KEY ("usuario_id") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."outbox_eventos" ADD CONSTRAINT "fk_outbox_eventos_orden_id_410" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."outbox_eventos" ADD CONSTRAINT "fk_outbox_eventos_tarea_id_411" FOREIGN KEY ("tarea_id") REFERENCES dimension_tech."tareas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."outbox_eventos" ADD CONSTRAINT "fk_outbox_eventos_agenda_evento_id_412" FOREIGN KEY ("agenda_evento_id") REFERENCES dimension_tech."agenda_eventos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."sucursales" ADD CONSTRAINT "fk_sucursales_organizacion_id_413" FOREIGN KEY ("organizacion_id") REFERENCES dimension_tech."organizaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_tarifas_codigo_28" ON dimension_tech."tarifas" ("codigo");

ALTER TABLE dimension_tech."tarifas" ADD CONSTRAINT "fk_tarifas_creada_por_414" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarifas_detalles" ADD CONSTRAINT "fk_tarifas_detalles_tarifa_id_415" FOREIGN KEY ("tarifa_id") REFERENCES dimension_tech."tarifas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarifas_detalles" ADD CONSTRAINT "fk_tarifas_detalles_tipo_equipo_id_416" FOREIGN KEY ("tipo_equipo_id") REFERENCES dimension_tech."tipos_equipo" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarifas_detalles" ADD CONSTRAINT "fk_tarifas_detalles_marca_id_417" FOREIGN KEY ("marca_id") REFERENCES dimension_tech."marcas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tarifas_detalles" ADD CONSTRAINT "fk_tarifas_detalles_modelo_id_418" FOREIGN KEY ("modelo_id") REFERENCES dimension_tech."modelos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."transferencias_tesoreria" ADD CONSTRAINT "fk_transferencias_tesorer_cuenta_origen_id_419" FOREIGN KEY ("cuenta_origen_id") REFERENCES dimension_tech."tesoreria_cuentas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."transferencias_tesoreria" ADD CONSTRAINT "fk_transferencias_tesorer_cuenta_destino_id_420" FOREIGN KEY ("cuenta_destino_id") REFERENCES dimension_tech."tesoreria_cuentas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."transferencias_tesoreria" ADD CONSTRAINT "fk_transferencias_tesorer_tipo_cambio_id_421" FOREIGN KEY ("tipo_cambio_id") REFERENCES dimension_tech."tipos_cambio" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."transferencias_tesoreria" ADD CONSTRAINT "fk_transferencias_tesorer_movimiento_salida_id_422" FOREIGN KEY ("movimiento_salida_id") REFERENCES dimension_tech."tesoreria_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."transferencias_tesoreria" ADD CONSTRAINT "fk_transferencias_tesorer_movimiento_entrada_id_423" FOREIGN KEY ("movimiento_entrada_id") REFERENCES dimension_tech."tesoreria_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."transferencias_tesoreria" ADD CONSTRAINT "fk_transferencias_tesorer_creada_por_424" FOREIGN KEY ("creada_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."operaciones_pago" ADD CONSTRAINT "fk_operaciones_pago_medio_pago_id_425" FOREIGN KEY ("medio_pago_id") REFERENCES dimension_tech."medios_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."operaciones_pago" ADD CONSTRAINT "fk_operaciones_pago_cuenta_tesoreria_id_426" FOREIGN KEY ("cuenta_tesoreria_id") REFERENCES dimension_tech."tesoreria_cuentas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."operaciones_pago" ADD CONSTRAINT "fk_operaciones_pago_terminal_operacion_id_427" FOREIGN KEY ("terminal_operacion_id") REFERENCES dimension_tech."terminal_operaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."operaciones_pago" ADD CONSTRAINT "fk_operaciones_pago_creado_por_428" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_cliente_id_429" FOREIGN KEY ("cliente_id") REFERENCES dimension_tech."clientes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_proveedor_id_430" FOREIGN KEY ("proveedor_id") REFERENCES dimension_tech."proveedores" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_venta_id_431" FOREIGN KEY ("venta_id") REFERENCES dimension_tech."ventas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_orden_id_432" FOREIGN KEY ("orden_id") REFERENCES dimension_tech."ordenes" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_proveedor_factura_id_433" FOREIGN KEY ("proveedor_factura_id") REFERENCES dimension_tech."proveedor_facturas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_creado_por_434" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."documentos_cuenta_corriente" ADD CONSTRAINT "fk_documentos_cuenta_corr_documento_relacionado__435" FOREIGN KEY ("documento_relacionado_id") REFERENCES dimension_tech."documentos_cuenta_corriente" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_aplicaciones" ADD CONSTRAINT "fk_pagos_aplicaciones_operacion_pago_id_436" FOREIGN KEY ("operacion_pago_id") REFERENCES dimension_tech."operaciones_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_aplicaciones" ADD CONSTRAINT "fk_pagos_aplicaciones_documento_cuenta_corri_437" FOREIGN KEY ("documento_cuenta_corriente_id") REFERENCES dimension_tech."documentos_cuenta_corriente" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_aplicaciones" ADD CONSTRAINT "fk_pagos_aplicaciones_aplicado_por_438" FOREIGN KEY ("aplicado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."pagos_aplicaciones" ADD CONSTRAINT "fk_pagos_aplicaciones_reversa_de_id_439" FOREIGN KEY ("reversa_de_id") REFERENCES dimension_tech."pagos_aplicaciones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tesoreria_movimientos" ADD CONSTRAINT "fk_tesoreria_movimientos_cuenta_tesoreria_id_440" FOREIGN KEY ("cuenta_tesoreria_id") REFERENCES dimension_tech."tesoreria_cuentas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tesoreria_movimientos" ADD CONSTRAINT "fk_tesoreria_movimientos_operacion_pago_id_441" FOREIGN KEY ("operacion_pago_id") REFERENCES dimension_tech."operaciones_pago" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tesoreria_movimientos" ADD CONSTRAINT "fk_tesoreria_movimientos_transferencia_id_442" FOREIGN KEY ("transferencia_id") REFERENCES dimension_tech."transferencias_tesoreria" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tesoreria_movimientos" ADD CONSTRAINT "fk_tesoreria_movimientos_movimiento_reversa_id_443" FOREIGN KEY ("movimiento_reversa_id") REFERENCES dimension_tech."tesoreria_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."tesoreria_movimientos" ADD CONSTRAINT "fk_tesoreria_movimientos_creado_por_444" FOREIGN KEY ("creado_por") REFERENCES dimension_tech."usuarios" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."terminal_operaciones" ADD CONSTRAINT "fk_terminal_operaciones_integracion_terminal_i_445" FOREIGN KEY ("integracion_terminal_id") REFERENCES dimension_tech."integraciones_terminales" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_movimientos" ADD CONSTRAINT "fk_caja_movimientos_caja_id_446" FOREIGN KEY ("caja_id") REFERENCES dimension_tech."cajas" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_movimientos" ADD CONSTRAINT "fk_caja_movimientos_caja_sesion_id_447" FOREIGN KEY ("caja_sesion_id") REFERENCES dimension_tech."caja_sesiones" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech."caja_movimientos" ADD CONSTRAINT "fk_caja_movimientos_tesoreria_movimiento_i_448" FOREIGN KEY ("tesoreria_movimiento_id") REFERENCES dimension_tech."tesoreria_movimientos" (id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX "uq_caja_movimientos_tesoreria_movimiento_id_29" ON dimension_tech."caja_movimientos" ("tesoreria_movimiento_id");

-- Índices únicos compuestos explícitos del diccionario.
CREATE UNIQUE INDEX uq_modelos_marca_nombre_variante ON dimension_tech.modelos (marca_id, nombre, COALESCE(variante, ''));
CREATE UNIQUE INDEX uq_ordenes_anio_secuencia ON dimension_tech.ordenes (anio, secuencia_anual);
CREATE UNIQUE INDEX uq_orden_secuencias_sucursal_anio ON dimension_tech.orden_secuencias (sucursal_id, anio);
CREATE UNIQUE INDEX uq_presupuesto_versiones_numero ON dimension_tech.presupuesto_versiones (presupuesto_id, numero_version);
CREATE UNIQUE INDEX uq_resultados_pruebas_control_catalogo ON dimension_tech.resultados_pruebas (control_calidad_id, catalogo_prueba_id);
CREATE UNIQUE INDEX uq_productos_compatibilidades_compuesto ON dimension_tech.productos_compatibilidades (producto_id, modelo_id, tipo_compatibilidad);
CREATE UNIQUE INDEX uq_productos_codigos_proveedor_codigo ON dimension_tech.productos_codigos_proveedor (proveedor_id, codigo_proveedor);
CREATE UNIQUE INDEX uq_inventario_existencias_producto_deposito ON dimension_tech.inventario_existencias (producto_id, deposito_id);
CREATE UNIQUE INDEX uq_sucursales_organizacion_codigo ON dimension_tech.sucursales (organizacion_id, codigo);
CREATE UNIQUE INDEX uq_rol_permisos_rol_permiso_alcance ON dimension_tech.rol_permisos (rol_id, permiso_id, alcance);
CREATE UNIQUE INDEX uq_metricas_diarias_dimension ON dimension_tech.metricas_diarias (sucursal_id, fecha, metrica_codigo, (md5(dimension::text)));
CREATE UNIQUE INDEX uq_metricas_mensuales_dimension ON dimension_tech.metricas_mensuales (sucursal_id, periodo, metrica_codigo, (md5(dimension::text)));
CREATE UNIQUE INDEX uq_operaciones_pago_id_externo ON dimension_tech.operaciones_pago (proveedor, cuenta_proveedor_ref, ambiente, id_externo) WHERE id_externo IS NOT NULL;
CREATE UNIQUE INDEX uq_operaciones_pago_idempotencia ON dimension_tech.operaciones_pago (proveedor, cuenta_proveedor_ref, ambiente, clave_idempotencia) WHERE clave_idempotencia IS NOT NULL;
CREATE UNIQUE INDEX uq_terminal_operaciones_idempotencia ON dimension_tech.terminal_operaciones (integracion_terminal_id, ambiente, clave_idempotencia);
CREATE UNIQUE INDEX uq_terminal_operaciones_orden_externa ON dimension_tech.terminal_operaciones (integracion_terminal_id, ambiente, orden_externa_id) WHERE orden_externa_id IS NOT NULL;
CREATE UNIQUE INDEX uq_webhook_eventos_externo ON dimension_tech.webhook_eventos (proveedor, cuenta_proveedor_ref, tipo_evento, id_evento_externo);
CREATE UNIQUE INDEX uq_caja_movimientos_tesoreria ON dimension_tech.caja_movimientos (tesoreria_movimiento_id);

-- TODO antes de homologación:
-- 1) Agregar CHECKs XOR y CHECKs condicionales descritos en el diccionario.
-- 2) Revisar unicidad parcial/normalizada, numeración y alcance por sucursal.
-- 3) Revisar índices de búsqueda y performance con EXPLAIN y datos sintéticos.
-- 4) Probar creación desde base vacía, rollback, concurrencia, reversas y ciclos FK.
-- 5) Revisar el esquema con un DBA y validar los campos fiscales con contador.

COMMIT;

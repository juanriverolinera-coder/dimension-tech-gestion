package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ar.com.dimensiontech.gestion.admin.AdministrationController;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointOrderGateway;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointPosService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.sales.SalesService.TransferConfirmation;
import ar.com.dimensiontech.gestion.sales.SalesService.QrConfirmation;
import ar.com.dimensiontech.gestion.sales.SalesService;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalController;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalController.ManualRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/dimension_tech_auth_test}",
        "spring.datasource.username=${DB_USER:${SCHEMA_TEST_DB_USER:dimension_tech_test_runner}}",
        "spring.datasource.password=${DB_PASSWORD:${SCHEMA_TEST_DB_PASSWORD:}}",
        "integrations.mercado-pago.enabled=true",
        "integrations.mercado-pago.environment=sandbox",
        "integrations.mercado-pago.account-reference=sandbox-account",
        "integrations.mercado-pago.access-token-secret-reference=TEST_POINT_TOKEN",
        "integrations.mercado-pago.webhook-secret-reference=TEST_POINT_WEBHOOK",
        "integrations.mercado-pago.reconciliation-delay-ms=3600000",
        "integrations.mercado-pago.reconciliation-initial-delay-ms=3600000",
        "integrations.mercado-pago.webhook-worker-delay-ms=3600000",
        "integrations.mercado-pago.webhook-worker-initial-delay-ms=3600000"
})
class AuthServiceIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AuthService auth;
    @Autowired private AdministrationController administration;
    @Autowired private CredentialEncoder encoder;
    @Autowired private SessionTokenGenerator sessionTokens;
    @Autowired private ar.com.dimensiontech.gestion.customers.CustomerService customers;
    @Autowired private ar.com.dimensiontech.gestion.equipment.EquipmentService equipment;
    @Autowired private ar.com.dimensiontech.gestion.orders.OrderService orders;
    @Autowired private ar.com.dimensiontech.gestion.interventions.InterventionService interventions;
    @Autowired private ar.com.dimensiontech.gestion.inventory.InventoryService inventory;
    @Autowired private ar.com.dimensiontech.gestion.budgets.BudgetService budgets;
    @Autowired private ar.com.dimensiontech.gestion.budgets.TariffService tariffs;
    @Autowired private ar.com.dimensiontech.gestion.purchases.PurchaseService purchases;
    @Autowired private ar.com.dimensiontech.gestion.cash.CashService cash;
    @Autowired private ar.com.dimensiontech.gestion.treasury.TreasuryService treasury;
    @Autowired private ar.com.dimensiontech.gestion.treasury.BankReconciliationService reconciliations;
    @Autowired private ar.com.dimensiontech.gestion.sales.SalesService sales;
    @Autowired private ar.com.dimensiontech.gestion.sales.SalesReturnsService salesReturns;
    @Autowired private ar.com.dimensiontech.gestion.sales.SalesExchangeService salesExchanges;
    @Autowired private ar.com.dimensiontech.gestion.quality.QualityService quality;
    @Autowired private ar.com.dimensiontech.gestion.suppliers.SupplierService suppliers;
    @Autowired private PointTerminalController terminalController;
    @Autowired private PointPosService pointPos;
    @Autowired private ar.com.dimensiontech.gestion.integrations.mercadopago.PointSettlementReconciliationService pointSettlementReconciliation;
    @MockBean private PointOrderGateway pointGateway;
    @Autowired private ar.com.dimensiontech.gestion.integrations.mercadopago.PointOrderReconciliationWorker pointReconciliation;

    private UUID adminUser;
    private UUID adminPerson;
    private UUID adminEmployee;
    private UUID adminRole;
    private AuthService.SessionUser adminSession;

    @BeforeEach
    void createMinimalAuthSchemaAndAdmin() {
        String databaseName = jdbc.queryForObject("SELECT current_database()", String.class);
        if (!"dimension_tech_test".equals(databaseName)
                && !"dimension_tech_auth_test".equals(databaseName)) {
            throw new IllegalStateException(
                    "AuthServiceIntegrationTest solo puede ejecutarse en una base aislada de pruebas");
        }
        jdbc.execute("DROP SCHEMA IF EXISTS dimension_tech CASCADE");
        jdbc.execute("CREATE SCHEMA dimension_tech");
        jdbc.execute("""
                CREATE TABLE dimension_tech.personas (
                    id UUID PRIMARY KEY,
                    nombres VARCHAR(120),
                    apellidos VARCHAR(120),
                    tipo_documento VARCHAR(16),
                    numero_documento VARCHAR(32),
                    pais_documento CHAR(2),
                    email_principal VARCHAR(254),
                    telefono_principal VARCHAR(32),
                    observaciones TEXT,
                    estado VARCHAR(16),
                    creado_en TIMESTAMPTZ,
                    actualizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.sucursales (
                    id UUID PRIMARY KEY, codigo VARCHAR(24), nombre VARCHAR(120), zona_horaria VARCHAR(64), estado VARCHAR(16)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.estados_orden (
                    id UUID PRIMARY KEY, codigo VARCHAR(32), nombre VARCHAR(64),
                    orden_visual SMALLINT, es_final BOOLEAN, activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_secuencias (
                    id UUID PRIMARY KEY, sucursal_id UUID NOT NULL, anio SMALLINT NOT NULL,
                    ultimo_numero BIGINT NOT NULL, actualizado_en TIMESTAMPTZ NOT NULL,
                    UNIQUE(sucursal_id, anio)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ordenes (
                    id UUID PRIMARY KEY, numero_orden VARCHAR(20), secuencia_anual BIGINT,
                    anio SMALLINT, sucursal_id UUID, cliente_id UUID, equipo_id UUID,
                    estado_orden_id UUID, prioridad VARCHAR(16), canal_ingreso VARCHAR(20),
                    fecha_recepcion TIMESTAMPTZ, fecha_prometida TIMESTAMPTZ,
                    fecha_cierre TIMESTAMPTZ, resultado_final VARCHAR(24),
                    saldo_pendiente_snapshot NUMERIC(18,2), observaciones_generales TEXT,
                    creado_por UUID, creado_en TIMESTAMPTZ, actualizado_en TIMESTAMPTZ,
                    UNIQUE(sucursal_id, anio, secuencia_anual)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_recepciones (
                    id UUID PRIMARY KEY, orden_id UUID, recibido_por UUID,
                    falla_declarada TEXT, antecedentes_declarados TEXT, accesorios_declarados TEXT,
                    patron_bloqueo_declarado BOOLEAN, consentimiento_diagnostico BOOLEAN,
                    consentimiento_datos BOOLEAN, condiciones_aceptadas_version VARCHAR(32),
                    creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_recepcion_idempotencia (
                    sucursal_id UUID NOT NULL, idempotency_key VARCHAR(100) NOT NULL,
                    request_hash CHAR(64) NOT NULL, orden_id UUID, creado_por UUID NOT NULL,
                    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
                    PRIMARY KEY (sucursal_id, idempotency_key), UNIQUE (orden_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.catalogo_pruebas (
                    id UUID PRIMARY KEY, codigo VARCHAR(32), nombre VARCHAR(120), descripcion TEXT,
                    categoria VARCHAR(32), obligatoria_por_defecto BOOLEAN, activa BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.controles_calidad (
                    id UUID PRIMARY KEY, orden_id UUID, intervencion_id UUID, tipo_control VARCHAR(16),
                    resultado_general VARCHAR(16), tecnico_revisor_id UUID, excepcion_aprobada_por UUID,
                    motivo_excepcion TEXT, iniciado_en TIMESTAMPTZ, finalizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.resultados_pruebas (
                    id UUID PRIMARY KEY, control_calidad_id UUID, catalogo_prueba_id UUID,
                    resultado VARCHAR(20), obligatorio_en_este_caso BOOLEAN, observaciones TEXT,
                    evidencia_archivo_id UUID, probado_por UUID, probado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas (
                    id UUID PRIMARY KEY, numero_venta VARCHAR(24), sucursal_id UUID, caja_id UUID,
                    caja_sesion_id UUID, cliente_id UUID, vendedor_id UUID, estado VARCHAR(20),
                    moneda CHAR(3), subtotal NUMERIC(18,2), descuentos NUMERIC(18,2),
                    impuestos NUMERIC(18,2), total NUMERIC(18,2), confirmado_en TIMESTAMPTZ,
                    confirmado_por UUID, creado_en TIMESTAMPTZ, anulada_en TIMESTAMPTZ,
                    motivo_anulacion TEXT, idempotencia VARCHAR(128) UNIQUE, payload_hash CHAR(64)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_detalles (
                    id UUID PRIMARY KEY, venta_id UUID, producto_id UUID, deposito_id UUID,
                    descripcion_snapshot VARCHAR(240), sku_snapshot VARCHAR(48),
                    cantidad NUMERIC(18,4), costo_unitario_snapshot NUMERIC(18,2),
                    precio_unitario NUMERIC(18,2), descuento_unitario NUMERIC(18,2),
                    impuesto_unitario NUMERIC(18,2), subtotal NUMERIC(18,2), movimiento_stock_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_devoluciones (
                    id UUID PRIMARY KEY, venta_id UUID, numero_devolucion VARCHAR(24), cliente_id UUID,
                    estado VARCHAR(20), motivo TEXT, tipo_reintegro VARCHAR(20), aprobada_por UUID,
                    ejecutada_en TIMESTAMPTZ, creado_en TIMESTAMPTZ, idempotencia VARCHAR(128) UNIQUE,
                    payload_hash CHAR(64)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_devoluciones_detalles (
                    id UUID PRIMARY KEY, devolucion_id UUID, venta_detalle_id UUID,
                    cantidad NUMERIC(18,4), importe_reintegrado NUMERIC(18,2), estado_producto VARCHAR(20),
                    movimiento_stock_id UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_devoluciones_pagos (
                    id UUID PRIMARY KEY, devolucion_id UUID, operacion_pago_original_id UUID,
                    operacion_pago_reintegro_id UUID, importe NUMERIC(18,2), moneda CHAR(3),
                    idempotencia VARCHAR(128) UNIQUE, creado_por UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_devoluciones_origenes (
                    id UUID PRIMARY KEY, devolucion_id UUID, tipo_origen VARCHAR(16),
                    operacion_pago_original_id UUID, compensacion_id UUID,
                    importe NUMERIC(18,2), moneda CHAR(3), idempotencia VARCHAR(128) UNIQUE,
                    creado_por UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_devoluciones (
                    id UUID PRIMARY KEY, tipo_devolucion VARCHAR(20), venta_detalle_id UUID,
                    producto_id UUID, cantidad NUMERIC(18,4), motivo TEXT, estado VARCHAR(20),
                    resolucion VARCHAR(24), deposito_cuarentena_id UUID, movimiento_stock_id UUID,
                    creado_por UUID, creado_en TIMESTAMPTZ, resuelto_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.operaciones_pago (
                    id UUID PRIMARY KEY, tipo_operacion VARCHAR(32), estado VARCHAR(24),
                    medio_pago_id UUID, cuenta_tesoreria_id UUID, terminal_operacion_id UUID,
                    proveedor VARCHAR(32), ambiente VARCHAR(16), cuenta_proveedor_ref VARCHAR(128),
                    id_externo VARCHAR(128), referencia_interna VARCHAR(64),
                    clave_idempotencia VARCHAR(128), importe NUMERIC(18,2), moneda CHAR(3),
                    iniciado_en TIMESTAMPTZ, confirmado_en TIMESTAMPTZ, creado_por UUID,
                    creado_en TIMESTAMPTZ, actualizado_en TIMESTAMPTZ,
                    venta_id UUID, caja_sesion_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.mercado_pago_instalacion (
                    id SMALLINT PRIMARY KEY, acceso_ref VARCHAR(128), publica_ref VARCHAR(128),
                    cuenta_externa_ref VARCHAR(128), verificada_en TIMESTAMPTZ, habilitada BOOLEAN, ambiente VARCHAR(12)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.configuracion_integraciones (
                    id UUID PRIMARY KEY, proveedor VARCHAR(40), producto VARCHAR(40),
                    ambiente VARCHAR(16), cuenta_externa_ref VARCHAR(128),
                    referencia_secreto VARCHAR(128), endpoint_base VARCHAR(255),
                    estado VARCHAR(16), configurada_por UUID, creada_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.integraciones_terminales (
                    id UUID PRIMARY KEY, configuracion_integracion_id UUID,
                    sucursal_id UUID, caja_id UUID, terminal_id_externo VARCHAR(128),
                    pos_id_externo VARCHAR(128), store_id_externo VARCHAR(128),
                    modelo VARCHAR(48), operating_mode VARCHAR(24),
                    estado_vinculacion VARCHAR(16), verificado_en TIMESTAMPTZ, activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.terminal_operaciones (
                    id UUID PRIMARY KEY, integracion_terminal_id UUID, proveedor VARCHAR(32),
                    ambiente VARCHAR(12), orden_externa_id VARCHAR(128), terminal_id_externo VARCHAR(128),
                    referencia_externa VARCHAR(64), clave_idempotencia VARCHAR(128),
                    importe NUMERIC(18,2), moneda CHAR(3), estado VARCHAR(24),
                    expira_en TIMESTAMPTZ, solicitado_en TIMESTAMPTZ, actualizado_en TIMESTAMPTZ,
                    request_saneado JSONB NOT NULL, response_saneada JSONB,
                    venta_id UUID, caja_sesion_id UUID, cancel_idempotency_key VARCHAR(128),
                    cancel_payload_hash CHAR(64), cancel_requested_en TIMESTAMPTZ,
                    cancel_reason TEXT, cancel_response_saneada JSONB
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.documentos_cuenta_corriente (
                    id UUID PRIMARY KEY, tipo VARCHAR(24), cliente_id UUID, venta_id UUID,
                    orden_id UUID, proveedor_id UUID, proveedor_factura_id UUID, numero_documento VARCHAR(48),
                    documento_relacionado_id UUID, creado_por UUID, fecha_emision DATE,
                    fecha_vencimiento DATE, importe_original NUMERIC(18,2), moneda CHAR(3),
                    estado VARCHAR(16), creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.pagos_aplicaciones (
                    id UUID PRIMARY KEY, operacion_pago_id UUID, documento_cuenta_corriente_id UUID,
                    importe_aplicado_pago NUMERIC(18,2), moneda_pago CHAR(3),
                    importe_aplicado_documento NUMERIC(18,2), moneda_documento CHAR(3),
                    tipo_cambio_snapshot NUMERIC(18,6), aplicado_en TIMESTAMPTZ,
                    aplicado_por UUID, reversa_de_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.cajas (
                    id UUID PRIMARY KEY, sucursal_id UUID, codigo VARCHAR(24), nombre VARCHAR(80),
                    moneda_base CHAR(3), estado VARCHAR(16), requiere_apertura BOOLEAN, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.puestos_pos (
                    id UUID PRIMARY KEY, sucursal_id UUID, caja_id UUID, codigo VARCHAR(24),
                    nombre VARCHAR(80), dispositivo_id UUID, activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.caja_sesiones (
                    id UUID PRIMARY KEY, caja_id UUID, puesto_pos_id UUID, abierta_por UUID,
                    abierta_en TIMESTAMPTZ, fondo_inicial NUMERIC(18,2), moneda CHAR(3),
                    estado VARCHAR(16), cerrada_en TIMESTAMPTZ, cierre_id UUID,
                    numero_operativo BIGINT GENERATED BY DEFAULT AS IDENTITY
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tesoreria_cuentas (
                    id UUID PRIMARY KEY, sucursal_id UUID, codigo VARCHAR(32), nombre VARCHAR(100),
                    tipo VARCHAR(20), proveedor VARCHAR(32), moneda CHAR(3),
                    identificador_externo VARCHAR(128), referencia_secreto VARCHAR(128), activa BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.medios_pago_cuentas (
                    id UUID PRIMARY KEY, medio_pago_id UUID, sucursal_id UUID,
                    cuenta_tesoreria_id UUID, moneda CHAR(3), activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.documentos_compensaciones (
                    id UUID PRIMARY KEY, documento_credito_id UUID, documento_deuda_id UUID,
                    importe NUMERIC(18,2), moneda CHAR(3), referencia_tipo VARCHAR(24),
                    referencia_id UUID, idempotencia VARCHAR(128) UNIQUE, aplicado_por UUID, aplicado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.documentos_compensaciones_reversas (
                    id UUID PRIMARY KEY, compensacion_id UUID, devolucion_id UUID,
                    importe NUMERIC(18,2), idempotencia VARCHAR(128) UNIQUE, aplicado_por UUID, aplicado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_cambios (
                    id UUID PRIMARY KEY, numero_cambio VARCHAR(24), venta_original_id UUID,
                    devolucion_id UUID, venta_reemplazo_id UUID, documento_credito_id UUID,
                    documento_deuda_reemplazo_id UUID, importe_articulos_devuelto NUMERIC(18,2),
                    importe_reemplazo NUMERIC(18,2), importe_credito_aplicado NUMERIC(18,2),
                    diferencia_cobrada NUMERIC(18,2), saldo_favor_restante NUMERIC(18,2),
                    estado VARCHAR(20), motivo TEXT, idempotencia VARCHAR(128), payload_hash CHAR(64),
                    creado_por UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ventas_cambios_detalles (
                    id UUID PRIMARY KEY, cambio_id UUID, tipo_linea VARCHAR(12),
                    devolucion_detalle_id UUID, venta_reemplazo_detalle_id UUID,
                    cantidad NUMERIC(18,4), valor NUMERIC(18,2)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tesoreria_movimientos (
                    id UUID PRIMARY KEY, cuenta_tesoreria_id UUID, operacion_pago_id UUID,
                    transferencia_id UUID, tipo_movimiento VARCHAR(32), sentido VARCHAR(8),
                    importe NUMERIC(18,2), moneda CHAR(3), fecha_hora TIMESTAMPTZ,
                    referencia_externa VARCHAR(128), movimiento_reversa_id UUID,
                    creado_por UUID, creado_en TIMESTAMPTZ, idempotencia VARCHAR(128) UNIQUE
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.transferencias_tesoreria (
                    id UUID PRIMARY KEY, cuenta_origen_id UUID, cuenta_destino_id UUID,
                    importe_origen NUMERIC(18,2), moneda_origen CHAR(3),
                    importe_destino NUMERIC(18,2), moneda_destino CHAR(3), tipo_cambio_id UUID,
                    estado VARCHAR(16), referencia VARCHAR(128), movimiento_salida_id UUID,
                    movimiento_entrada_id UUID, creada_por UUID, creada_en TIMESTAMPTZ,
                    confirmada_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.conciliaciones_bancarias (
                    id UUID PRIMARY KEY, cuenta_tesoreria_id UUID, fecha_desde DATE, fecha_hasta DATE,
                    moneda CHAR(3), saldo_inicial_extracto NUMERIC(18,2), saldo_final_extracto NUMERIC(18,2),
                    saldo_final_libro NUMERIC(18,2), diferencia NUMERIC(18,2), referencia_extracto VARCHAR(128),
                    estado VARCHAR(20), idempotencia VARCHAR(128), payload_hash CHAR(64),
                    creado_por UUID, creado_en TIMESTAMPTZ, cerrado_por UUID, cerrado_en TIMESTAMPTZ,
                    observaciones TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.conciliaciones_bancarias_detalles (
                    id UUID PRIMARY KEY, conciliacion_id UUID, movimiento_tesoreria_id UUID,
                    clave_externa VARCHAR(128), fecha_movimiento DATE, descripcion TEXT,
                    importe NUMERIC(18,2), sentido VARCHAR(8), estado VARCHAR(20), creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.caja_movimientos (
                    id UUID PRIMARY KEY, caja_id UUID, caja_sesion_id UUID,
                    tesoreria_movimiento_id UUID, tipo_movimiento VARCHAR(32), creado_en TIMESTAMPTZ, medio_pago_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.caja_cierres (
                    id UUID PRIMARY KEY, caja_sesion_id UUID, tipo_cierre VARCHAR(16), estado VARCHAR(16),
                    saldo_teorico NUMERIC(18,2), saldo_contado NUMERIC(18,2), diferencia NUMERIC(18,2),
                    cerrado_por UUID, cerrado_en TIMESTAMPTZ, aprobado_por UUID, motivo_diferencia TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.caja_cierres_detalles (
                    id UUID PRIMARY KEY, cierre_id UUID, moneda CHAR(3), medio_pago_id UUID,
                    saldo_teorico NUMERIC(18,2), saldo_contado NUMERIC(18,2), diferencia NUMERIC(18,2)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.medios_pago (
                    id UUID PRIMARY KEY, codigo VARCHAR(32), nombre VARCHAR(80), proveedor VARCHAR(32),
                    requiere_confirmacion BOOLEAN, afecta_caja_fisica BOOLEAN, activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.organizaciones (
                    id UUID PRIMARY KEY, razon_social VARCHAR(180), nombre_fantasia VARCHAR(180)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.proveedores (
                    id UUID PRIMARY KEY, persona_id UUID, organizacion_id UUID,
                    codigo_proveedor VARCHAR(24), estado VARCHAR(16), condicion_pago VARCHAR(24),
                    plazo_pago_dias SMALLINT, moneda_preferida CHAR(3), cuit_validado_en TIMESTAMPTZ,
                    observaciones TEXT, creado_en TIMESTAMPTZ, actualizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.proveedor_facturas (
                    id UUID PRIMARY KEY, proveedor_id UUID, orden_compra_id UUID, recepcion_id UUID,
                    tipo_comprobante VARCHAR(16), punto_venta INTEGER, numero_comprobante VARCHAR(32),
                    fecha_emision DATE, fecha_vencimiento DATE, moneda CHAR(3), neto NUMERIC(18,2),
                    impuestos NUMERIC(18,2), total NUMERIC(18,2), archivo_id UUID,
                    estado_validacion VARCHAR(20), validada_por UUID, validada_en TIMESTAMPTZ,
                    creado_en TIMESTAMPTZ, idempotencia VARCHAR(128), payload_hash CHAR(64)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.proveedor_pagos (
                    id UUID PRIMARY KEY, proveedor_id UUID, operacion_pago_id UUID, estado VARCHAR(20),
                    importe NUMERIC(18,2), moneda CHAR(3), fecha_programada DATE, solicitado_por UUID,
                    aprobado_por UUID, confirmado_en TIMESTAMPTZ, observaciones TEXT,
                    idempotencia VARCHAR(128), payload_hash CHAR(64)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.proveedor_pagos_aplicaciones (
                    id UUID PRIMARY KEY, proveedor_pago_id UUID, proveedor_factura_id UUID,
                    importe_aplicado NUMERIC(18,2), moneda CHAR(3), aplicado_en TIMESTAMPTZ,
                    aplicado_por UUID, reversa_de_id UUID, idempotencia VARCHAR(128),
                    payload_hash CHAR(64), cuenta_corriente_aplicacion_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ordenes_compra (
                    id UUID PRIMARY KEY, numero_orden_compra VARCHAR(24), proveedor_id UUID,
                    sucursal_id UUID, cotizacion_compra_id UUID, estado VARCHAR(20), moneda CHAR(3),
                    subtotal NUMERIC(18,2), impuestos NUMERIC(18,2), envio NUMERIC(18,2),
                    total NUMERIC(18,2), fecha_emision TIMESTAMPTZ, fecha_entrega_estimada DATE,
                    aprobada_por UUID, aprobada_en TIMESTAMPTZ, observaciones TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.ordenes_compra_detalles (
                    id UUID PRIMARY KEY, orden_compra_id UUID, producto_id UUID,
                    descripcion_snapshot VARCHAR(240), cantidad_pedida NUMERIC(18,4),
                    cantidad_cancelada NUMERIC(18,4), costo_unitario NUMERIC(18,2),
                    descuento_unitario NUMERIC(18,2), impuesto_unitario NUMERIC(18,2),
                    subtotal NUMERIC(18,2), moneda CHAR(3)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.compras_recepciones (
                    id UUID PRIMARY KEY, orden_compra_id UUID, numero_recepcion VARCHAR(24),
                    deposito_id UUID, remito_proveedor VARCHAR(100), recibido_por UUID,
                    estado VARCHAR(16), recibida_en TIMESTAMPTZ, confirmada_en TIMESTAMPTZ,
                    observaciones TEXT, idempotencia VARCHAR(128) UNIQUE, payload_hash CHAR(64)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.compras_recepciones_detalles (
                    id UUID PRIMARY KEY, recepcion_id UUID, orden_compra_detalle_id UUID,
                    cantidad_esperada NUMERIC(18,4), cantidad_recibida NUMERIC(18,4),
                    cantidad_aceptada NUMERIC(18,4), cantidad_rechazada NUMERIC(18,4),
                    costo_unitario_snapshot NUMERIC(18,2), movimiento_stock_id UUID, observaciones TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tarifas (
                    id UUID PRIMARY KEY, codigo VARCHAR(24) UNIQUE, nombre VARCHAR(80),
                    descripcion TEXT, es_predeterminada BOOLEAN, activa BOOLEAN,
                    creada_por UUID, creada_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tarifas_versiones (
                    id UUID PRIMARY KEY, tarifa_id UUID, moneda CHAR(3), formula_tipo VARCHAR(24),
                    formula_config JSONB, vigente_desde TIMESTAMPTZ, vigente_hasta TIMESTAMPTZ,
                    creada_por UUID, creada_en TIMESTAMPTZ, motivo TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tarifas_detalles (
                    id UUID PRIMARY KEY, tarifa_version_id UUID, codigo_trabajo VARCHAR(48),
                    descripcion VARCHAR(160), tipo_equipo_id UUID, marca_id UUID, modelo_id UUID,
                    importe NUMERIC(18,2), porcentaje NUMERIC(8,4), minimo NUMERIC(18,2),
                    maximo NUMERIC(18,2), activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.presupuestos (
                    id UUID PRIMARY KEY, orden_id UUID, numero_presupuesto VARCHAR(24),
                    estado VARCHAR(20), version_actual_id UUID, creado_por UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.presupuesto_versiones (
                    id UUID PRIMARY KEY, presupuesto_id UUID, numero_version INTEGER,
                    tarifa_version_id UUID, moneda CHAR(3), subtotal_repuestos NUMERIC(18,2),
                    subtotal_mano_obra NUMERIC(18,2), descuentos NUMERIC(18,2), impuestos NUMERIC(18,2),
                    total NUMERIC(18,2), vigencia_hasta TIMESTAMPTZ, condiciones TEXT,
                    snapshot_costos_precios JSONB, creada_por UUID, creada_en TIMESTAMPTZ,
                    UNIQUE(presupuesto_id, numero_version)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.presupuesto_detalles (
                    id UUID PRIMARY KEY, presupuesto_version_id UUID, tipo_detalle VARCHAR(20),
                    producto_id UUID, tarifa_detalle_id UUID, descripcion_snapshot VARCHAR(240),
                    cantidad NUMERIC(18,4), costo_unitario_snapshot NUMERIC(18,2),
                    precio_unitario NUMERIC(18,2), subtotal NUMERIC(18,2),
                    garantia_dias SMALLINT, orden_visual SMALLINT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.autorizaciones_presupuesto (
                    id UUID PRIMARY KEY, presupuesto_version_id UUID, cliente_id UUID,
                    persona_que_responde_id UUID, autorizacion_id UUID, resultado VARCHAR(16),
                    canal VARCHAR(20), evidencia_archivo_id UUID, mensaje_externo_id UUID,
                    respondido_en TIMESTAMPTZ, registrado_por UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.productos (
                    sucursal_id UUID,
                    id UUID PRIMARY KEY, sku VARCHAR(48), nombre VARCHAR(180), categoria_id UUID,
                    tipo_producto VARCHAR(24), unidad_medida VARCHAR(16), controla_stock BOOLEAN,
                    permite_stock_negativo BOOLEAN, requiere_numero_serie BOOLEAN,
                    costo_referencia_actual NUMERIC(18,2), moneda_costo_referencia CHAR(3),
                    precio_venta_actual NUMERIC(18,2), moneda_precio_venta CHAR(3), stock_minimo NUMERIC(18,4), estado VARCHAR(16), creado_en TIMESTAMPTZ,
                    actualizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.depositos (
                    id UUID PRIMARY KEY, sucursal_id UUID, activo BOOLEAN
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_salon_saldos (
                  producto_id UUID NOT NULL, deposito_id UUID NOT NULL, cantidad NUMERIC(18,4) NOT NULL,
                  PRIMARY KEY (producto_id, deposito_id)
                );
                CREATE TABLE dimension_tech.inventario_existencias (
                    id UUID PRIMARY KEY, producto_id UUID, deposito_id UUID,
                    cantidad_fisica NUMERIC(18,4), cantidad_reservada NUMERIC(18,4),
                    cantidad_bloqueada NUMERIC(18,4), cantidad_disponible NUMERIC(18,4),
                    actualizado_en TIMESTAMPTZ, version BIGINT,
                    UNIQUE(producto_id, deposito_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_reservas (
                    id UUID PRIMARY KEY, producto_id UUID, deposito_id UUID, cantidad NUMERIC(18,4),
                    orden_id UUID, intervencion_id UUID, venta_id UUID, estado VARCHAR(16), reservada_por UUID,
                    reservada_en TIMESTAMPTZ, vence_en TIMESTAMPTZ, liberada_en TIMESTAMPTZ,
                    motivo_liberacion TEXT, idempotencia VARCHAR(128) UNIQUE,
                    venta_detalle_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_movimientos (
                    id UUID PRIMARY KEY, producto_id UUID, deposito_id UUID, tipo_movimiento VARCHAR(32),
                    cantidad NUMERIC(18,4), sentido VARCHAR(8), costo_unitario_snapshot NUMERIC(18,2),
                    moneda_costo CHAR(3), orden_id UUID, intervencion_id UUID, venta_detalle_id UUID,
                    compra_recepcion_detalle_id UUID, inventario_devolucion_id UUID,
                    motivo_ajuste TEXT, referencia VARCHAR(100), movimiento_relacionado_id UUID,
                    confirmado_por UUID, confirmado_en TIMESTAMPTZ, idempotencia VARCHAR(128) UNIQUE,
                    reserva_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_intervenciones (
                    id UUID PRIMARY KEY, orden_id UUID NOT NULL, tipo_intervencion VARCHAR(32),
                    descripcion TEXT, estado VARCHAR(20), prioridad VARCHAR(16),
                    inicio_estimado TIMESTAMPTZ, fin_estimado TIMESTAMPTZ,
                    iniciada_en TIMESTAMPTZ, completada_en TIMESTAMPTZ,
                    creado_por UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.intervencion_participantes (
                    id UUID PRIMARY KEY, intervencion_id UUID, empleado_id UUID,
                    funcion VARCHAR(20), asignado_por UUID, asignado_en TIMESTAMPTZ,
                    desasignado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.intervencion_periodos (
                    id UUID PRIMARY KEY, intervencion_id UUID, empleado_id UUID,
                    inicio_en TIMESTAMPTZ, fin_en TIMESTAMPTZ,
                    tipo_periodo VARCHAR(20), motivo TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_estados_historial (
                    id UUID PRIMARY KEY, orden_id UUID, estado_anterior_id UUID,
                    estado_nuevo_id UUID, actor_usuario_id UUID, motivo TEXT,
                    ocurrido_en TIMESTAMPTZ, correlacion_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tipos_equipo (
                    id UUID PRIMARY KEY, codigo VARCHAR(24), nombre VARCHAR(80),
                    requiere_imei BOOLEAN, estado VARCHAR(16)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.marcas (
                    id UUID PRIMARY KEY, nombre VARCHAR(100), estado VARCHAR(16), creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.modelos (
                    id UUID PRIMARY KEY, marca_id UUID, nombre VARCHAR(120),
                    codigo_fabricante VARCHAR(80), variante VARCHAR(80), estado VARCHAR(16), creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.equipos (
                    id UUID PRIMARY KEY, tipo_equipo_id UUID, marca_id UUID, modelo_id UUID,
                    fabricante_modelo_texto VARCHAR(160), color VARCHAR(48), capacidad VARCHAR(32),
                    numero_serie VARCHAR(100), observaciones_tecnicas TEXT,
                    creado_en TIMESTAMPTZ, actualizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.clientes (
                    id UUID PRIMARY KEY,
                    persona_id UUID,
                    organizacion_id UUID,
                    codigo_cliente VARCHAR(24),
                    origen_alta VARCHAR(24),
                    categoria VARCHAR(24),
                    limite_credito NUMERIC(18,2),
                    moneda_credito CHAR(3),
                    plazo_credito_dias SMALLINT,
                    requiere_aprobacion_credito BOOLEAN,
                    estado VARCHAR(16),
                    motivo_estado TEXT,
                    creado_en TIMESTAMPTZ,
                    actualizado_en TIMESTAMPTZ,
                    creado_por UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.clientes_equipos (
                    cliente_id UUID NOT NULL, equipo_id UUID NOT NULL, PRIMARY KEY (cliente_id, equipo_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.empleados (
                    id UUID PRIMARY KEY,
                    persona_id UUID NOT NULL,
                    legajo VARCHAR(24),
                    fecha_egreso DATE,
                    estado_laboral VARCHAR(20)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.roles (
                    id UUID PRIMARY KEY,
                    codigo VARCHAR(40) NOT NULL,
                    nombre VARCHAR(100),
                    activo BOOLEAN NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.areas (
                    id UUID PRIMARY KEY,
                    nombre VARCHAR(80) NOT NULL,
                    activa BOOLEAN NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.puestos (
                    id UUID PRIMARY KEY,
                    area_id UUID NOT NULL,
                    nombre VARCHAR(100) NOT NULL,
                    descripcion TEXT,
                    activo BOOLEAN NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.puesto_roles (
                    id UUID PRIMARY KEY,
                    puesto_id UUID NOT NULL,
                    rol_id UUID NOT NULL,
                    activo BOOLEAN NOT NULL,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.asignaciones_laborales (
                    id UUID PRIMARY KEY,
                    empleado_id UUID NOT NULL,
                    sucursal_id UUID NOT NULL,
                    area_id UUID NOT NULL,
                    puesto_id UUID NOT NULL,
                    supervisor_empleado_id UUID,
                    jornada VARCHAR(24),
                    vigente_desde DATE NOT NULL,
                    vigente_hasta DATE,
                    motivo_cambio TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.permisos (
                    id UUID PRIMARY KEY,
                    codigo VARCHAR(100) NOT NULL,
                    modulo VARCHAR(40) NOT NULL,
                    accion VARCHAR(40) NOT NULL,
                    recurso VARCHAR(60) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.rol_permisos (
                    id UUID PRIMARY KEY,
                    rol_id UUID NOT NULL,
                    permiso_id UUID NOT NULL,
                    alcance VARCHAR(20) NOT NULL,
                    creado_en TIMESTAMPTZ NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuario_permisos (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    permiso_id UUID NOT NULL,
                    efecto VARCHAR(8) NOT NULL,
                    sucursal_id UUID,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL,
                    vence_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuarios (
                    id UUID PRIMARY KEY,
                    persona_id UUID NOT NULL,
                    empleado_id UUID,
                    email_login VARCHAR(254) NOT NULL UNIQUE,
                    hash_credencial TEXT NOT NULL,
                    estado VARCHAR(16) NOT NULL,
                    mfa_obligatorio BOOLEAN NOT NULL,
                    ultimo_acceso_en TIMESTAMPTZ,
                    credencial_actualizada_en TIMESTAMPTZ NOT NULL,
                    creado_en TIMESTAMPTZ NOT NULL,
                    debe_cambiar_credencial BOOLEAN NOT NULL DEFAULT false,
                    credencial_temporal_hasta TIMESTAMPTZ,
                    intentos_fallidos SMALLINT NOT NULL DEFAULT 0,
                    bloqueado_hasta TIMESTAMPTZ,
                    ultimo_intento_fallido_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.asignacion_puestos_adicionales (
                    asignacion_id UUID NOT NULL REFERENCES dimension_tech.asignaciones_laborales(id) ON DELETE CASCADE,
                    puesto_id UUID NOT NULL REFERENCES dimension_tech.puestos(id),
                    asignado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
                    asignado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
                    PRIMARY KEY (asignacion_id, puesto_id)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuario_roles (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    rol_id UUID NOT NULL,
                    sucursal_id UUID,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL,
                    revocado_en TIMESTAMPTZ,
                    es_puesto BOOLEAN NOT NULL DEFAULT false,
                    puesto_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuario_sucursal_asignaciones (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    sucursal_id UUID NOT NULL,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL,
                    revocado_por UUID,
                    revocado_en TIMESTAMPTZ,
                    motivo VARCHAR(240)
                )
                """);
        jdbc.execute("""
                CREATE UNIQUE INDEX uq_test_usuario_sucursal_activa
                  ON dimension_tech.usuario_sucursal_asignaciones(usuario_id)
                  WHERE revocado_en IS NULL
                """);
        jdbc.execute("""
                CREATE UNIQUE INDEX uq_test_usuario_rol_puesto_activo
                  ON dimension_tech.usuario_roles(usuario_id)
                  WHERE es_puesto = true AND revocado_en IS NULL
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.dispositivos_terminales (
                    empleado_asignado_id UUID, tipo_equipo VARCHAR(12),
                    id UUID PRIMARY KEY,
                    identificador_hash BYTEA NOT NULL UNIQUE,
                    nombre VARCHAR(100),
                    plataforma VARCHAR(20) NOT NULL,
                    confianza VARCHAR(16) NOT NULL,
                    sucursal_id UUID NOT NULL,
                    puesto_codigo VARCHAR(40) NOT NULL,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL,
                    registrado_en TIMESTAMPTZ NOT NULL,
                    ultimo_acceso_en TIMESTAMPTZ,
                    revocado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.dispositivos_acceso (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    identificador_hash BYTEA NOT NULL,
                    nombre VARCHAR(100),
                    plataforma VARCHAR(20) NOT NULL,
                    confianza VARCHAR(16) NOT NULL,
                    registrado_en TIMESTAMPTZ NOT NULL,
                    ultimo_acceso_en TIMESTAMPTZ,
                    revocado_en TIMESTAMPTZ,
                    sucursal_id UUID,
                    puesto_codigo VARCHAR(40),
                    asignado_por UUID,
                    asignado_en TIMESTAMPTZ,
                    terminal_id UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.dispositivo_vinculaciones (
                    empleado_asignado_id UUID, tipo_equipo VARCHAR(12), nombre_equipo VARCHAR(100),
                    id UUID PRIMARY KEY,
                    codigo_hash BYTEA NOT NULL UNIQUE,
                    sucursal_id UUID NOT NULL,
                    puesto_codigo VARCHAR(40) NOT NULL,
                    creado_por UUID NOT NULL,
                    creado_en TIMESTAMPTZ NOT NULL,
                    vence_en TIMESTAMPTZ NOT NULL,
                    consumido_en TIMESTAMPTZ,
                    consumido_por UUID,
                    revocado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.sesiones (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    token_hash BYTEA NOT NULL,
                    dispositivo_id UUID REFERENCES dimension_tech.dispositivos_terminales(id) ON DELETE RESTRICT,
                    creada_en TIMESTAMPTZ NOT NULL,
                    expira_en TIMESTAMPTZ NOT NULL,
                    ultima_actividad_en TIMESTAMPTZ NOT NULL,
                    revocada_en TIMESTAMPTZ,
                    ip_hash BYTEA,
                    motivo_revocacion VARCHAR(32)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.intentos_acceso (
                    id UUID PRIMARY KEY,
                    identificador_login_hash BYTEA NOT NULL,
                    usuario_id UUID,
                    resultado VARCHAR(32) NOT NULL,
                    ocurrido_en TIMESTAMPTZ NOT NULL,
                    origen_hash BYTEA
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.auditoria_eventos (
                    id UUID PRIMARY KEY,
                    actor_usuario_id UUID,
                    accion VARCHAR(64) NOT NULL,
                    modulo VARCHAR(40) NOT NULL,
                    entidad VARCHAR(80) NOT NULL,
                    entidad_id UUID,
                    resultado VARCHAR(16) NOT NULL,
                    motivo TEXT,
                    datos_antes JSONB,
                    datos_despues JSONB,
                    dispositivo_id UUID,
                    correlacion_id UUID,
                    ocurrido_en TIMESTAMPTZ NOT NULL
                )
                """);

        jdbc.execute("ALTER TABLE dimension_tech.depositos ADD COLUMN tipo VARCHAR(24) NOT NULL DEFAULT 'principal'");
        jdbc.execute("ALTER TABLE dimension_tech.ordenes_compra ADD COLUMN solicitud_compra_id UUID");
        jdbc.execute("ALTER TABLE dimension_tech.inventario_reservas ADD COLUMN ubicacion_id UUID, ADD COLUMN cantidad_salon NUMERIC(18,4) NOT NULL DEFAULT 0");
        jdbc.execute("ALTER TABLE dimension_tech.inventario_movimientos ADD COLUMN ubicacion_id UUID");
        jdbc.execute("ALTER TABLE dimension_tech.inventario_movimientos ADD COLUMN custodia_id UUID");
        jdbc.execute("ALTER TABLE dimension_tech.inventario_devoluciones ADD COLUMN ubicacion_cuarentena_id UUID");
        jdbc.execute("ALTER TABLE dimension_tech.inventario_devoluciones ADD COLUMN nota_vinculacion_proveedor TEXT");

        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_ubicaciones (
                    id UUID PRIMARY KEY, deposito_id UUID NOT NULL, codigo VARCHAR(40) NOT NULL,
                    nombre VARCHAR(100) NOT NULL, producto_id UUID NOT NULL, qr_token UUID NOT NULL,
                    estado VARCHAR(16) NOT NULL DEFAULT 'ACTIVA',
                    zona VARCHAR(20) NOT NULL DEFAULT 'ALMACENAMIENTO',
                    creada_por UUID NOT NULL, creada_en TIMESTAMPTZ NOT NULL DEFAULT now(),
                    actualizada_en TIMESTAMPTZ NOT NULL DEFAULT now()
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_ubicacion_existencias (
                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), ubicacion_id UUID NOT NULL UNIQUE,
                    cantidad_fisica NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_reservada NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_bloqueada NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_disponible NUMERIC(18,4) NOT NULL DEFAULT 0,
                    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now(), version BIGINT NOT NULL DEFAULT 0
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_ubicaciones_historial (
                    id UUID PRIMARY KEY DEFAULT gen_random_uuid(), ubicacion_id UUID NOT NULL,
                    producto_anterior_id UUID, producto_nuevo_id UUID NOT NULL,
                    actor_usuario_id UUID NOT NULL, motivo TEXT NOT NULL,
                    ocurrido_en TIMESTAMPTZ NOT NULL DEFAULT now()
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.inventario_custodias (
                    id UUID PRIMARY KEY, reserva_id UUID NOT NULL, orden_id UUID NOT NULL,
                    intervencion_id UUID NOT NULL, producto_id UUID NOT NULL, deposito_id UUID NOT NULL,
                    ubicacion_origen_id UUID NOT NULL, cantidad_retirada NUMERIC(18,4) NOT NULL,
                    cantidad_pendiente NUMERIC(18,4) NOT NULL,
                    cantidad_consumida NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_devuelta NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_cuarentena NUMERIC(18,4) NOT NULL DEFAULT 0,
                    estado VARCHAR(16) NOT NULL DEFAULT 'PENDIENTE',
                    idempotencia VARCHAR(128) NOT NULL UNIQUE, motivo_retiro TEXT NOT NULL,
                    retirado_por UUID NOT NULL, retirado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
                    resuelto_en TIMESTAMPTZ, version BIGINT NOT NULL DEFAULT 0
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.proveedor_notas_credito (
                    id UUID PRIMARY KEY, proveedor_id UUID NOT NULL, proveedor_devolucion_id UUID NOT NULL,
                    proveedor_factura_id UUID NOT NULL, tipo_comprobante VARCHAR(16) NOT NULL DEFAULT 'NOTA_CREDITO',
                    punto_venta INTEGER, numero_comprobante VARCHAR(32) NOT NULL, fecha_emision DATE NOT NULL,
                    moneda CHAR(3) NOT NULL, importe_total NUMERIC(18,2) NOT NULL,
                    archivo_id UUID, estado VARCHAR(16) NOT NULL, documento_cc_id UUID,
                    idempotencia VARCHAR(128) NOT NULL UNIQUE, payload_hash CHAR(64) NOT NULL,
                    creado_por UUID NOT NULL, creado_en TIMESTAMPTZ NOT NULL,
                    validado_por UUID, validado_en TIMESTAMPTZ,
                    reversa_documento_cc_id UUID, reversada_por UUID, reversada_en TIMESTAMPTZ,
                    reversa_idempotencia VARCHAR(128)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_repuestos (
                    id UUID PRIMARY KEY, orden_id UUID NOT NULL, sucursal_id UUID NOT NULL,
                    producto_id UUID NOT NULL, deposito_id UUID NOT NULL, intervencion_id UUID,
                    cantidad_requerida NUMERIC(18,4) NOT NULL,
                    cantidad_disponible_snapshot NUMERIC(18,4) NOT NULL,
                    cantidad_reservada NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_retirada_pendiente NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_consumida NUMERIC(18,4) NOT NULL DEFAULT 0,
                    cantidad_faltante NUMERIC(18,4) NOT NULL,
                    cantidad_cancelada NUMERIC(18,4) NOT NULL DEFAULT 0,
                    origen VARCHAR(16) NOT NULL, estado VARCHAR(24) NOT NULL,
                    solicitud_compra_id UUID, idempotency_key VARCHAR(100) NOT NULL UNIQUE,
                    creado_por UUID NOT NULL, creado_en TIMESTAMPTZ NOT NULL,
                    actualizado_en TIMESTAMPTZ NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_repuestos_reservas (
                    id UUID PRIMARY KEY, orden_repuesto_id UUID NOT NULL,
                    reserva_inventario_id UUID NOT NULL UNIQUE,
                    cantidad NUMERIC(18,4) NOT NULL, creado_en TIMESTAMPTZ NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.orden_repuestos_historial (
                    id UUID PRIMARY KEY, orden_repuesto_id UUID NOT NULL,
                    actor_usuario_id UUID NOT NULL, accion VARCHAR(32) NOT NULL,
                    estado_anterior VARCHAR(24), estado_nuevo VARCHAR(24) NOT NULL,
                    cantidad NUMERIC(18,4), motivo TEXT, ocurrido_en TIMESTAMPTZ NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.solicitudes_compra (
                    id UUID PRIMARY KEY, numero_solicitud VARCHAR(40) NOT NULL,
                    sucursal_id UUID NOT NULL, solicitante_id UUID NOT NULL,
                    estado VARCHAR(20) NOT NULL, prioridad VARCHAR(16) NOT NULL,
                    motivo TEXT NOT NULL, fecha_necesidad DATE NOT NULL,
                    orden_repuesto_id UUID, creado_en TIMESTAMPTZ NOT NULL,
                    aprobada_por UUID, aprobada_en TIMESTAMPTZ, motivo_rechazo TEXT
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.solicitudes_compra_detalles (
                    id UUID PRIMARY KEY, solicitud_compra_id UUID NOT NULL,
                    producto_id UUID NOT NULL, cantidad_solicitada NUMERIC(18,4) NOT NULL,
                    cantidad_aprobada NUMERIC(18,4), observaciones TEXT
                )
                """);
        adminPerson = UUID.randomUUID();
        adminEmployee = UUID.randomUUID();
        adminUser = UUID.randomUUID();
        adminRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", adminPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')", adminEmployee, adminPerson);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'ADMIN', true)", adminRole);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, 'admin@dimension.test', ?, 'ACTIVO', false, now(), now())
                """, adminUser, adminPerson, adminEmployee, encoder.encode("AdminInicial-2026"));
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), adminUser, adminRole, adminUser);
        AuthService.LoginResult login = auth.login("admin@dimension.test", "AdminInicial-2026");
        adminSession = auth.authenticate(login.accessToken());
    }

    @Test
    void branchScopedPermissionsAppearInNavigationUnionAndCatalogOnlyShowsAllowedBranches() {
        UUID allowedBranch = UUID.randomUUID();
        UUID deniedBranch = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID permission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS-ALLOW', 'Caseros habilitada', 'America/Argentina/Buenos_Aires', 'ACTIVO')", allowedBranch);
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS-DENY', 'Caseros no habilitada', 'America/Argentina/Buenos_Aires', 'ACTIVO')", deniedBranch);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'intervenciones.ver', 'INTERVENCIONES', 'VER', 'INTERVENCION')",
                permission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'SUCURSAL', now())",
                UUID.randomUUID(), adminRole, permission);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, ?, now())
                """, UUID.randomUUID(), adminUser, adminRole, allowedBranch, adminUser);

        assertTrue(auth.effectivePermissions(adminSession, null).contains("intervenciones.ver"));
        assertTrue(auth.effectivePermissions(adminSession, allowedBranch).contains("intervenciones.ver"));
        assertFalse(auth.effectivePermissions(adminSession, deniedBranch).contains("intervenciones.ver"));
        var catalog = orders.catalog(adminSession);
        assertEquals(List.of(allowedBranch), catalog.branches().stream().map(
                ar.com.dimensiontech.gestion.orders.OrderService.BranchCatalog::id).toList());
        assertEquals("RECIBIDA", catalog.statuses().get(0).code());
    }

    @Test
    void activeRequestsRefreshSessionActivity() {
        AuthService.LoginResult login = auth.login("admin@dimension.test", "AdminInicial-2026");
        jdbc.update("UPDATE dimension_tech.sesiones SET ultima_actividad_en = now() - INTERVAL '5 minutes' WHERE id = ?",
                login.sessionId());
        java.time.Instant before = jdbc.queryForObject(
                "SELECT ultima_actividad_en FROM dimension_tech.sesiones WHERE id = ?",
                java.sql.Timestamp.class, login.sessionId()).toInstant();
        assertDoesNotThrow(() -> auth.authenticate(login.accessToken()));
        java.time.Instant after = jdbc.queryForObject(
                "SELECT ultima_actividad_en FROM dimension_tech.sesiones WHERE id = ?",
                java.sql.Timestamp.class, login.sessionId()).toInstant();
        assertTrue(after.isAfter(before));
    }

    @Test
    void sessionIsRevokedAfterSixtyMinutesOfInactivityIncludingAdministrator() {
        AuthService.LoginResult login = auth.login("admin@dimension.test", "AdminInicial-2026");
        jdbc.update("UPDATE dimension_tech.sesiones SET ultima_actividad_en = now() - INTERVAL '61 minutes' WHERE id = ?",
                login.sessionId());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(login.accessToken()));
        assertEquals("INACTIVIDAD", jdbc.queryForObject(
                "SELECT motivo_revocacion FROM dimension_tech.sesiones WHERE id = ?",
                String.class, login.sessionId()));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.auditoria_eventos
                 WHERE accion = 'SESION_EXPIRADA' AND entidad_id = ? AND motivo = 'INACTIVIDAD'
                """, Integer.class, login.sessionId()));
    }

    @Test
    void sessionIsRevokedAfterTwelveHoursEvenWhenRecentlyActive() {
        AuthService.LoginResult login = auth.login("admin@dimension.test", "AdminInicial-2026");
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET creada_en = now() - INTERVAL '13 hours',
                       expira_en = now() + INTERVAL '1 hour',
                       ultima_actividad_en = now()
                 WHERE id = ?
                """, login.sessionId());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(login.accessToken()));
        assertEquals("DURACION_MAXIMA", jdbc.queryForObject(
                "SELECT motivo_revocacion FROM dimension_tech.sesiones WHERE id = ?",
                String.class, login.sessionId()));
    }

    private record TreasuryFixture(UUID branchId, UUID boxId, UUID sessionId,
                                   UUID cashAccountId, UUID bankAccountId) {}

    private TreasuryFixture seedTreasuryFixture() {
        UUID branchId = UUID.randomUUID();
        UUID boxId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID cashAccountId = UUID.randomUUID();
        UUID bankAccountId = UUID.randomUUID();
        UUID posId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales(id, codigo, zona_horaria, estado)
                VALUES (?, 'SUC-TES', 'America/Argentina/Buenos_Aires', 'ACTIVA')
                """, branchId);
        jdbc.update("""
                INSERT INTO dimension_tech.cajas
                    (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, '01', 'Caja principal', 'ARS', 'ACTIVA', true, now())
                """, boxId, branchId);
        jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'EFECTIVO', 'Efectivo', null, false, true, true)",
                UUID.randomUUID());
        jdbc.update("""
                INSERT INTO dimension_tech.caja_sesiones
                    (id, caja_id, puesto_pos_id, abierta_por, abierta_en, fondo_inicial, moneda, estado)
                VALUES (?, ?, ?, ?, now(), 50000, 'ARS', 'ABIERTA')
                """, sessionId, boxId, posId, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_cuentas
                    (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                VALUES (?, ?, 'CAJA-01', 'Caja principal', 'caja', 'efectivo', 'ARS', true)
                """, cashAccountId, branchId);
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_cuentas
                    (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                VALUES (?, ?, 'BANCO-01', 'Cuenta corriente', 'banco', 'banco', 'ARS', true)
                """, bankAccountId, branchId);
        return new TreasuryFixture(branchId, boxId, sessionId, cashAccountId, bankAccountId);
    }

    @Test
    void administratorTransfersCashToBankAtomicallyAndIdempotently() {
        TreasuryFixture fixture = seedTreasuryFixture();
        var command = new ar.com.dimensiontech.gestion.treasury.TreasuryService.CashToBank(
                fixture.sessionId(), fixture.bankAccountId(), new java.math.BigDecimal("12000.00"),
                "ARS", "deposito-prueba-001");

        var first = treasury.transferCashToBank(adminSession, command);
        var replay = treasury.transferCashToBank(adminSession, command);

        assertEquals(first.id(), replay.id());
        assertEquals(first.outgoingMovementId(), replay.outgoingMovementId());
        assertEquals(first.incomingMovementId(), replay.incomingMovementId());
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos WHERE transferencia_id = ?",
                Integer.class, first.id()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.caja_movimientos WHERE tesoreria_movimiento_id = ?",
                Integer.class, first.outgoingMovementId()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.transferencias_tesoreria WHERE id = ?",
                Integer.class, first.id()));
    }

    @Test
    void transferCannotOverdrawCashSession() {
        TreasuryFixture fixture = seedTreasuryFixture();
        var command = new ar.com.dimensiontech.gestion.treasury.TreasuryService.CashToBank(
                fixture.sessionId(), fixture.bankAccountId(), new java.math.BigDecimal("50000.01"),
                "ARS", "deposito-saldo-insuficiente-001");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> treasury.transferCashToBank(adminSession, command));

        assertEquals(409, error.getStatusCode().value());
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.transferencias_tesoreria", Integer.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos", Integer.class));
    }

    @Test
    void nonAdministratorCannotTransferCashToBank() {
        TreasuryFixture fixture = seedTreasuryFixture();
        var cashier = new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(),
                "cashier@dimension.test", false);
        var command = new ar.com.dimensiontech.gestion.treasury.TreasuryService.CashToBank(
                fixture.sessionId(), fixture.bankAccountId(), new java.math.BigDecimal("100.00"),
                "ARS", "deposito-denegado-001");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> treasury.transferCashToBank(cashier, command));

        assertEquals(403, error.getStatusCode().value());
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.transferencias_tesoreria", Integer.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos", Integer.class));
    }

    @Test
    void failureOnBankMovementRollsBackCashMovementAndTransfer() {
        TreasuryFixture fixture = seedTreasuryFixture();
        jdbc.execute("""
                CREATE FUNCTION dimension_tech.reject_bank_credit() RETURNS trigger AS $func$
                BEGIN
                    IF NEW.sentido = 'ingreso' THEN
                        RAISE EXCEPTION 'simulated bank ledger failure';
                    END IF;
                    RETURN NEW;
                END;
                $func$ LANGUAGE plpgsql
                """);
        jdbc.execute("""
                CREATE TRIGGER reject_bank_credit
                BEFORE INSERT ON dimension_tech.tesoreria_movimientos
                FOR EACH ROW EXECUTE FUNCTION dimension_tech.reject_bank_credit()
                """);
        var command = new ar.com.dimensiontech.gestion.treasury.TreasuryService.CashToBank(
                fixture.sessionId(), fixture.bankAccountId(), new java.math.BigDecimal("250.00"),
                "ARS", "deposito-rollback-001");

        assertThrows(org.springframework.dao.DataAccessException.class,
                () -> treasury.transferCashToBank(adminSession, command));

        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.transferencias_tesoreria", Integer.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos", Integer.class));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.caja_movimientos", Integer.class));
    }

    private UUID createPositionForRole(UUID roleId, String name) {
        UUID areaId = UUID.randomUUID();
        UUID positionId = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.areas(id, nombre, activa) VALUES (?, 'Operaciones', true)", areaId);
        jdbc.update("INSERT INTO dimension_tech.puestos(id, area_id, nombre, descripcion, activo) VALUES (?, ?, ?, ?, true)",
                positionId, areaId, name, name);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles(id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                VALUES (?, ?, ?, true, ?, now())
                """, UUID.randomUUID(), positionId, roleId, adminUser);
        return positionId;
    }

    private void insertEmploymentAssignment(UUID employeeId, UUID branchId, UUID positionId,
                                             java.time.LocalDate start, java.time.LocalDate end) {
        jdbc.update("""
                INSERT INTO dimension_tech.asignaciones_laborales
                    (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
                     vigente_desde, vigente_hasta, motivo_cambio)
                SELECT ?, ?, ?, p.area_id, ?, 'COMPLETA', ?, ?, 'PRUEBA DE INTEGRIDAD'
                  FROM dimension_tech.puestos p
                 WHERE p.id = ?
                """, UUID.randomUUID(), employeeId, branchId, positionId,
                java.sql.Date.valueOf(start), end == null ? null : java.sql.Date.valueOf(end), positionId);
    }

    @Test
    void employeeAccountRequiresExactlyOneCurrentAssignmentInActiveBranch() {
        UUID role = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, nombre, activo) VALUES (?, 'TECNICO', 'Técnico', true)", role);
        UUID position = createPositionForRole(role, "Técnico");
        UUID otherPosition = createPositionForRole(role, "Técnico alternativo");
        UUID activeBranch = UUID.randomUUID();
        UUID secondBranch = UUID.randomUUID();
        UUID inactiveBranch = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado)
                VALUES (?, 'AUTH-ACTIVE', 'Sucursal activa', 'America/Argentina/Buenos_Aires', 'ACTIVO'),
                       (?, 'AUTH-SECOND', 'Sucursal secundaria', 'America/Argentina/Buenos_Aires', 'ACTIVA'),
                       (?, 'AUTH-INACTIVE', 'Sucursal inactiva', 'America/Argentina/Buenos_Aires', 'INACTIVA')
                """, activeBranch, secondBranch, inactiveBranch);

        java.time.LocalDate databaseToday = jdbc.queryForObject(
                "SELECT (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date", (rs, rowNum) -> rs.getDate(1).toLocalDate());

        UUID missingPerson = UUID.randomUUID();
        UUID missingEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", missingPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                missingEmployee, missingPerson);
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(missingPerson, missingEmployee,
                        "auth-missing-assignment@dimension.test", position, activeBranch))).getStatusCode().value());

        UUID expiredPerson = UUID.randomUUID();
        UUID expiredEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", expiredPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                expiredEmployee, expiredPerson);
        insertEmploymentAssignment(expiredEmployee, activeBranch, position,
                databaseToday.minusDays(10), databaseToday.minusDays(1));
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(expiredPerson, expiredEmployee,
                        "auth-expired-assignment@dimension.test", position, activeBranch))).getStatusCode().value());

        UUID futurePerson = UUID.randomUUID();
        UUID futureEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", futurePerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                futureEmployee, futurePerson);
        insertEmploymentAssignment(futureEmployee, activeBranch, position,
                databaseToday.plusDays(1), null);
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(futurePerson, futureEmployee,
                        "auth-future-assignment@dimension.test", position, activeBranch))).getStatusCode().value());

        UUID inactivePerson = UUID.randomUUID();
        UUID inactiveEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", inactivePerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                inactiveEmployee, inactivePerson);
        insertEmploymentAssignment(inactiveEmployee, inactiveBranch, position,
                databaseToday, null);
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(inactivePerson, inactiveEmployee,
                        "auth-inactive-branch@dimension.test", position, inactiveBranch))).getStatusCode().value());

        UUID mismatchBranchPerson = UUID.randomUUID();
        UUID mismatchBranchEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", mismatchBranchPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                mismatchBranchEmployee, mismatchBranchPerson);
        insertEmploymentAssignment(mismatchBranchEmployee, activeBranch, position, databaseToday, null);
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(mismatchBranchPerson, mismatchBranchEmployee,
                        "auth-mismatch-branch@dimension.test", position, secondBranch))).getStatusCode().value());

        UUID mismatchPositionPerson = UUID.randomUUID();
        UUID mismatchPositionEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", mismatchPositionPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                mismatchPositionEmployee, mismatchPositionPerson);
        insertEmploymentAssignment(mismatchPositionEmployee, activeBranch, position, databaseToday, null);
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(mismatchPositionPerson, mismatchPositionEmployee,
                        "auth-mismatch-position@dimension.test", otherPosition, activeBranch))).getStatusCode().value());

        UUID duplicatePerson = UUID.randomUUID();
        UUID duplicateEmployee = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", duplicatePerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                duplicateEmployee, duplicatePerson);
        insertEmploymentAssignment(duplicateEmployee, activeBranch, position,
                databaseToday, null);
        insertEmploymentAssignment(duplicateEmployee, secondBranch, position,
                databaseToday, null);
        assertEquals(400, assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(duplicatePerson, duplicateEmployee,
                        "auth-duplicate-assignment@dimension.test", position, activeBranch))).getStatusCode().value());
    }

    @Test
    void provisionsChangesResetsAndDeactivatesEmployeeAccount() {
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID employeeRole = UUID.randomUUID();
        UUID firstBranch = UUID.randomUUID();
        UUID secondBranch = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')", employee, person);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, nombre, activo) VALUES (?, 'TECNICO', 'Técnico', true)", employeeRole);
        UUID employeePosition = createPositionForRole(employeeRole, "Técnico");
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado)
                VALUES (?, 'CAS-EMP-1', 'Caseros empleado', 'America/Argentina/Buenos_Aires', 'ACTIVO')
                """, firstBranch);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado)
                VALUES (?, 'CAS-EMP-2', 'Sucursal destino', 'America/Argentina/Buenos_Aires', 'ACTIVO')
                """, secondBranch);

        assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(person, employee, "tecnico@dimension.test", employeePosition, null)));

        // The labor assignment must exist before account provisioning; a failed account
        // creation must not leave an active employee without branch and position.
        auth.assignEmployeeAtHire(adminSession, employee, firstBranch, employeePosition,
                java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).minusDays(2));
        assertEquals(firstBranch, jdbc.queryForObject("""
                SELECT sucursal_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(employeePosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertThrows(ResponseStatusException.class, () -> auth.assignEmployeeAtHire(
                adminSession, employee, secondBranch, employeePosition,
                java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"))));

        AuthService.CreatedUser created = auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(person, employee, "tecnico@dimension.test", employeePosition, firstBranch));
        assertNotNull(created.temporaryCredential());
        assertTrue(created.temporaryCredentialExpiresAt().isAfter(java.time.Instant.now()));
        assertEquals(employeeRole, jdbc.queryForObject("""
                SELECT rol_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));
        assertEquals(employeePosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));
        assertEquals(employeePosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(firstBranch, jdbc.queryForObject("""
                SELECT sucursal_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(employeePosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));

        AuthService.LoginResult provisional = auth.login("tecnico@dimension.test", created.temporaryCredential());
        assertTrue(provisional.mustChangeCredential());
        AuthService.SessionUser initialTechnicianSession = auth.authenticate(provisional.accessToken());
        assertThrows(ResponseStatusException.class, () -> auth.effectivePermissions(initialTechnicianSession, null));
        auth.changeOwnPassword(initialTechnicianSession, created.temporaryCredential(), "ClaveTecnicoNueva-2026");
        AuthService.SessionUser technicianSession = auth.authenticate(provisional.accessToken());
        assertFalse(technicianSession.mustChangeCredential());
        UUID rolePermission = UUID.randomUUID();
        UUID adHocPermission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'taller.ver', 'TALLER', 'VER', 'TALLER')",
                rolePermission);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'tesoreria.ver', 'TESORERIA', 'VER', 'TESORERIA')",
                adHocPermission);
        jdbc.update("""
                INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en)
                VALUES (?, ?, ?, 'SUCURSAL', now())
                """, UUID.randomUUID(), employeeRole, rolePermission);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_permisos
                    (id, usuario_id, permiso_id, efecto, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, 'PERMITIR', ?, ?, now())
                """, UUID.randomUUID(), created.userId(), adHocPermission, firstBranch, adminUser);
        assertEquals(List.of("taller.ver"), auth.effectivePermissions(technicianSession, firstBranch));
        assertFalse(auth.effectivePermissions(technicianSession, firstBranch).contains("tesoreria.ver"));
        assertThrows(ResponseStatusException.class,
                () -> auth.effectivePermissions(technicianSession, secondBranch));

        AuthService.EmployeeBranchTransfer transfer = auth.transferEmployeeBranch(
                adminSession, created.userId(), secondBranch, "Cambio de puesto");
        assertTrue(transfer.changed());
        java.time.LocalDate businessToday = java.time.LocalDate.now(
                java.time.ZoneId.of("America/Argentina/Buenos_Aires"));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= ? AND (vigente_hasta IS NULL OR vigente_hasta >= ?)
                """, Integer.class, employee, businessToday, businessToday));
        assertEquals(businessToday.minusDays(1), jdbc.queryForObject("""
                SELECT vigente_hasta FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND sucursal_id = ?
                """, java.time.LocalDate.class, employee, firstBranch));
        assertEquals(firstBranch, transfer.previousBranchId());
        assertEquals(secondBranch, transfer.newBranchId());
        assertThrows(ResponseStatusException.class,
                () -> auth.effectivePermissions(technicianSession, firstBranch));
        assertThrows(ResponseStatusException.class,
                () -> auth.authenticate(provisional.accessToken()));
        assertEquals(secondBranch, jdbc.queryForObject("""
                SELECT sucursal_id FROM dimension_tech.usuario_sucursal_asignaciones
                 WHERE usuario_id = ? AND revocado_en IS NULL
                """, UUID.class, created.userId()));
        assertEquals(employeePosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(secondBranch, jdbc.queryForObject("""
                SELECT sucursal_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(employeeRole, jdbc.queryForObject("""
                SELECT rol_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, Integer.class, created.userId()));

        UUID newRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, nombre, activo) VALUES (?, 'RECEPCION', 'Recepción', true)", newRole);
        UUID newPosition = createPositionForRole(newRole, "Recepción");
        AuthService.LoginResult reauthenticated = auth.login("tecnico@dimension.test", "ClaveTecnicoNueva-2026");
        assertDoesNotThrow(() -> auth.authenticate(reauthenticated.accessToken()));
        AuthService.EmployeePositionChange positionChange = auth.changeEmployeePosition(
                adminSession, created.userId(), newPosition, "Cambio autorizado por Administración");
        assertTrue(positionChange.changed());
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= ? AND (vigente_hasta IS NULL OR vigente_hasta >= ?)
                """, Integer.class, employee, businessToday, businessToday));
        assertEquals(employeePosition, positionChange.previousPositionId());
        assertEquals(newPosition, positionChange.newPositionId());
        assertEquals(employeeRole, positionChange.previousRoleId());
        assertEquals(newRole, positionChange.newRoleId());
        assertEquals(secondBranch, positionChange.branchId());
        assertEquals(newRole, jdbc.queryForObject("""
                SELECT rol_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));
        assertEquals(newPosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));
        assertEquals(newPosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, Integer.class, created.userId()));
        assertThrows(org.springframework.dao.DuplicateKeyException.class, () -> jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto)
                VALUES (?, ?, ?, ?, ?, now(), true)
                """, UUID.randomUUID(), created.userId(), employeeRole, secondBranch, adminUser));
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(reauthenticated.accessToken()));

        // Administration can repair an account whose active position-role link is missing.
        UUID repairRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, nombre, activo) VALUES (?, 'INVENTARIO', 'Inventario', true)", repairRole);
        UUID repairPosition = createPositionForRole(repairRole, "Inventario");
        jdbc.update("""
                UPDATE dimension_tech.usuario_roles SET revocado_en = now()
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, created.userId());
        AuthService.EmployeePositionChange repaired = auth.changeEmployeePosition(
                adminSession, created.userId(), repairPosition, "Reparación de asignación de permisos");
        assertTrue(repaired.changed());
        assertEquals(repairPosition, jdbc.queryForObject("""
                SELECT puesto_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, UUID.class, employee));
        assertEquals(repairRole, jdbc.queryForObject("""
                SELECT rol_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, UUID.class, created.userId()));

        AuthService.ResetCredential reset = auth.resetEmployeeCredential(adminSession, created.userId());
        assertNotNull(reset.temporaryCredential());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(provisional.accessToken()));
        AuthService.LoginResult afterReset = auth.login("tecnico@dimension.test", reset.temporaryCredential());
        assertTrue(afterReset.mustChangeCredential());

        jdbc.update("""
                UPDATE dimension_tech.asignaciones_laborales
                   SET vigente_hasta = ?
                 WHERE empleado_id = ? AND vigente_hasta IS NULL
                """, businessToday.minusDays(1), employee);
        jdbc.update("UPDATE dimension_tech.empleados SET estado_laboral = 'INACTIVO' WHERE id = ?", employee);
        assertThrows(ResponseStatusException.class,
                () -> auth.login("tecnico@dimension.test", reset.temporaryCredential()));
        jdbc.update("UPDATE dimension_tech.empleados SET estado_laboral = 'ACTIVO' WHERE id = ?", employee);
        jdbc.update("""
                UPDATE dimension_tech.asignaciones_laborales
                   SET vigente_hasta = NULL
                 WHERE empleado_id = ? AND vigente_hasta = ?
                """, employee, businessToday.minusDays(1));

        auth.deactivateEmployeeUser(adminSession, created.userId());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(afterReset.accessToken()));
        assertThrows(ResponseStatusException.class,
                () -> auth.login("tecnico@dimension.test", reset.temporaryCredential()));
        Integer retainedUser = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.usuarios WHERE id = ?", Integer.class, created.userId());
        assertEquals(1, retainedUser);
    }

    @Test
    void employeeDevicePairingAndAdministrativeLifecycleControlSessions() throws Exception {
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID role = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id, nombres, apellidos) VALUES (?, 'Ana', 'Pérez')", person);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                employee, person);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, nombre, activo) VALUES (?, 'TECNICO', 'Taller técnico', true)",
                role);
        UUID technicianPosition = createPositionForRole(role, "Técnico");
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado)
                VALUES (?, 'PAIR-01', 'Sucursal pairing', 'America/Argentina/Buenos_Aires', 'ACTIVO')
                """, branch);
        auth.assignEmployeeAtHire(adminSession, employee, branch, technicianPosition,
                java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).minusDays(1));
        AuthService.CreatedUser created = auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(person, employee, "pairing@dimension.test", technicianPosition, branch));
        byte[] codeHash = sessionTokens.digest("PAIRING-CODE-01");
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivo_vinculaciones
                    (id, codigo_hash, sucursal_id, puesto_codigo, creado_por, creado_en, vence_en)
                VALUES (?, ?, ?, 'TALLER_TECNICO', ?, now(), now() + interval '30 minutes')
                """, UUID.randomUUID(), codeHash, branch, adminUser);

        jdbc.update("UPDATE dimension_tech.dispositivo_vinculaciones SET tipo_equipo = 'NOTEBOOK', nombre_equipo = 'Notebook técnica' WHERE codigo_hash = ?", codeHash);
        assertThrows(ResponseStatusException.class, () -> auth.login("pairing@dimension.test", created.temporaryCredential(),
                "browser-device-fingerprint-01", "PC Taller", "WEB", "PAIRING-CODE-01"));
        jdbc.update("UPDATE dimension_tech.dispositivo_vinculaciones SET empleado_asignado_id = ? WHERE codigo_hash = ?",
                UUID.randomUUID(), codeHash);
        assertThrows(ResponseStatusException.class, () -> auth.login("pairing@dimension.test", created.temporaryCredential(),
                "browser-device-fingerprint-01", "PC Taller", "WEB", "PAIRING-CODE-01"));
        jdbc.update("UPDATE dimension_tech.dispositivo_vinculaciones SET empleado_asignado_id = ? WHERE codigo_hash = ?",
                employee, codeHash);
        AuthService.LoginResult login = auth.login("pairing@dimension.test", created.temporaryCredential(),
                "browser-device-fingerprint-01", "PC Taller", "WEB", "PAIRING-CODE-01");
        assertTrue(login.mustChangeCredential());
        UUID deviceId = jdbc.queryForObject("""
                SELECT dispositivo_id FROM dimension_tech.sesiones WHERE id = ?
                """, UUID.class, login.sessionId());
        assertEquals(employee, jdbc.queryForObject("""
                SELECT empleado_asignado_id FROM dimension_tech.dispositivos_terminales WHERE id = ? AND tipo_equipo = 'NOTEBOOK' AND nombre = 'Notebook técnica'
                """, UUID.class, deviceId));
        assertNotNull(deviceId);
        assertEquals(branch, jdbc.queryForObject("""
                SELECT sucursal_id FROM dimension_tech.dispositivos_terminales WHERE id = ?
                """, UUID.class, deviceId));
        assertEquals("TALLER_TECNICO", jdbc.queryForObject("""
                SELECT puesto_codigo FROM dimension_tech.dispositivos_terminales WHERE id = ?
                """, String.class, deviceId));
        assertEquals(deviceId, jdbc.queryForObject("""
                SELECT terminal_id FROM dimension_tech.dispositivos_acceso
                 WHERE usuario_id = ? AND revocado_en IS NULL
                """, UUID.class, created.userId()));

        AuthService.SessionUser session = auth.authenticate(login.accessToken());
        auth.changeOwnPassword(session, created.temporaryCredential(), "ClavePairingNueva-2026");
        session = auth.authenticate(login.accessToken());
        AuthService.WorkContext context = auth.workContext(session);
        assertFalse(context.isAdministrator());
        assertEquals(branch, context.branchId());
        assertEquals("Taller técnico", context.workstationTitle());
        assertEquals("Ana Pérez", context.employeeName());
        assertDoesNotThrow(() -> auth.authenticate(login.accessToken()));
        auth.logout(auth.authenticate(login.accessToken()));
        AuthService.LoginResult repeatLogin = auth.login("pairing@dimension.test", "ClavePairingNueva-2026",
                "browser-device-fingerprint-01", "PC Taller", "WEB", null);
        assertFalse(repeatLogin.mustChangeCredential());
        assertEquals(deviceId, jdbc.queryForObject("SELECT dispositivo_id FROM dimension_tech.sesiones WHERE id = ?", UUID.class, repeatLogin.sessionId()));
        assertDoesNotThrow(() -> auth.authenticate(repeatLogin.accessToken()));

        assertThrows(ResponseStatusException.class, () -> auth.login("pairing@dimension.test",
                "ClavePairingNueva-2026", "second-device-fingerprint", "Otra PC", "WEB", "PAIRING-CODE-01"));
        UUID secondPerson = UUID.randomUUID();
        UUID secondEmployee = UUID.randomUUID();
        UUID receptionRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", secondPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                secondEmployee, secondPerson);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'RECEPCION', true)", receptionRole);
        UUID receptionPosition = createPositionForRole(receptionRole, "Recepción");
        auth.assignEmployeeAtHire(adminSession, secondEmployee, branch, receptionPosition,
                java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).minusDays(1));
        var second = auth.createEmployeeUser(adminSession, new AuthService.CreateUserCommand(
                secondPerson, secondEmployee, "recepcion@dimension.test", receptionPosition, branch));
        var secondLogin = auth.login("recepcion@dimension.test", second.temporaryCredential(),
                "browser-device-fingerprint-01", "PC Taller", "WEB", null);
        assertEquals(second.userId(), auth.authenticate(secondLogin.accessToken()).userId());
        assertEquals(deviceId, jdbc.queryForObject("SELECT dispositivo_id FROM dimension_tech.sesiones WHERE id = ?",
                UUID.class, secondLogin.sessionId()));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.dispositivos_terminales", Integer.class));
        assertTrue(auth.isTerminalRecognized("browser-device-fingerprint-01", "WEB"));
        assertFalse(auth.isTerminalRecognized("browser-device-fingerprint-01", "ANDROID"));

        String adminToken = auth.login("admin@dimension.test", "AdminInicial-2026").accessToken();
        var http = MockMvcBuilders.standaloneSetup(administration,
                new ar.com.dimensiontech.gestion.auth.AuthController(auth)).build();
        String statusRequest = """
                {"deviceFingerprint":"browser-device-fingerprint-01","devicePlatform":"WEB"}
                """;
        http.perform(post("/api/v1/auth/terminal-status").contentType("application/json").content(statusRequest))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.recognized").value(true));
        http.perform(post("/api/v1/admin/devices/{deviceId}/revoke", deviceId)
                        .header("Authorization", "Bearer " + repeatLogin.accessToken()))
                .andExpect(status().isForbidden());
        assertDoesNotThrow(() -> auth.authenticate(repeatLogin.accessToken()));

        var listedDevice = administration.devices("Bearer " + adminToken).getFirst();
        assertEquals(deviceId, listedDevice.id());
        assertEquals("PAIR-01", listedDevice.branchCode());
        assertEquals(second.userId(), listedDevice.userId());
        assertNotNull(listedDevice.registeredAt());
        assertNotNull(listedDevice.lastSeenAt());
        assertFalse(listedDevice.revoked());

        for (int attempt = 0; attempt < 2; attempt++) {
            http.perform(post("/api/v1/admin/devices/{deviceId}/revoke", deviceId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        }
        assertTrue(administration.devices("Bearer " + adminToken).getFirst().revoked());
        http.perform(post("/api/v1/auth/terminal-status").contentType("application/json").content(statusRequest))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.recognized").value(false));
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(secondLogin.accessToken()));
        assertEquals("DISPOSITIVO_REVOCADO", jdbc.queryForObject("""
                SELECT motivo_revocacion FROM dimension_tech.sesiones WHERE id = ?
                """, String.class, repeatLogin.sessionId()));
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> auth.login("pairing@dimension.test",
                "ClavePairingNueva-2026", "browser-device-fingerprint-01", "PC Taller", "WEB", null))
                .getStatusCode().value());

        http.perform(post("/api/v1/admin/devices/{deviceId}/reactivate", deviceId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNoContent());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(repeatLogin.accessToken()));
        AuthService.LoginResult freshLogin = auth.login("pairing@dimension.test", "ClavePairingNueva-2026",
                "browser-device-fingerprint-01", "PC Taller", "WEB", null);
        assertEquals(deviceId, jdbc.queryForObject("SELECT dispositivo_id FROM dimension_tech.sesiones WHERE id = ?",
                UUID.class, freshLogin.sessionId()));
        assertEquals(List.of("DISPOSITIVO_REACTIVADO", "DISPOSITIVO_REVOCADO"), jdbc.queryForList("""
                SELECT accion FROM dimension_tech.auditoria_eventos
                 WHERE entidad = 'dispositivos_terminales' AND entidad_id = ? AND actor_usuario_id = ?
                 ORDER BY accion
                """, String.class, deviceId, adminUser));

        UUID otherBranch = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado)
                VALUES (?, 'PAIR-02', 'Otra sucursal', 'America/Argentina/Buenos_Aires', 'ACTIVO')
                """, otherBranch);
        jdbc.update("UPDATE dimension_tech.dispositivos_terminales SET sucursal_id = ? WHERE id = ?",
                otherBranch, deviceId);
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(freshLogin.accessToken()));
    }

    @Test
    void administratorUnlocksEmployeeOverHttpAndPreservesCredentialAndDevice() throws Exception {
        String token = auth.login("admin@dimension.test", "AdminInicial-2026").accessToken();
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID device = UUID.randomUUID();
        UUID terminal = UUID.randomUUID();
        String email = "empleado@dimension.test";
        String password = "ClaveEmpleado-2026";
        String originalCredential = encoder.encode(password);
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id, estado_laboral) VALUES (?, ?, 'ACTIVO')",
                employee, person);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, ?, ?, 'ACTIVO', false, now(), now())
                """, user, person, employee, email, originalCredential);
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivos_acceso
                    (id, usuario_id, identificador_hash, plataforma, confianza, registrado_en, terminal_id)
                VALUES (?, ?, ?, 'WEB', 'CONFIABLE', now(), ?)
                """, device, user, sessionTokens.digest("unlock-test-device"), terminal);
        lockEmployeeAccountForUnlockTest(user);
        assertEquals(423, assertThrows(ResponseStatusException.class,
                () -> auth.login(email, password)).getStatusCode().value());

        MockMvcBuilders.standaloneSetup(administration).build()
                .perform(post("/api/v1/admin/employees/{employeeId}/unlock", employee)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertTrue(jdbc.queryForObject("""
                SELECT intentos_fallidos = 0 AND bloqueado_hasta IS NULL
                    AND ultimo_intento_fallido_en IS NULL AND hash_credencial = ? AND estado = 'ACTIVO'
                  FROM dimension_tech.usuarios WHERE id = ?
                """, Boolean.class, originalCredential, user));
        assertEquals(terminal, jdbc.queryForObject("""
                SELECT terminal_id FROM dimension_tech.dispositivos_acceso
                 WHERE id = ? AND usuario_id = ? AND revocado_en IS NULL
                """, UUID.class, device, user));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.auditoria_eventos
                 WHERE actor_usuario_id = ? AND entidad = 'empleados' AND entidad_id = ?
                   AND accion = 'CUENTA_EMPLEADO_DESBLOQUEADA' AND resultado = 'EXITO'
                """, Integer.class, adminUser, employee));
        assertDoesNotThrow(() -> auth.login(email, password));
    }

    @Test
    void employeeWithoutAdministratorRoleCannotUnlockAccountOverHttp() throws Exception {
        String token = auth.login("admin@dimension.test", "AdminInicial-2026").accessToken();
        jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", adminUser);
        lockEmployeeAccountForUnlockTest(adminUser);
        var http = MockMvcBuilders.standaloneSetup(administration).build();

        http.perform(post("/api/v1/admin/employees/{employeeId}/unlock", adminEmployee)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/admin/employees/{employeeId}/unlock", adminEmployee))
                .andExpect(status().isUnauthorized());

        assertTrue(jdbc.queryForObject("""
                SELECT intentos_fallidos = 5 AND bloqueado_hasta > now()
                    AND ultimo_intento_fallido_en IS NOT NULL
                  FROM dimension_tech.usuarios WHERE id = ?
                """, Boolean.class, adminUser));
        assertEquals(0, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.auditoria_eventos
                 WHERE accion = 'CUENTA_EMPLEADO_DESBLOQUEADA'
                """, Integer.class));
    }

    private void lockEmployeeAccountForUnlockTest(UUID userId) {
        jdbc.update("""
                UPDATE dimension_tech.usuarios
                   SET intentos_fallidos = 5, bloqueado_hasta = now() + interval '15 minutes',
                       ultimo_intento_fallido_en = now()
                 WHERE id = ?
                """, userId);
    }

    @Test
    void failedLoginsPersistAndTemporarilyLockAccount() {
        for (int i = 0; i < 5; i++) {
            assertThrows(ResponseStatusException.class,
                    () -> auth.login("admin@dimension.test", "ClaveIncorrecta-2026"));
        }
        Integer attempts = jdbc.queryForObject(
                "SELECT intentos_fallidos FROM dimension_tech.usuarios WHERE id = ?", Integer.class, adminUser);
        assertEquals(5, attempts);
        assertThrows(ResponseStatusException.class,
                () -> auth.login("admin@dimension.test", "AdminInicial-2026"));
    }

    @Test
    void qualityControlRequiresMandatoryTestsAndAuditsApprovedExceptions() {
        UUID branch = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID equipmentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-QUALITY-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Motorola', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.equipos(id, tipo_equipo_id, marca_id, creado_en, actualizado_en) VALUES (?, ?, ?, now(), now())",
                equipmentId, type, brand);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id, equipo_id,
                     estado_orden_id, prioridad, canal_ingreso, fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, 'OT-QUALITY-1', 1, 2026, ?, ?, ?, ?, 'NORMAL', 'MOSTRADOR', now(), ?, now(), now())
                """, orderId, branch, customer, equipmentId, status, adminUser);

        UUID deliveredStatus = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'ENTREGADA', 'Entregada', 99, true, true)", deliveredStatus);
        String[] codes = {"calidad.crear", "calidad.registrar", "calidad.finalizar", "calidad.excepcion", "calidad.ver", "ordenes.cambiar_estado"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'CALIDAD', 'GESTIONAR', 'CONTROL')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }
        UUID mandatoryTest = UUID.randomUUID();
        UUID optionalTest = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.catalogo_pruebas VALUES (?, 'ENCENDIDO', 'Encendido', null, 'FUNCIONAL', true, true)", mandatoryTest);
        jdbc.update("INSERT INTO dimension_tech.catalogo_pruebas VALUES (?, 'CAMARA', 'Cámara', null, 'FUNCIONAL', false, true)", optionalTest);

        var first = quality.create(adminSession, orderId, null);
        assertEquals(2, first.results().size());
        assertThrows(ResponseStatusException.class, () -> quality.finalizeControl(adminSession, first.id()));
        var mandatory = first.results().stream().filter(r -> r.catalogTestId().equals(mandatoryTest)).findFirst().orElseThrow();
        quality.recordResult(adminSession, first.id(), mandatory.id(),
                new ar.com.dimensiontech.gestion.quality.QualityService.RecordResult("APROBADO", "Prueba correcta"));
        var approved = quality.finalizeControl(adminSession, first.id());
        assertEquals("APROBADO", approved.result());
        assertThrows(ResponseStatusException.class,
                () -> orders.changeStatus(adminSession, orderId, "ENTREGADA", "Entrega sin presupuesto"));
        var second = quality.create(adminSession, orderId, null);
        var mandatorySecond = second.results().stream().filter(r -> r.catalogTestId().equals(mandatoryTest)).findFirst().orElseThrow();
        quality.recordResult(adminSession, second.id(), mandatorySecond.id(),
                new ar.com.dimensiontech.gestion.quality.QualityService.RecordResult("FALLIDO", "No enciende"));
        var rejected = quality.finalizeControl(adminSession, second.id());
        assertEquals("RECHAZADO", rejected.result());
        var exception = quality.approveException(adminSession, second.id(), "Excepción autorizada para prueba");
        assertEquals("APROBADO_EXC", exception.result());
        assertThrows(ResponseStatusException.class, () -> quality.recordResult(adminSession, second.id(),
                mandatorySecond.id(), new ar.com.dimensiontech.gestion.quality.QualityService.RecordResult("APROBADO", "Cambio posterior")));

        UUID budgetId = UUID.randomUUID();
        UUID budgetVersionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.presupuestos
                    (id, orden_id, numero_presupuesto, estado, version_actual_id, creado_por, creado_en)
                VALUES (?, ?, 'P-OT-QUALITY-1', 'AUTORIZADO', ?, ?, now())
                """, budgetId, orderId, budgetVersionId, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.presupuesto_versiones
                    (id, presupuesto_id, numero_version, moneda, subtotal_repuestos,
                     subtotal_mano_obra, descuentos, impuestos, total, snapshot_costos_precios,
                     creada_por, creada_en)
                VALUES (?, ?, 1, 'ARS', 0, 0, 0, 0, 1000, '{}'::jsonb, ?, now())
                """, budgetVersionId, budgetId, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.autorizaciones_presupuesto
                    (id, presupuesto_version_id, cliente_id, resultado, canal, respondido_en, registrado_por)
                VALUES (?, ?, ?, 'AUTORIZADO', 'MOSTRADOR', now(), ?)
                """, UUID.randomUUID(), budgetVersionId, customer, adminUser);
        var delivered = orders.changeStatus(adminSession, orderId, "ENTREGADA", "Control de calidad y presupuesto aprobados");
        assertEquals("ENTREGADA", delivered.statusCode());

    }

    // This suite builds a minimal schema. Install the actual deferred production checks,
    // including the trigger that caps the sales floor after a decrease in availability.
    private void loadSalesFloor(UUID product, UUID warehouse) throws java.io.IOException {
        String locationSql = new org.springframework.core.io.ClassPathResource(
                "db/migrations/0071_spare_part_relational_integrity.sql").getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        jdbc.execute(locationSql.substring(locationSql.indexOf("CREATE OR REPLACE FUNCTION dimension_tech.fn_assert_saldos_ubicacion_inventario"),
                locationSql.indexOf("CREATE OR REPLACE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario")));
        String floorSql = new org.springframework.core.io.ClassPathResource(
                "db/migrations/0088_salon_ventas_y_transferencias.sql").getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        jdbc.execute(floorSql.substring(floorSql.indexOf("CREATE FUNCTION dimension_tech.limitar_salon_al_disponible"), floorSql.indexOf("COMMIT;")));
        UUID location = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones
                    (id, deposito_id, codigo, nombre, producto_id, qr_token, creada_por)
                VALUES (?, ?, 'SALON', 'Salón de Ventas', ?, ?, ?)
                """, location, warehouse, product, UUID.randomUUID(), adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicacion_existencias
                    (ubicacion_id, cantidad_fisica, cantidad_disponible) VALUES (?, 5, 5)
                """, location);
        jdbc.update("INSERT INTO dimension_tech.inventario_salon_saldos VALUES (?, ?, 4)", product, warehouse);
    }

    private void assertSalesFloor(UUID product, int physical, int reserved, int floor) {
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_existencias e
                  JOIN dimension_tech.inventario_ubicaciones u USING (producto_id, deposito_id)
                  JOIN dimension_tech.inventario_ubicacion_existencias l ON l.ubicacion_id = u.id
                  JOIN dimension_tech.inventario_salon_saldos s ON s.producto_id = e.producto_id AND s.deposito_id = e.deposito_id
                 WHERE e.producto_id = ? AND e.cantidad_fisica = ? AND e.cantidad_reservada = ?
                   AND e.cantidad_disponible = ? AND s.cantidad = ?
                   AND l.cantidad_fisica = e.cantidad_fisica AND l.cantidad_reservada = e.cantidad_reservada
                   AND l.cantidad_disponible = e.cantidad_disponible
                """, Integer.class, product, physical, reserved, physical - reserved, floor));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void cashSaleAppliesPaymentAndDeductsStockExactlyOnce(boolean manualQr) throws java.io.IOException {
        UUID branch = UUID.randomUUID();
        UUID box = UUID.randomUUID();
        UUID pos = UUID.randomUUID();
        UUID warehouse = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID cashMethod = UUID.randomUUID();
        UUID transferMethod = UUID.randomUUID();
        UUID transferAccount = UUID.randomUUID();
        UUID replacementProduct = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("""
                INSERT INTO dimension_tech.cajas
                    (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, 'CAJA-VENTA', 'Caja ventas', 'ARS', 'ACTIVA', true, now())
                """, box, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.puestos_pos
                    (id, sucursal_id, caja_id, codigo, nombre, activo)
                VALUES (?, ?, ?, 'POS-VENTA', 'POS ventas', true)
                """, pos, branch, box);
        jdbc.update("INSERT INTO dimension_tech.depositos VALUES (?, ?, true)", warehouse, branch);
        jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'EFECTIVO', 'Efectivo', null, false, true, true)", cashMethod);
        jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'TRANSFERENCIA', 'Transferencia', null, false, false, true)", transferMethod);
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_cuentas
                    (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                VALUES (?, ?, 'BANK-MIXED-01', 'Cuenta transferencia', 'banco', 'INTERNO', 'ARS', true)
                """, transferAccount, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.medios_pago_cuentas
                    (id, medio_pago_id, sucursal_id, cuenta_tesoreria_id, moneda, activo)
                VALUES (?, ?, ?, ?, 'ARS', true)
                """, UUID.randomUUID(), transferMethod, branch, transferAccount);
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-SALE-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, costo_referencia_actual,
                     moneda_costo_referencia, precio_venta_actual, moneda_precio_venta,
                     stock_minimo, estado, creado_en, actualizado_en)
                VALUES (?, 'ACC-001', 'Accesorio de prueba', ?, 'ACCESORIO', 'UNIDAD', true,
                        false, false, 15000, 'ARS', 40000, 'ARS', 1, 'ACTIVO', now(), now())
                """, product, UUID.randomUUID());
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 5, 0, 0, 5, now(), 0)
                """, UUID.randomUUID(), product, warehouse);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, costo_referencia_actual,
                     moneda_costo_referencia, precio_venta_actual, moneda_precio_venta,
                     stock_minimo, estado, creado_en, actualizado_en)
                VALUES (?, 'ACC-002', 'Producto de reemplazo', ?, 'ACCESORIO', 'UNIDAD', true,
                        false, false, 18000, 'ARS', 45000, 'ARS', 1, 'ACTIVO', now(), now())
                """, replacementProduct, UUID.randomUUID());
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 2, 0, 0, 2, now(), 0)
                """, UUID.randomUUID(), replacementProduct, warehouse);

        String[] codes = {"caja.abrir", "caja.ver", "ventas.crear", "ventas.ver", "inventario.ver"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'VENTAS', 'GESTIONAR', 'VENTA')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }
        var session = cash.openSession(adminSession,
                new ar.com.dimensiontech.gestion.cash.CashService.OpenSession(
                        box, pos, java.math.BigDecimal.valueOf(10000)));
        if (manualQr) {
            loadSalesFloor(product, warehouse);
            UUID qr = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'MERCADO_PAGO_QR', 'Mercado Pago / QR', 'MERCADO_PAGO', true, false, true)", qr);
            jdbc.update("""
                    INSERT INTO dimension_tech.medios_pago_cuentas
                        (id, medio_pago_id, sucursal_id, cuenta_tesoreria_id, moneda, activo)
                    VALUES (?, ?, ?, ?, 'ARS', true)
                    """, UUID.randomUUID(), qr, branch, transferAccount);
            assertEquals(transferAccount, cash.catalog(adminSession, branch).qrAccounts().getFirst().accountId());
            java.util.function.Function<QrConfirmation, SalesService.CreateSale> saleFor = check ->
                    new SalesService.CreateSale(session.id(), warehouse, customer, qr, "sale-manual-qr-01",
                            List.of(new SalesService.SaleLineInput(product, java.math.BigDecimal.ONE)),
                            List.of(new SalesService.PaymentAllocationInput(qr, new java.math.BigDecimal("40000.00"), null, check)));
            for (var invalid : new QrConfirmation[] {null, new QrConfirmation(transferAccount, false, null),
                    new QrConfirmation(UUID.randomUUID(), true, null)}) {
                var failure = assertThrows(ResponseStatusException.class, () -> sales.createCashSale(adminSession, saleFor.apply(invalid)));
                assertEquals(invalid != null && invalid.verified() ? 409 : 400, failure.getStatusCode().value());
            }
            var verified = saleFor.apply(new QrConfirmation(transferAccount, true, " MP-998 "));
            jdbc.update("UPDATE dimension_tech.medios_pago SET codigo = 'MERCADO_PAGO_POINT' WHERE id = ?", qr);
            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> sales.createCashSale(adminSession, verified)).getStatusCode().value());
            jdbc.update("UPDATE dimension_tech.medios_pago SET codigo = 'MERCADO_PAGO_QR' WHERE id = ?", qr);
            var paid = sales.createCashSale(adminSession, verified);
            assertEquals("CONFIRMADA", paid.state());
            assertEquals(paid.id(), sales.createCashSale(adminSession, verified).id());
            assertSalesFloor(product, 4, 0, 3);
            assertEquals("MP-998", jdbc.queryForObject("SELECT referencia_externa FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?", String.class, transferAccount));
            assertEquals(new java.math.BigDecimal("4.0000"), inventory.getStock(adminSession, product, warehouse).available());
            assertEquals(qr, jdbc.queryForObject("""
                    SELECT medio_pago_id FROM dimension_tech.caja_movimientos WHERE caja_sesion_id = ?
                    """, UUID.class, session.id()));
            assertEquals(409, assertThrows(ResponseStatusException.class, () -> sales.createCashSale(adminSession,
                    saleFor.apply(new QrConfirmation(transferAccount, true, "otra")))).getStatusCode().value());
            return;
        }
        var request = new ar.com.dimensiontech.gestion.sales.SalesService.CreateSale(
                session.id(), warehouse, customer, null, "sale-key-001",
                List.of(new ar.com.dimensiontech.gestion.sales.SalesService.SaleLineInput(
                        product, java.math.BigDecimal.valueOf(2))),
                List.of(
                        new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                                cashMethod, new java.math.BigDecimal("50000.00")),
                        new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                                transferMethod, new java.math.BigDecimal("30000.00"),
                                new TransferConfirmation(transferAccount, true, " OP-5588 "))));
        assertEquals(transferAccount, cash.catalog(adminSession, branch).transferAccounts().getFirst().accountId());
        for (var check : new TransferConfirmation[] { null, new TransferConfirmation(transferAccount, false, null),
                new TransferConfirmation(UUID.randomUUID(), true, null) }) {
            var unchecked = new ar.com.dimensiontech.gestion.sales.SalesService.CreateSale(
                    session.id(), warehouse, customer, null, "sale-unverified-001", request.lines(),
                    List.of(new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                            transferMethod, new java.math.BigDecimal("80000.00"), check)));
            var error = assertThrows(ResponseStatusException.class, () -> sales.createCashSale(adminSession, unchecked));
            assertEquals(check != null && check.verified() ? 409 : 400, error.getStatusCode().value());
        }
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas", Integer.class));
        var saleFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> sales.createCashSale(adminSession, request));
        var replayFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> sales.createCashSale(adminSession, request));
        var sale = saleFuture.join();
        assertEquals("OP-5588", jdbc.queryForObject("""
                SELECT referencia_externa FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?
                """, String.class, transferAccount));
        var replay = replayFuture.join();
        assertEquals("CONFIRMADA", sale.state());
        assertEquals(new java.math.BigDecimal("80000.00"), sale.total());
        assertEquals(sale.id(), replay.id());
        assertEquals(new java.math.BigDecimal("3.0000"),
                inventory.getStock(adminSession, product, warehouse).available());
        assertEquals(new java.math.BigDecimal("90000.00"),
                cash.getSession(adminSession, session.id()).theoreticalCash());

        var invalidMixedSale = new ar.com.dimensiontech.gestion.sales.SalesService.CreateSale(
                session.id(), warehouse, customer, null, "sale-invalid-mixed-001",
                List.of(new ar.com.dimensiontech.gestion.sales.SalesService.SaleLineInput(
                        product, java.math.BigDecimal.ONE)),
                List.of(
                        new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                                cashMethod, new java.math.BigDecimal("1000.00")),
                        new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                                transferMethod, new java.math.BigDecimal("1000.00"),
                                new TransferConfirmation(transferAccount, true, null))));
        assertThrows(ResponseStatusException.class, () -> sales.createCashSale(adminSession, invalidMixedSale));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas", Integer.class));
        assertEquals(new java.math.BigDecimal("3.0000"),
                inventory.getStock(adminSession, product, warehouse).available());
        assertThrows(ResponseStatusException.class, () -> sales.createCashSale(adminSession,
                new ar.com.dimensiontech.gestion.sales.SalesService.CreateSale(
                        session.id(), warehouse, customer, cashMethod, "sale-key-001",
                        List.of(new ar.com.dimensiontech.gestion.sales.SalesService.SaleLineInput(
                                product, java.math.BigDecimal.ONE)))));
        var partialRefundCommand = new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundCommand(
                "MISMO_MEDIO", "Devolución parcial de prueba", "refund-partial-001", session.id(),
                List.of(new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundLineInput(
                        sale.lines().get(0).id(), java.math.BigDecimal.ONE, "BUENO")));
        var refundFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> salesReturns.refund(adminSession, sale.id(), partialRefundCommand));
        var refundReplayFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> salesReturns.refund(adminSession, sale.id(), partialRefundCommand));
        var partialRefund = refundFuture.join();
        var refundReplay = refundReplayFuture.join();
        assertEquals(partialRefund.id(), refundReplay.id());
        assertEquals(new java.math.BigDecimal("40000.00"), partialRefund.amount());
        assertThrows(ResponseStatusException.class, () -> salesReturns.refund(adminSession, sale.id(),
                new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundCommand(
                        "MISMO_MEDIO", "Devolución parcial de prueba", "refund-partial-001", session.id(),
                        List.of(new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundLineInput(
                                sale.lines().get(0).id(), new java.math.BigDecimal("0.5000"), "BUENO")))));
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.ventas_devoluciones_pagos WHERE devolucion_id = ?",
                Integer.class, partialRefund.id()));
        assertEquals(new java.math.BigDecimal("40000.00"), jdbc.queryForObject(
                "SELECT SUM(importe) FROM dimension_tech.ventas_devoluciones_pagos WHERE devolucion_id = ?",
                java.math.BigDecimal.class, partialRefund.id()));
        assertEquals(new java.math.BigDecimal("4.0000"),
                inventory.getStock(adminSession, product, warehouse).available());

        var invalidExchange = new ar.com.dimensiontech.gestion.sales.SalesExchangeService.ExchangeCommand(
                session.id(), warehouse, "Prueba de stock insuficiente", "exchange-insufficient-001",
                List.of(new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundLineInput(
                        sale.lines().get(0).id(), java.math.BigDecimal.ONE, "BUENO")),
                List.of(new ar.com.dimensiontech.gestion.sales.SalesService.SaleLineInput(
                        replacementProduct, java.math.BigDecimal.valueOf(3))),
                List.of(new ar.com.dimensiontech.gestion.sales.SalesExchangeService.PaymentInput(
                        cashMethod, new java.math.BigDecimal("95000.00"))));
        assertThrows(ResponseStatusException.class,
                () -> salesExchanges.exchange(adminSession, sale.id(), invalidExchange));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas_devoluciones", Integer.class));
        assertEquals(new java.math.BigDecimal("4.0000"),
                inventory.getStock(adminSession, product, warehouse).available());
        assertEquals(new java.math.BigDecimal("2.0000"),
                inventory.getStock(adminSession, replacementProduct, warehouse).available());

        var exchangeCommand = new ar.com.dimensiontech.gestion.sales.SalesExchangeService.ExchangeCommand(
                session.id(), warehouse, "Cambio por decisión del cliente", "exchange-key-001",
                List.of(new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundLineInput(
                        sale.lines().get(0).id(), java.math.BigDecimal.ONE, "BUENO")),
                List.of(new ar.com.dimensiontech.gestion.sales.SalesService.SaleLineInput(
                        replacementProduct, java.math.BigDecimal.ONE)),
                List.of(new ar.com.dimensiontech.gestion.sales.SalesExchangeService.PaymentInput(
                        cashMethod, new java.math.BigDecimal("5000.00"))));
        var exchangeFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> salesExchanges.exchange(adminSession, sale.id(), exchangeCommand));
        var exchangeReplayFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> salesExchanges.exchange(adminSession, sale.id(), exchangeCommand));
        var exchange = exchangeFuture.join();
        var exchangeReplay = exchangeReplayFuture.join();
        assertEquals(exchange.id(), exchangeReplay.id());
        assertEquals(new java.math.BigDecimal("40000.00"), exchange.returnedValue());
        assertEquals(new java.math.BigDecimal("45000.00"), exchange.replacementValue());
        assertEquals(new java.math.BigDecimal("40000.00"), exchange.creditApplied());
        assertEquals(new java.math.BigDecimal("5000.00"), exchange.differenceDue());
        assertEquals(new java.math.BigDecimal("0.00"), exchange.remainingCredit());
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas_cambios", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.documentos_compensaciones", Integer.class));
        assertEquals(new java.math.BigDecimal("1.0000"),
                inventory.getStock(adminSession, replacementProduct, warehouse).available());
        assertEquals(new java.math.BigDecimal("5.0000"),
                inventory.getStock(adminSession, product, warehouse).available());
        assertEquals(new java.math.BigDecimal("55000.00"),
                cash.getSession(adminSession, session.id()).theoreticalCash());

        UUID replacementSaleDetailId = jdbc.queryForObject(
                "SELECT id FROM dimension_tech.ventas_detalles WHERE venta_id = ?",
                UUID.class, exchange.replacementSaleId());
        var replacementConditions = List.of(
                new ar.com.dimensiontech.gestion.sales.SalesReturnsService.CancelLineCondition(
                        replacementSaleDetailId, "BUENO"));
        var cancelCommand = new ar.com.dimensiontech.gestion.sales.SalesReturnsService.CancelCommand(
                "MISMO_MEDIO", "Anulación integral de la venta de reemplazo",
                "cancel-replacement-001", session.id(), replacementConditions);
        var cancellationFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> salesReturns.cancel(adminSession, exchange.replacementSaleId(), cancelCommand));
        var cancellationReplayFuture = java.util.concurrent.CompletableFuture.supplyAsync(
                () -> salesReturns.cancel(adminSession, exchange.replacementSaleId(), cancelCommand));
        var cancelled = cancellationFuture.join();
        var cancellationReplay = cancellationReplayFuture.join();
        assertEquals(cancelled.id(), cancellationReplay.id());
        assertEquals(new java.math.BigDecimal("45000.00"), cancelled.amount());
        assertThrows(ResponseStatusException.class, () -> salesReturns.cancel(adminSession,
                exchange.replacementSaleId(), new ar.com.dimensiontech.gestion.sales.SalesReturnsService.CancelCommand(
                        "MISMO_MEDIO", "Motivo distinto con la misma clave",
                        "cancel-replacement-001", session.id(), replacementConditions)));
        assertEquals("ANULADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.ventas WHERE id = ?",
                String.class, exchange.replacementSaleId()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.documentos_compensaciones_reversas",
                Integer.class));
        assertEquals("vigente", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?",
                String.class, jdbc.queryForObject(
                        "SELECT documento_credito_id FROM dimension_tech.documentos_compensaciones LIMIT 1",
                        UUID.class)));
        assertEquals(new java.math.BigDecimal("2.0000"),
                inventory.getStock(adminSession, replacementProduct, warehouse).available());
        assertEquals(new java.math.BigDecimal("50000.00"),
                cash.getSession(adminSession, session.id()).theoreticalCash());
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas", Integer.class));
        assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.operaciones_pago", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.pagos_aplicaciones", Integer.class));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas_devoluciones", Integer.class));

        var secondSale = sales.createCashSale(adminSession,
                new ar.com.dimensiontech.gestion.sales.SalesService.CreateSale(
                        session.id(), warehouse, customer, null, "sale-credit-switch-001",
                        List.of(new ar.com.dimensiontech.gestion.sales.SalesService.SaleLineInput(
                                product, java.math.BigDecimal.valueOf(2))),
                        List.of(
                                new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                                        cashMethod, new java.math.BigDecimal("50000.00")),
                                new ar.com.dimensiontech.gestion.sales.SalesService.PaymentAllocationInput(
                                        transferMethod, new java.math.BigDecimal("30000.00"),
                                        new TransferConfirmation(transferAccount, true, null)))));
        var creditRefund = salesReturns.refund(adminSession, secondSale.id(),
                new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundCommand(
                        "SALDO_FAVOR", "Primera devolución a saldo a favor", "refund-credit-first-001", null,
                        List.of(new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundLineInput(
                                secondSale.lines().get(0).id(), java.math.BigDecimal.ONE, "BUENO"))));
        assertEquals(new java.math.BigDecimal("40000.00"), creditRefund.amount());
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.ventas_devoluciones_origenes WHERE devolucion_id = ?",
                Integer.class, creditRefund.id()));
        assertEquals(new java.math.BigDecimal("40000.00"), jdbc.queryForObject(
                "SELECT SUM(importe) FROM dimension_tech.ventas_devoluciones_origenes WHERE devolucion_id = ?",
                java.math.BigDecimal.class, creditRefund.id()));

        var secondMethodRefund = salesReturns.refund(adminSession, secondSale.id(),
                new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundCommand(
                        "MISMO_MEDIO", "Segunda devolución por medios originales", "refund-method-second-001",
                        session.id(),
                        List.of(new ar.com.dimensiontech.gestion.sales.SalesReturnsService.RefundLineInput(
                                secondSale.lines().get(0).id(), java.math.BigDecimal.ONE, "BUENO"))));
        assertEquals(new java.math.BigDecimal("40000.00"), secondMethodRefund.amount());
        assertEquals(new java.math.BigDecimal("40000.00"), jdbc.queryForObject(
                "SELECT SUM(importe) FROM dimension_tech.ventas_devoluciones_pagos WHERE devolucion_id = ?",
                java.math.BigDecimal.class, secondMethodRefund.id()));
        assertEquals(new java.math.BigDecimal("25000.00"), jdbc.queryForObject("""
                SELECT SUM(vdp.importe) FROM dimension_tech.ventas_devoluciones_pagos vdp
                JOIN dimension_tech.operaciones_pago op ON op.id = vdp.operacion_pago_original_id
                WHERE vdp.devolucion_id = ? AND op.medio_pago_id = ?
                """, java.math.BigDecimal.class, secondMethodRefund.id(), cashMethod));
        assertEquals(new java.math.BigDecimal("15000.00"), jdbc.queryForObject("""
                SELECT SUM(vdp.importe) FROM dimension_tech.ventas_devoluciones_pagos vdp
                JOIN dimension_tech.operaciones_pago op ON op.id = vdp.operacion_pago_original_id
                WHERE vdp.devolucion_id = ? AND op.medio_pago_id = ?
                """, java.math.BigDecimal.class, secondMethodRefund.id(), transferMethod));
        assertEquals(new java.math.BigDecimal("5.0000"),
                inventory.getStock(adminSession, product, warehouse).available());
        assertEquals(new java.math.BigDecimal("90000.00"),
                cash.getSession(adminSession, session.id()).theoreticalCash());
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas", Integer.class));
        assertEquals(10, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.operaciones_pago", Integer.class));
        assertEquals(5, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.pagos_aplicaciones", Integer.class));
        assertEquals(5, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas_devoluciones", Integer.class));
    }

    @Test
    void cashSessionOpeningMovementsAndClosingReconcileTheoreticalCash() {
        UUID branch = UUID.randomUUID();
        UUID box = UUID.randomUUID();
        UUID pos = UUID.randomUUID();
        UUID cashMethod = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("""
                INSERT INTO dimension_tech.cajas
                    (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, 'CAJA-01', 'Caja principal', 'ARS', 'ACTIVA', true, now())
                """, box, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.puestos_pos
                    (id, sucursal_id, caja_id, codigo, nombre, activo)
                VALUES (?, ?, ?, 'POS-01', 'Puesto principal', true)
                """, pos, branch, box);
        jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'EFECTIVO', 'Efectivo', null, false, true, true)", cashMethod);

        String[] codes = {"caja.abrir", "caja.movimiento", "caja.cerrar", "caja.ver"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'CAJA', 'GESTIONAR', 'CAJA')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        var session = cash.openSession(adminSession,
                new ar.com.dimensiontech.gestion.cash.CashService.OpenSession(
                        box, pos, java.math.BigDecimal.valueOf(10000)));
        assertEquals("ABIERTA", session.state());
        assertEquals(new java.math.BigDecimal("10000.00"), session.theoreticalCash());
        assertThrows(ResponseStatusException.class, () -> cash.openSession(adminSession,
                new ar.com.dimensiontech.gestion.cash.CashService.OpenSession(
                        box, pos, java.math.BigDecimal.ZERO)));

        var incoming = new ar.com.dimensiontech.gestion.cash.CashService.ManualMovement(
                java.math.BigDecimal.valueOf(5000), "entrada", "Cobro manual", "cash-in-1");
        var firstMovement = cash.createManualMovement(adminSession, session.id(), incoming);
        var replay = cash.createManualMovement(adminSession, session.id(), incoming);
        assertEquals(firstMovement.id(), replay.id());
        assertThrows(ResponseStatusException.class, () -> cash.createManualMovement(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.ManualMovement(
                        java.math.BigDecimal.valueOf(6000), "entrada", "Cobro manual", "cash-in-1")));
        cash.createManualMovement(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.ManualMovement(
                        java.math.BigDecimal.valueOf(2000), "salida", "Pago menor", "cash-out-1"));
        assertEquals(new java.math.BigDecimal("13000.00"), cash.getSession(adminSession, session.id()).theoreticalCash());

        UUID pendingPointPayment = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.operaciones_pago
                    (id, estado, proveedor, ambiente, caja_sesion_id)
                VALUES (?, 'PENDIENTE_CONFIRMACION', 'MERCADO_PAGO', 'sandbox', ?)
                """, pendingPointPayment, session.id());
        assertThrows(ResponseStatusException.class, () -> cash.closeSession(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.CloseSession(
                        java.math.BigDecimal.valueOf(13000), null)));
        jdbc.update("DELETE FROM dimension_tech.operaciones_pago WHERE id = ?", pendingPointPayment);

        var closed = cash.closeSession(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.CloseSession(
                        java.math.BigDecimal.valueOf(12900), "Diferencia de arqueo"));
        assertEquals("CERRADA", closed.state());
        assertEquals(new java.math.BigDecimal("13000.00"), closed.theoreticalCash());
        assertThrows(ResponseStatusException.class, () -> cash.closeSession(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.CloseSession(
                        java.math.BigDecimal.valueOf(12900), "Segundo cierre")));
    }

    @Test
    void purchaseOrdersSupportIdempotentPartialReceiptsAndUpdateStock() {
        UUID branch = UUID.randomUUID();
        UUID warehouse = UUID.randomUUID();
        UUID supplier = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.depositos VALUES (?, ?, true)", warehouse, branch);
        jdbc.update("INSERT INTO dimension_tech.proveedores (id, codigo_proveedor, estado, creado_en, actualizado_en) VALUES (?, 'PROV-001', 'ACTIVO', now(), now())", supplier);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, costo_referencia_actual,
                     moneda_costo_referencia, precio_venta_actual, moneda_precio_venta,
                     stock_minimo, estado, creado_en, actualizado_en)
                VALUES (?, 'REP-PUR-1', 'Repuesto compra', ?, 'REPUESTO', 'UNIDAD', true,
                        false, false, 15000, 'ARS', 30000, 'ARS', 1, 'ACTIVO', now(), now())
                """, product, UUID.randomUUID());

        String[] codes = {"compras.crear", "compras.aprobar", "compras.recibir", "compras.ver", "inventario.ver"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'COMPRAS', 'GESTIONAR', 'COMPRA')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        var draft = purchases.create(adminSession,
                new ar.com.dimensiontech.gestion.purchases.PurchaseService.CreatePurchase(
                        supplier, branch, "ARS", java.math.BigDecimal.ZERO, null, "Compra de prueba",
                        List.of(new ar.com.dimensiontech.gestion.purchases.PurchaseService.PurchaseLineInput(
                                product, java.math.BigDecimal.TEN, java.math.BigDecimal.valueOf(20000)))));
        assertEquals("BORRADOR", draft.state());
        var approved = purchases.approve(adminSession, draft.id());
        assertEquals("APROBADA", approved.state());
        UUID lineId = approved.lines().get(0).id();

        var firstCommand = new ar.com.dimensiontech.gestion.purchases.PurchaseService.ReceiveCommand(
                warehouse, "REMITO-1", "Recepción parcial", "receipt-key-1",
                List.of(new ar.com.dimensiontech.gestion.purchases.PurchaseService.ReceiveLineInput(
                        lineId, java.math.BigDecimal.valueOf(5), java.math.BigDecimal.valueOf(4),
                        java.math.BigDecimal.ONE, "Una unidad rechazada")));
        var firstReceipt = purchases.receivePartial(adminSession, draft.id(), firstCommand);
        assertEquals("PARCIAL", firstReceipt.purchaseOrderState());
        var replay = purchases.receivePartial(adminSession, draft.id(), firstCommand);
        assertEquals(firstReceipt.id(), replay.id());
        assertThrows(ResponseStatusException.class, () -> purchases.receivePartial(adminSession, draft.id(),
                new ar.com.dimensiontech.gestion.purchases.PurchaseService.ReceiveCommand(
                        warehouse, "REMITO-1", "Cambio de cantidades", "receipt-key-1",
                        List.of(new ar.com.dimensiontech.gestion.purchases.PurchaseService.ReceiveLineInput(
                                lineId, java.math.BigDecimal.ONE, java.math.BigDecimal.ONE,
                                java.math.BigDecimal.ZERO, null)))));

        var secondReceipt = purchases.receivePartial(adminSession, draft.id(),
                new ar.com.dimensiontech.gestion.purchases.PurchaseService.ReceiveCommand(
                        warehouse, "REMITO-2", null, "receipt-key-2",
                        List.of(new ar.com.dimensiontech.gestion.purchases.PurchaseService.ReceiveLineInput(
                                lineId, java.math.BigDecimal.valueOf(5), java.math.BigDecimal.valueOf(5),
                                java.math.BigDecimal.ZERO, null))));
        assertEquals("RECIBIDA", secondReceipt.purchaseOrderState());
        assertEquals(new java.math.BigDecimal("9.0000"),
                inventory.getStock(adminSession, product, warehouse).physical());
        Integer receipts = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.compras_recepciones WHERE orden_compra_id = ?",
                Integer.class, draft.id());
        assertEquals(2, receipts);
    }

    @Test
    void budgetVersionsSnapshotPricesAndAuthorizeOnlyTheCurrentVersion() {
        UUID branch = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID equipmentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        UUID person = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-BUDGET-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Samsung', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.equipos(id, tipo_equipo_id, marca_id, creado_en, actualizado_en) VALUES (?, ?, ?, now(), now())",
                equipmentId, type, brand);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id, equipo_id,
                     estado_orden_id, prioridad, canal_ingreso, fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, 'OT-BUDGET-1', 1, 2026, ?, ?, ?, ?, 'NORMAL', 'MOSTRADOR', now(), ?, now(), now())
                """, orderId, branch, customer, equipmentId, status, adminUser);

        String[] codes = {"presupuestos.crear", "presupuestos.ver", "presupuestos.autorizar"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'PRESUPUESTOS', 'GESTIONAR', 'PRESUPUESTO')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        UUID tariff = UUID.randomUUID();
        UUID tariffVersion = UUID.randomUUID();
        UUID laborDetail = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tarifas VALUES (?, 'TALLER', 'Taller', null, true, true, ?, now())",
                tariff, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.tarifas_versiones
                    (id, tarifa_id, moneda, formula_tipo, formula_config, vigente_desde, creada_por, creada_en)
                VALUES (?, ?, 'ARS', 'FIJO', '{}'::jsonb, now() - interval '1 day', ?, now())
                """, tariffVersion, tariff, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.tarifas_detalles
                    (id, tarifa_version_id, codigo_trabajo, descripcion, importe, activo)
                VALUES (?, ?, 'CAMBIO_MODULO', 'Cambio de módulo', 50000, true)
                """, laborDetail, tariffVersion);
        UUID specificLaborDetail = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.tarifas_detalles
                    (id, tarifa_version_id, codigo_trabajo, descripcion, tipo_equipo_id, importe, activo)
                VALUES (?, ?, 'CAMBIO_MODULO', 'Cambio de módulo para celular', ?, 60000, true)
                """, specificLaborDetail, tariffVersion, type);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, costo_referencia_actual,
                     moneda_costo_referencia, precio_venta_actual, moneda_precio_venta,
                     stock_minimo, estado, creado_en, actualizado_en)
                VALUES (?, 'MOD-001', 'Módulo de prueba', ?, 'REPUESTO', 'UNIDAD', true,
                        false, false, 20000, 'ARS', 40000, 'ARS', 1, 'ACTIVO', now(), now())
                """, product, UUID.randomUUID());

        var genericCommand = new ar.com.dimensiontech.gestion.budgets.BudgetService.CreateBudget(
                tariffVersion,
                List.of(
                        new ar.com.dimensiontech.gestion.budgets.BudgetService.BudgetLine(
                                "REPUESTO", product, null, java.math.BigDecimal.valueOf(2)),
                        new ar.com.dimensiontech.gestion.budgets.BudgetService.BudgetLine(
                                "MANO_OBRA", null, laborDetail, java.math.BigDecimal.ONE)),
                null, "No debe aceptar tarifa genérica si hay una específica");
        assertThrows(ResponseStatusException.class, () -> budgets.createVersionForCurrentTariff(
                adminSession, orderId, tariff, genericCommand.lines(), genericCommand.validUntil(), genericCommand.conditions()));

        var command = new ar.com.dimensiontech.gestion.budgets.BudgetService.CreateBudget(
                tariffVersion,
                List.of(
                        new ar.com.dimensiontech.gestion.budgets.BudgetService.BudgetLine(
                                "REPUESTO", product, null, java.math.BigDecimal.valueOf(2)),
                        new ar.com.dimensiontech.gestion.budgets.BudgetService.BudgetLine(
                                "MANO_OBRA", null, specificLaborDetail, java.math.BigDecimal.ONE)),
                null, "Presupuesto de prueba");
        var first = budgets.createVersionForCurrentTariff(
                adminSession, orderId, tariff, command.lines(), command.validUntil(), command.conditions());
        assertEquals(1, first.version());
        assertEquals(new java.math.BigDecimal("80000.00"), first.partsSubtotal());
        assertEquals(new java.math.BigDecimal("60000.00"), first.laborSubtotal());
        assertEquals(new java.math.BigDecimal("140000.00"), first.total());
        assertEquals(2, first.lines().size());

        budgets.authorizeVersion(adminSession, first.id(), first.versionId(), true, "MOSTRADOR");
        assertEquals("AUTORIZADO", budgets.getCurrent(adminSession, orderId).status());

        var second = budgets.createVersionForCurrentTariff(
                adminSession, orderId, tariff, command.lines(), command.validUntil(), command.conditions());
        assertEquals(2, second.version());
        assertEquals("PENDIENTE", second.status());
        assertThrows(ResponseStatusException.class,
                () -> budgets.authorizeVersion(adminSession, second.id(), first.versionId(), true, "WHATSAPP"));
        budgets.authorizeVersion(adminSession, second.id(), second.versionId(), false, "WHATSAPP");
        assertEquals("RECHAZADO", budgets.getCurrent(adminSession, orderId).status());
        Integer oldVersionLines = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.presupuesto_detalles WHERE presupuesto_version_id = ?",
                Integer.class, first.versionId());
        assertEquals(2, oldVersionLines);
    }

    @Test
    void tariffCatalogIsInitializedVersionedAuditedAndUsesOnlyCurrentPrices() {
        var catalog = tariffs.initializeCatalog(adminSession);
        assertEquals(4, catalog.size());
        assertEquals("TALLER_LOCAL", catalog.stream().filter(
                ar.com.dimensiontech.gestion.budgets.TariffService.TariffView::defaultTariff)
                .findFirst().orElseThrow().code());
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tarifas WHERE es_predeterminada = true", Integer.class));
        tariffs.initializeCatalog(adminSession);
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.tarifas", Integer.class));

        UUID workshopTariff = jdbc.queryForObject(
                "SELECT id FROM dimension_tech.tarifas WHERE codigo = 'TALLER_LOCAL'", UUID.class);
        var first = tariffs.createVersion(adminSession, workshopTariff,
                new ar.com.dimensiontech.gestion.budgets.TariffService.CreateTariffVersion(
                        "ARS", "IMPORTE_DIRECTO", java.time.Instant.now().minusSeconds(60),
                        "Carga inicial de prueba",
                        List.of(new ar.com.dimensiontech.gestion.budgets.TariffService.TariffDetailInput(
                                "CAMBIO_MODULO", "Cambio de módulo", null, null, null,
                                new java.math.BigDecimal("50000.00")))));
        assertEquals(new java.math.BigDecimal("50000.00"), first.details().get(0).amount());
        assertEquals(first.id(), tariffs.resolveCurrentVersion(null));
        assertEquals("ARS", first.currency());

        var futureStart = java.time.Instant.now().plusSeconds(3600).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        var second = tariffs.createVersion(adminSession, workshopTariff,
                new ar.com.dimensiontech.gestion.budgets.TariffService.CreateTariffVersion(
                        "ARS", "IMPORTE_DIRECTO", futureStart, "Actualización programada",
                        List.of(new ar.com.dimensiontech.gestion.budgets.TariffService.TariffDetailInput(
                                "CAMBIO_MODULO", "Cambio de módulo", null, null, null,
                                new java.math.BigDecimal("55000.00")))));
        assertEquals(futureStart, second.effectiveFrom());
        assertEquals(futureStart, jdbc.queryForObject(
                "SELECT vigente_hasta FROM dimension_tech.tarifas_versiones WHERE id = ?",
                java.sql.Timestamp.class, first.id()).toInstant());
        assertEquals(first.id(), tariffs.resolveCurrentVersion(workshopTariff));
        assertEquals(2, tariffs.listVersions(adminSession, workshopTariff).size());

        UUID branch = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'TAR', 'Caseros tarifas', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        UUID permission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'presupuestos.crear', 'PRESUPUESTOS', 'CREAR', 'PRESUPUESTO')",
                permission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, permission);
        var visible = tariffs.listCatalog(adminSession, branch);
        assertEquals(4, visible.size());
        var currentWorkshop = visible.stream().filter(t -> t.id().equals(workshopTariff))
                .findFirst().orElseThrow().currentVersion();
        assertEquals(first.id(), currentWorkshop.id());
        assertEquals(new java.math.BigDecimal("50000.00"), currentWorkshop.details().get(0).amount());

        assertNotNull(jdbc.queryForObject("""
                SELECT datos_despues FROM dimension_tech.auditoria_eventos
                 WHERE accion = 'VERSION_TARIFARIA_CREADA' AND entidad_id = ?
                 ORDER BY ocurrido_en DESC LIMIT 1
                """, String.class, workshopTariff));
        assertThrows(ResponseStatusException.class, () -> tariffs.createVersion(adminSession, workshopTariff,
                new ar.com.dimensiontech.gestion.budgets.TariffService.CreateTariffVersion(
                        "ARS", "PORCENTAJE", java.time.Instant.now().plusSeconds(7200), "Fórmula no habilitada",
                        List.of(new ar.com.dimensiontech.gestion.budgets.TariffService.TariffDetailInput(
                                "FRP", "Liberación FRP", null, null, null,
                                new java.math.BigDecimal("1000.00"))))));
    }

    @Test
    void inventoryReservationsConsumptionReleaseAndAdjustmentsAreAtomicAndIdempotent() {
        UUID branch = UUID.randomUUID();
        UUID warehouse = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID equipmentId = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.depositos VALUES (?, ?, true)", warehouse, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, costo_referencia_actual,
                     moneda_costo_referencia, stock_minimo, estado, creado_en, actualizado_en)
                VALUES (?, 'REP-001', 'Modulo de prueba', ?, 'REPUESTO', 'UNIDAD', true,
                        false, false, 10000, 'ARS', 1, 'ACTIVO', now(), now())
                """, product, UUID.randomUUID());
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 10, 0, 0, 10, now(), 0)
                """, UUID.randomUUID(), product, warehouse);
        UUID storageLocation = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones
                    (id, deposito_id, codigo, nombre, producto_id, qr_token, estado, zona, creada_por)
                VALUES (?, ?, 'REP-01-A1', 'Repuestos de prueba', ?, ?, 'ACTIVA', 'ALMACENAMIENTO', ?)
                """, storageLocation, warehouse, product, UUID.randomUUID(), adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicacion_existencias
                    (id, ubicacion_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, 10, 0, 0, 10, now(), 0)
                """, UUID.randomUUID(), storageLocation);

        UUID person = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-STOCK-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Apple', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.equipos(id, tipo_equipo_id, marca_id, creado_en, actualizado_en) VALUES (?, ?, ?, now(), now())",
                equipmentId, type, brand);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id, equipo_id,
                     estado_orden_id, prioridad, canal_ingreso, fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, 'OT-STOCK-1', 1, 2026, ?, ?, ?, ?, 'NORMAL', 'MOSTRADOR', now(), ?, now(), now())
                """, order, branch, customer, equipmentId, status, adminUser);
        UUID repairIntervention = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.orden_intervenciones
                    (id, orden_id, tipo_intervencion, descripcion, estado, prioridad, creado_por, creado_en)
                VALUES (?, ?, 'REPARACION', 'Reparación de prueba', 'EN_CURSO', 'NORMAL', ?, now())
                """, repairIntervention, order, adminUser);

        String[] codes = {"inventario.ver", "inventario.reservar", "inventario.consumir", "inventario.liberar", "inventario.ajustar"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'INVENTARIO', 'GESTIONAR', 'STOCK')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        var command = new ar.com.dimensiontech.gestion.inventory.InventoryService.ReserveCommand(
                product, warehouse, order, repairIntervention, java.math.BigDecimal.valueOf(4), null, "reserve-001");
        var reservation = inventory.reserve(adminSession, command);
        var repeated = inventory.reserve(adminSession, command);
        assertEquals(reservation.id(), repeated.id());
        assertEquals(new java.math.BigDecimal("6.0000"), inventory.getStock(adminSession, product, warehouse).available());
        assertEquals(new java.math.BigDecimal("4.0000"), inventory.getStock(adminSession, product, warehouse).reserved());

        assertThrows(ResponseStatusException.class,
                () -> inventory.consumeReservation(adminSession, reservation.id(),
                        java.math.BigDecimal.valueOf(4), "consume-001"));
        var afterRejectedConsume = inventory.getStock(adminSession, product, warehouse);
        assertEquals(new java.math.BigDecimal("10.0000"), afterRejectedConsume.physical());
        assertEquals(new java.math.BigDecimal("4.0000"), afterRejectedConsume.reserved());
        assertEquals(new java.math.BigDecimal("6.0000"), afterRejectedConsume.available());

        inventory.releaseReservation(adminSession, reservation.id(), "No se utilizó");
        var afterRelease = inventory.getStock(adminSession, product, warehouse);
        assertEquals(new java.math.BigDecimal("10.0000"), afterRelease.physical());
        assertEquals(new java.math.BigDecimal("0.0000"), afterRelease.reserved());
        assertEquals(new java.math.BigDecimal("10.0000"), afterRelease.available());

        var secondReservation = inventory.reserve(adminSession,
                new ar.com.dimensiontech.gestion.inventory.InventoryService.ReserveCommand(
                        product, warehouse, order, repairIntervention, java.math.BigDecimal.ONE, null, "reserve-duplicate-check"));
        assertThrows(ResponseStatusException.class,
                () -> inventory.consumeReservation(adminSession, secondReservation.id(),
                        java.math.BigDecimal.ONE, "consume-direct-closed"));
        inventory.releaseReservation(adminSession, secondReservation.id(), "Reserva de prueba liberada");

        var releaseReservation = inventory.reserve(adminSession,
                new ar.com.dimensiontech.gestion.inventory.InventoryService.ReserveCommand(
                        product, warehouse, order, repairIntervention, java.math.BigDecimal.valueOf(2), null, "reserve-002"));
        inventory.releaseReservation(adminSession, releaseReservation.id(), "No se utilizó");
        assertEquals(new java.math.BigDecimal("10.0000"), inventory.getStock(adminSession, product, warehouse).available());

        var entryMovement = inventory.adjust(adminSession,
                new ar.com.dimensiontech.gestion.inventory.InventoryService.AdjustmentCommand(
                        product, warehouse, java.math.BigDecimal.valueOf(5), "entrada", "Reposición", "adjust-001"));
        var repeatedEntry = inventory.adjust(adminSession,
                new ar.com.dimensiontech.gestion.inventory.InventoryService.AdjustmentCommand(
                        product, warehouse, java.math.BigDecimal.valueOf(5), "entrada", "Reposición", "adjust-001"));
        assertEquals(entryMovement.id(), repeatedEntry.id());
        inventory.adjust(adminSession, new ar.com.dimensiontech.gestion.inventory.InventoryService.AdjustmentCommand(
                product, warehouse, java.math.BigDecimal.valueOf(3), "salida", "Diferencia inventario", "adjust-002"));
        var finalStock = inventory.getStock(adminSession, product, warehouse);
        assertEquals(new java.math.BigDecimal("12.0000"), finalStock.physical());
        assertEquals(new java.math.BigDecimal("12.0000"), finalStock.available());
        assertThrows(ResponseStatusException.class, () -> inventory.adjust(adminSession,
                new ar.com.dimensiontech.gestion.inventory.InventoryService.AdjustmentCommand(
                        product, warehouse, java.math.BigDecimal.valueOf(13), "salida", "No debe permitir negativo", "adjust-003")));
    }

    @Test
    void interventionLifecycleTracksAssignedTechnicianAndWorkPeriods() {
        UUID branch = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID equipmentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        UUID person = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-INTERV-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Xiaomi', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.equipos(id, tipo_equipo_id, marca_id, creado_en, actualizado_en) VALUES (?, ?, ?, now(), now())",
                equipmentId, type, brand);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id, equipo_id,
                     estado_orden_id, prioridad, canal_ingreso, fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, 'OT-TEST-2026-1', 1, 2026, ?, ?, ?, ?, 'NORMAL', 'MOSTRADOR', now(), ?, now(), now())
                """, orderId, branch, customer, equipmentId, status, adminUser);

        String[] codes = {"intervenciones.crear", "intervenciones.asignar", "intervenciones.trabajar", "intervenciones.ver"};
        for (String code : codes) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'INTERVENCIONES', 'GESTIONAR', 'INTERVENCION')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        var created = interventions.create(adminSession, orderId,
                new ar.com.dimensiontech.gestion.interventions.InterventionService.CreateIntervention(
                        "DIAGNOSTICO", "Diagnóstico inicial", "NORMAL", null, null));
        assertEquals("PENDIENTE", created.state());
        interventions.assignParticipant(adminSession, created.id(), adminEmployee, "TECNICO");
        var assigned = interventions.get(adminSession, created.id());
        assertEquals(1, assigned.participants().size());
        assertEquals(adminEmployee, assigned.participants().get(0).employeeId());
        assertEquals("EN_CURSO", interventions.start(adminSession, created.id()).state());
        assertEquals("PAUSADA", interventions.pause(adminSession, created.id(), "Esperando repuesto").state());
        assertEquals("EN_CURSO", interventions.start(adminSession, created.id()).state());
        var completed = interventions.complete(adminSession, created.id(), "Pruebas finalizadas");
        assertEquals("COMPLETADA", completed.state());
        assertEquals(2, completed.workPeriods().size());
        assertTrue(completed.workPeriods().stream().allMatch(period -> period.finishedAt() != null));
        Integer periods = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.intervencion_periodos WHERE intervencion_id = ? AND fin_en IS NOT NULL",
                Integer.class, created.id());
        assertEquals(2, periods);
    }

    @Test
    void qualityControlsPersistMandatoryResultsRejectDuplicatesAndRequireAuthorizedException() {
        UUID branch = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID deliveredStatus = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID equipmentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS-QC', 'Caseros calidad', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'ENTREGADA', 'Entregada', 9, true, true)", deliveredStatus);
        UUID person = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-QC-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR-QC', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Samsung-QC', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.equipos(id, tipo_equipo_id, marca_id, creado_en, actualizado_en) VALUES (?, ?, ?, now(), now())",
                equipmentId, type, brand);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id, equipo_id,
                     estado_orden_id, prioridad, canal_ingreso, fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, 'OT-QC-2026-1', 1, 2026, ?, ?, ?, ?, 'NORMAL', 'MOSTRADOR', now(), ?, now(), now())
                """, orderId, branch, customer, equipmentId, status, adminUser);

        for (String code : new String[] {"calidad.crear", "calidad.ver", "calidad.registrar", "calidad.finalizar", "calidad.excepcion"}) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'CALIDAD', 'GESTIONAR', 'CONTROL')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        UUID mandatoryTest = UUID.randomUUID();
        UUID optionalTest = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.catalogo_pruebas
                    (id, codigo, nombre, descripcion, categoria, obligatoria_por_defecto, activa)
                VALUES (?, 'QC-OBL-1', 'Encendido', 'Verificar encendido', 'FUNCIONAL', true, true),
                       (?, 'QC-OPT-1', 'Audio', 'Verificar audio', 'FUNCIONAL', false, true)
                """, mandatoryTest, optionalTest);

        var first = quality.create(adminSession, orderId, null);
        assertEquals("PENDIENTE", first.result());
        assertEquals(2, first.results().size());
        assertThrows(ResponseStatusException.class, () -> quality.create(adminSession, orderId, null),
                "No debe abrirse un segundo control mientras exista uno pendiente");
        assertEquals(1, quality.list(adminSession, orderId).size());

        var mandatory = first.results().stream().filter(result -> result.mandatory()).findFirst().orElseThrow();
        quality.recordResult(adminSession, first.id(), mandatory.id(),
                new ar.com.dimensiontech.gestion.quality.QualityService.RecordResult("APROBADO", "Enciende correctamente"));
        assertEquals("APROBADO", quality.finalizeControl(adminSession, first.id()).result());
        Integer storedApproved = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.resultados_pruebas
                 WHERE control_calidad_id = ? AND resultado = 'APROBADO'
                """, Integer.class, first.id());
        assertEquals(1, storedApproved);

        var second = quality.create(adminSession, orderId, null);
        var secondMandatory = second.results().stream().filter(result -> result.mandatory()).findFirst().orElseThrow();
        quality.recordResult(adminSession, second.id(), secondMandatory.id(),
                new ar.com.dimensiontech.gestion.quality.QualityService.RecordResult("FALLIDO", "No supera prueba"));
        assertEquals("RECHAZADO", quality.finalizeControl(adminSession, second.id()).result());
        assertEquals("APROBADO_EXC", quality.approveException(adminSession, second.id(),
                "Excepción aprobada por supervisor tras verificación adicional").result());
        assertThrows(ResponseStatusException.class, () -> quality.recordResult(adminSession, second.id(),
                secondMandatory.id(), new ar.com.dimensiontech.gestion.quality.QualityService.RecordResult("APROBADO", "Intento posterior")),
                "No se permite editar un control finalizado");
        assertEquals(2, quality.list(adminSession, orderId).size());

        for (String code : new String[] {"intervenciones.crear", "intervenciones.asignar",
                "intervenciones.trabajar", "presupuestos.crear", "presupuestos.autorizar",
                "ordenes.cambiar_estado"}) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'TALLER', 'GESTIONAR', 'ORDEN')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        var intervention = interventions.create(adminSession, orderId,
                new ar.com.dimensiontech.gestion.interventions.InterventionService.CreateIntervention(
                        "REPARACION", "Reparación de placa", "NORMAL", null, null));
        interventions.assignParticipant(adminSession, intervention.id(), adminEmployee, "TECNICO");
        interventions.start(adminSession, intervention.id());

        ResponseStatusException blockedByBudget = assertThrows(ResponseStatusException.class,
                () -> orders.changeStatus(adminSession, orderId, "ENTREGADA", "Intento sin presupuesto autorizado"));
        assertEquals(409, blockedByBudget.getStatusCode().value());
        assertTrue(blockedByBudget.getReason().contains("presupuesto"));

        var tariff = tariffs.initializeCatalog(adminSession).get(0);
        var tariffVersion = tariffs.createVersion(adminSession, tariff.id(),
                new ar.com.dimensiontech.gestion.budgets.TariffService.CreateTariffVersion(
                        "ARS", "IMPORTE_DIRECTO", java.time.Instant.now().minusSeconds(60),
                        "Tarifa de prueba de taller",
                        List.of(new ar.com.dimensiontech.gestion.budgets.TariffService.TariffDetailInput(
                                "REPARACION", "Reparación de placa", type, brand, null,
                                new java.math.BigDecimal("5000.00")))));
        var budget = budgets.createVersionForCurrentTariff(adminSession, orderId, tariff.id(),
                List.of(new ar.com.dimensiontech.gestion.budgets.BudgetService.BudgetLine(
                        "MANO_OBRA", null, tariffVersion.details().get(0).id(), java.math.BigDecimal.ONE)),
                null, "Presupuesto para validar entrega");
        budgets.authorizeVersion(adminSession, budget.id(), budget.versionId(), true, "MOSTRADOR");

        ResponseStatusException blockedByWorkshop = assertThrows(ResponseStatusException.class,
                () -> orders.changeStatus(adminSession, orderId, "ENTREGADA", "Intento de entrega con trabajo abierto"));
        assertEquals(409, blockedByWorkshop.getStatusCode().value());
        assertTrue(blockedByWorkshop.getReason().contains("intervenciones técnicas"));

        interventions.complete(adminSession, intervention.id(), "Reparación y pruebas finalizadas");
        UUID reservationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_reservas
                    (id, producto_id, deposito_id, cantidad, orden_id, estado, reservada_por, reservada_en, idempotencia)
                VALUES (?, ?, ?, 1, ?, 'ACTIVA', ?, now(), ?)
                """, reservationId, UUID.randomUUID(), UUID.randomUUID(), orderId,
                adminUser, "workshop-delivery-reservation-" + reservationId);
        ResponseStatusException blockedByInventory = assertThrows(ResponseStatusException.class,
                () -> orders.changeStatus(adminSession, orderId, "ENTREGADA", "Intento con repuesto reservado"));
        assertEquals(409, blockedByInventory.getStatusCode().value());
        assertTrue(blockedByInventory.getReason().contains("repuestos"));
        jdbc.update("UPDATE dimension_tech.inventario_reservas SET estado = 'LIBERADA', liberada_en = now() WHERE id = ?",
                reservationId);

        var delivered = orders.changeStatus(adminSession, orderId, "ENTREGADA", "Control final y entrega autorizada");
        assertEquals("ENTREGADA", delivered.statusCode());
        Integer statusHistory = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.orden_estados_historial WHERE orden_id = ? AND estado_nuevo_id = ?",
                Integer.class, orderId, deliveredStatus);
        assertEquals(1, statusHistory);
    }

    @Test
    void orderReceptionNumbersAreAtomicPerBranchAndYear() throws Exception {
        UUID createPermission = UUID.randomUUID();
        UUID viewPermission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'ordenes.crear', 'ORDENES', 'CREAR', 'ORDEN')",
                createPermission);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'ordenes.ver', 'ORDENES', 'VER', 'ORDEN')",
                viewPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, createPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, viewPermission);

        UUID branch = UUID.randomUUID();
        UUID secondBranch = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID equipmentId = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS2', 'Caseros 2', 'America/Argentina/Buenos_Aires', 'ACTIVO')", secondBranch);
        jdbc.update("INSERT INTO dimension_tech.estados_orden VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true)", status);
        UUID person = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-ORDER-1', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Motorola', 'ACTIVO', now())", brand);
        jdbc.update("""
                INSERT INTO dimension_tech.equipos
                    (id, tipo_equipo_id, marca_id, creado_en, actualizado_en)
                VALUES (?, ?, ?, now(), now())
                """, equipmentId, type, brand);

        var command = new ar.com.dimensiontech.gestion.orders.OrderService.CreateOrder(
                branch, customer, equipmentId, status, "NORMAL", "MOSTRADOR", null,
                "No enciende", "Se apagó durante el uso", "Funda y cargador",
                false, true, true, "RECEPCION-1", "Prueba de recepción");
        var first = orders.create(adminSession, command, "reception-first");
        var retry = orders.create(adminSession, command, "reception-first");
        assertEquals(first.id(), retry.id(), "un reintento con la misma clave debe devolver la misma orden");
        var conflictingCommand = new ar.com.dimensiontech.gestion.orders.OrderService.CreateOrder(
                branch, customer, equipmentId, status, "NORMAL", "MOSTRADOR", null,
                "Otro síntoma declarado", "Se apagó durante el uso", "Funda y cargador",
                false, true, true, "RECEPCION-1", "Prueba de recepción");
        var conflict = assertThrows(ResponseStatusException.class,
                () -> orders.create(adminSession, conflictingCommand, "reception-first"));
        assertEquals(409, conflict.getStatusCode().value());
        var second = orders.create(adminSession, command, "reception-second");
        assertEquals(1, first.sequence());
        assertEquals(2, second.sequence());
        assertTrue(first.number().startsWith("OT-"));
        assertEquals(2, orders.list(adminSession, branch, null, 50).size());
        assertEquals(2, orders.list(adminSession, branch, "RECIBIDA", 50).size());

        var otherBranch = orders.create(adminSession,
                new ar.com.dimensiontech.gestion.orders.OrderService.CreateOrder(
                        secondBranch, customer, equipmentId, status, "NORMAL", "MOSTRADOR", null,
                        "No carga", null, null, false, true, true, "RECEPCION-1", null), "reception-other-branch");
        assertEquals(1, otherBranch.sequence());
        assertEquals(first.year(), otherBranch.year());

        var pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        try {
            var tasks = java.util.stream.IntStream.range(0, 6)
                     .mapToObj(i -> (java.util.concurrent.Callable<Long>) () -> orders.create(adminSession, command, "reception-concurrent-" + i).sequence())
                    .toList();
            var results = pool.invokeAll(tasks).stream().map(future -> {
                try { return future.get(); } catch (Exception ex) { throw new RuntimeException(ex); }
            }).sorted().toList();
            assertEquals(List.of(3L, 4L, 5L, 6L, 7L, 8L), results);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void equipmentCatalogAndRegistrationValidateBrandModelRelationship() {
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        UUID model = UUID.randomUUID();
        UUID permission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Samsung', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.modelos VALUES (?, ?, 'Galaxy A55', 'SM-A556', '5G', 'ACTIVO', now())", model, brand);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'equipos.ver', 'EQUIPOS', 'VER', 'EQUIPO')",
                permission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, permission);
        UUID createPermission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'equipos.crear', 'EQUIPOS', 'CREAR', 'EQUIPO')",
                createPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, createPermission);

        var catalog = equipment.catalog(adminSession);
        assertEquals(1, catalog.types().size());
        assertEquals(1, catalog.brands().size());
        var created = equipment.create(adminSession,
                new ar.com.dimensiontech.gestion.equipment.EquipmentService.CreateEquipment(
                        type, brand, model, null, "Negro", "256 GB", "SERIE-123", "Equipo de prueba"));
        assertEquals("Samsung", created.brandName());
        assertEquals("Galaxy A55", created.modelName());
        UUID otherBrand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Apple', 'ACTIVO', now())", otherBrand);
        assertThrows(ResponseStatusException.class, () -> equipment.create(adminSession,
                new ar.com.dimensiontech.gestion.equipment.EquipmentService.CreateEquipment(
                        type, otherBrand, model, null, null, null, null, null)));
    }

    @Test
    void equipmentRecordFiltersOrdersAndRejectsDuplicateIdentifiers() {
        UUID visibleBranch = UUID.randomUUID();
        UUID hiddenBranch = UUID.randomUUID();
        for (UUID branch : List.of(visibleBranch, hiddenBranch)) {
            jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, estado) VALUES (?, ?, 'Caseros', 'ACTIVO')",
                    branch, branch.toString().substring(0, 8));
        }
        for (String code : List.of("equipos.ver", "equipos.crear", "equipos.editar", "ordenes.ver")) {
            UUID permission = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'EQUIPOS', 'VER', 'EQUIPO')
                    """, permission, code);
            if (!code.equals("equipos.editar")) {
                jdbc.update("""
                        INSERT INTO dimension_tech.usuario_permisos
                            (id, usuario_id, permiso_id, efecto, sucursal_id, asignado_por, asignado_en)
                        VALUES (?, ?, ?, 'PERMITIR', ?, ?, now())
                        """, UUID.randomUUID(), adminUser, permission, code.equals("ordenes.ver") ? visibleBranch : null,
                        adminUser);
            }
        }
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Samsung', 'ACTIVO', now())", brand);
        var imei = new EquipmentService.CreateEquipment(
                type, brand, null, "Galaxy", "Negro", null, "12345678-123456-7", null);
        var serial = new EquipmentService.CreateEquipment(
                type, brand, null, "Galaxy", "Rojo", null, "SER-123", null);
        var first = equipment.create(adminSession, imei);
        var second = equipment.create(adminSession, serial);

        assertEquals(List.of(first.id()), equipment.list(adminSession, "123456781234567", 50).stream()
                .map(item -> item.id()).toList());
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> equipment.update(adminSession, first.id(), imei)).getStatusCode().value());
        jdbc.update("""
                INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en)
                SELECT ?, ?, id, 'GLOBAL', now() FROM dimension_tech.permisos WHERE codigo = 'equipos.editar'
                """, UUID.randomUUID(), adminRole);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> equipment.update(adminSession, second.id(), imei)).getStatusCode().value());
        assertEquals("SER-123", equipment.get(adminSession, second.id()).serialNumber());
        EquipmentService.CreateEquipment changed = new EquipmentService.CreateEquipment(
                type, brand, null, "Galaxy", "Azul", null, "123456781234567", null);
        assertEquals("Azul", equipment.update(adminSession, first.id(), changed).color());
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> equipment.create(adminSession,
                new EquipmentService.CreateEquipment(type, brand, null, "Galaxy", null, null,
                        "ser-123", null))).getStatusCode().value());

        UUID customer = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.clientes(id, codigo_cliente) VALUES (?, 'CLI-1')", customer);
        jdbc.update("INSERT INTO dimension_tech.estados_orden(id, codigo, nombre) VALUES (?, 'RECIBIDA', 'Recibida')", status);
        for (UUID branch : List.of(visibleBranch, hiddenBranch)) {
            jdbc.update("""
                    INSERT INTO dimension_tech.ordenes(id, numero_orden, sucursal_id, cliente_id,
                        equipo_id, estado_orden_id, fecha_recepcion)
                    VALUES (?, ?, ?, ?, ?, ?, now())
                    """, UUID.randomUUID(), branch.equals(visibleBranch) ? "ORD-VISIBLE" : "ORD-OCULTA", branch,
                    customer, first.id(), status);
        }
        var detail = equipment.detail(adminSession, first.id());
        assertEquals("Azul", detail.equipment().color());
        assertEquals(List.of("ORD-VISIBLE"), detail.orders().stream().map(order -> order.number()).toList());
        assertEquals("Recibida", detail.orders().getFirst().status());
        assertEquals("CLI-1", detail.customers().getFirst().code());
        assertNull(detail.customers().getFirst().name());
    }

    @Test
    void customerCreationAndSearchRequireRolePermissions() throws Exception {
        UUID createPermission = UUID.randomUUID();
        UUID viewPermission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'clientes.crear', 'CLIENTES', 'CREAR', 'CLIENTE')",
                createPermission);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'clientes.ver', 'CLIENTES', 'VER', 'CLIENTE')",
                viewPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, createPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, viewPermission);

        var created = customers.create(adminSession, new ar.com.dimensiontech.gestion.customers.CustomerService.CreateCustomer(
                "Ana", "Pérez", "DNI", "30111222", "AR", "ana@example.test", "1122334455"));
        assertEquals("ACTIVO", created.status());
        assertTrue(created.code().startsWith("CLI-"));
        assertEquals(1, customers.list(adminSession, "Pérez", 20).size());
        assertEquals(created.id(), customers.get(adminSession, created.id()).id());
        String token = auth.login("admin@dimension.test", "AdminInicial-2026").accessToken();
        MockMvcBuilders.standaloneSetup(new ar.com.dimensiontech.gestion.customers.CustomerController(customers, auth)).build()
                .perform(post("/api/v1/customers").header("Authorization", "Bearer " + token)
                        .contentType("application/json").content("""
                                {"firstName":"Ana","lastName":"Duplicada","documentType":"DNI",
                                 "documentNumber":"30111222","documentCountry":"AR"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.message")
                        .value("Ya existe un cliente registrado con ese número de documento"));
    }

    @Test
    void customerRecordRestrictsHistoryAndOnlyUpdatesEditableProfile() {
        UUID knownBranch = UUID.randomUUID();
        UUID hiddenBranch = UUID.randomUUID();
        for (UUID branch : List.of(knownBranch, hiddenBranch)) {
            jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, estado) VALUES (?, ?, ?, 'ACTIVO')",
                    branch, branch.toString().substring(0, 8), "Sucursal de prueba");
        }
        for (String code : List.of("clientes.crear", "clientes.ver", "clientes.editar", "ordenes.ver")) {
            UUID permission = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'CLIENTES', 'VER', 'CLIENTE')
                    """, permission, code);
            if (!code.equals("clientes.editar")) {
                jdbc.update("""
                        INSERT INTO dimension_tech.usuario_permisos(id, usuario_id, permiso_id, efecto, sucursal_id, asignado_por, asignado_en)
                        VALUES (?, ?, ?, 'PERMITIR', ?, ?, now())
                        """, UUID.randomUUID(), adminUser, permission, code.equals("ordenes.ver") ? knownBranch : null, adminUser);
            }
        }
        var customer = customers.create(adminSession, new ar.com.dimensiontech.gestion.customers.CustomerService.CreateCustomer(
                "Ana", "Pérez", "DNI", "30111222", "UY", null, null));
        UUID brand = UUID.randomUUID();
        UUID device = UUID.randomUUID();
        UUID status = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.marcas(id, nombre) VALUES (?, 'Marca demo')", brand);
        jdbc.update("INSERT INTO dimension_tech.equipos(id, marca_id, fabricante_modelo_texto) VALUES (?, ?, 'Modelo demo')",
                device, brand);
        jdbc.update("INSERT INTO dimension_tech.estados_orden(id, codigo, nombre) VALUES (?, 'RECIBIDA', 'Recibida')", status);
        for (UUID branch : List.of(knownBranch, hiddenBranch)) {
            jdbc.update("""
                    INSERT INTO dimension_tech.ordenes(id, numero_orden, sucursal_id, cliente_id, equipo_id,
                        estado_orden_id, fecha_recepcion)
                    VALUES (?, ?, ?, ?, ?, ?, now())
                    """, UUID.randomUUID(), branch.equals(knownBranch) ? "ORD-VISIBLE" : "ORD-OCULTA",
                    branch, customer.id(), device, status);
        }

        var profile = new ar.com.dimensiontech.gestion.customers.CustomerService.UpdateProfile(
                "Ana María", "Pérez", "ana@example.test", "1122334455", "Prefiere correo");
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> customers.updateProfile(adminSession, customer.id(), profile)).getStatusCode().value());
        jdbc.update("""
                INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en)
                SELECT ?, ?, id, 'GLOBAL', now() FROM dimension_tech.permisos WHERE codigo = 'clientes.editar'
                """, UUID.randomUUID(), adminRole);
        customers.updateProfile(adminSession, customer.id(), profile);

        var detail = customers.detail(adminSession, customer.id());
        assertEquals("Ana María", detail.customer().firstName());
        assertEquals("ana@example.test", detail.customer().email());
        assertEquals("1122334455", detail.customer().phone());
        assertEquals("Prefiere correo", detail.notes());
        assertEquals("30111222", detail.customer().documentNumber());
        assertEquals("UY", detail.documentCountry());
        assertEquals(List.of("ORD-VISIBLE"), detail.orders().stream().map(order -> order.number()).toList());
        assertEquals("Marca demo Modelo demo", detail.equipment().getFirst().name());
    }

    @Test
    void accountsRequiringMfaFailClosedUntilSecondFactorExists() {
        jdbc.update("UPDATE dimension_tech.usuarios SET mfa_obligatorio = true WHERE id = ?", adminUser);
        assertThrows(ResponseStatusException.class,
                () -> auth.login("admin@dimension.test", "AdminInicial-2026"));
        Integer attempts = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.intentos_acceso WHERE resultado = 'MFA_REQUERIDO'",
                Integer.class);
        assertEquals(1, attempts);
    }

    @Test
    void rolePermissionsAndExplicitDenialsAreEvaluatedByBranch() {
        UUID globalPermission = UUID.randomUUID();
        UUID branchPermission = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'ordenes.ver', 'ORDENES', 'VER', 'ORDEN')", globalPermission);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'inventario.ver', 'INVENTARIO', 'VER', 'INVENTARIO')", branchPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, globalPermission);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_permisos
                    (id, usuario_id, permiso_id, efecto, asignado_por, asignado_en)
                VALUES (?, ?, ?, 'DENEGAR', ?, now())
                """, UUID.randomUUID(), adminUser, globalPermission, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_permisos
                    (id, usuario_id, permiso_id, efecto, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, 'PERMITIR', ?, ?, now())
                """, UUID.randomUUID(), adminUser, branchPermission, branch, adminUser);

        assertFalse(auth.effectivePermissions(adminSession, null).contains("ordenes.ver"));
        assertFalse(auth.effectivePermissions(adminSession, null).contains("inventario.ver"));
        assertTrue(auth.effectivePermissions(adminSession, branch).contains("inventario.ver"));
    }

    @Test
    void bankAdministrationGuardAllowsOnlyAdministratorRoles() {
        assertDoesNotThrow(() -> auth.requireAdministrator(adminSession));

        UUID operatorRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'CAJERO', true)", operatorRole);
        jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), adminUser, operatorRole, adminUser);

        ResponseStatusException denied = assertThrows(ResponseStatusException.class,
                () -> auth.requireAdministrator(adminSession));
        assertEquals(403, denied.getStatusCode().value());
    }

    @Test
    void nonAdminCannotCreateAccounts() {
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID role = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id) VALUES (?, ?)", employee, person);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'OPERADOR', true)", role);
        AuthService.LoginResult userLogin = auth.login("admin@dimension.test", "AdminInicial-2026");
        AuthService.SessionUser nonAdmin = auth.authenticate(userLogin.accessToken());
        jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", adminUser);
        assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(nonAdmin,
                new AuthService.CreateUserCommand(person, employee, "otro@dimension.test", role, null)));
    }
    @Test
    void supplierInvoicePayablePaymentPartialApplicationAndReversalAreAtomicAndIdempotent() {
        for (String code : List.of("compras.crear", "compras.ver", "compras.aprobar")) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'COMPRAS', 'GESTIONAR', 'COMPRA')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }

        var supplier = suppliers.create(adminSession,
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreateSupplier(
                        adminPerson, null, "SUP-TEST-001", "TRANSFERENCIA", 30, "ARS", "Proveedor de prueba"));
        var invoice = suppliers.createInvoice(adminSession, supplier.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreateInvoice(
                        null, null, "FACTURA", 1, "00001234", java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")),
                        java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).plusDays(30), "ARS",
                        new java.math.BigDecimal("100.00"), new java.math.BigDecimal("21.00"),
                        new java.math.BigDecimal("121.00"), null, "supplier-invoice-001"));
        var invoiceReplay = suppliers.createInvoice(adminSession, supplier.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreateInvoice(
                        null, null, "FACTURA", 1, "00001234", java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")),
                        java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).plusDays(30), "ARS",
                        new java.math.BigDecimal("100.00"), new java.math.BigDecimal("21.00"),
                        new java.math.BigDecimal("121.00"), null, "supplier-invoice-001"));
        assertEquals(invoice.id(), invoiceReplay.id());
        assertThrows(ResponseStatusException.class, () -> suppliers.createInvoice(adminSession, supplier.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreateInvoice(
                        null, null, "FACTURA", 1, "00001234", java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")),
                        java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")).plusDays(30), "ARS",
                        new java.math.BigDecimal("110.00"), new java.math.BigDecimal("11.00"),
                        new java.math.BigDecimal("121.00"), null, "supplier-invoice-001")));
        assertEquals("PENDIENTE", invoice.validationState());
        suppliers.validateInvoice(adminSession, invoice.id());
        assertEquals(new java.math.BigDecimal("121.00"), suppliers.account(adminSession, supplier.id()).get(0).balance());

        var payment = suppliers.requestPayment(adminSession, supplier.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreatePayment(
                        new java.math.BigDecimal("121.00"), "ARS", java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")), "Pago de prueba", "supplier-request-001"));
        var paymentReplay = suppliers.requestPayment(adminSession, supplier.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreatePayment(
                        new java.math.BigDecimal("121.00"), "ARS", java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")), "Pago de prueba", "supplier-request-001"));
        assertEquals(payment.id(), paymentReplay.id());
        assertThrows(ResponseStatusException.class, () -> suppliers.requestPayment(adminSession, supplier.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.CreatePayment(
                        new java.math.BigDecimal("120.00"), "ARS", java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")), "Pago de prueba", "supplier-request-001")));
        suppliers.approvePayment(adminSession, payment.id());
        UUID bank = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_cuentas
                    (id, codigo, nombre, tipo, proveedor, moneda, activa)
                VALUES (?, 'BANK-SUP-TEST', 'Banco de prueba', 'banco', 'manual', 'ARS', true)
                """, bank);
        suppliers.confirmPayment(adminSession, payment.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.ConfirmPayment(
                        bank, "TRANSFER-TEST-001", "supplier-pay-test-001"));

        var first = suppliers.applyPayment(adminSession, payment.id(), invoice.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.ApplyPayment(
                        new java.math.BigDecimal("70.00"), "supplier-alloc-001"));
        var replay = suppliers.applyPayment(adminSession, payment.id(), invoice.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.ApplyPayment(
                        new java.math.BigDecimal("70.00"), "supplier-alloc-001"));
        assertEquals(first.id(), replay.id());
        var second = suppliers.applyPayment(adminSession, payment.id(), invoice.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.ApplyPayment(
                        new java.math.BigDecimal("51.00"), "supplier-alloc-002"));
        assertEquals(new java.math.BigDecimal("0.00"), suppliers.account(adminSession, supplier.id()).get(0).balance());
        assertThrows(ResponseStatusException.class, () -> suppliers.applyPayment(adminSession, payment.id(), invoice.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.ApplyPayment(
                        new java.math.BigDecimal("0.01"), "supplier-alloc-overflow")));

        var reversed = suppliers.reverseAllocation(adminSession, first.id(), "supplier-reversal-001");
        var reversedReplay = suppliers.reverseAllocation(adminSession, first.id(), "supplier-reversal-001");
        assertEquals(reversed.id(), reversedReplay.id());
        assertEquals(new java.math.BigDecimal("70.00"), suppliers.account(adminSession, supplier.id()).get(0).balance());

        suppliers.applyPayment(adminSession, payment.id(), invoice.id(),
                new ar.com.dimensiontech.gestion.suppliers.SupplierService.ApplyPayment(
                        new java.math.BigDecimal("70.00"), "supplier-alloc-003"));
        assertEquals(new java.math.BigDecimal("0.00"), suppliers.account(adminSession, supplier.id()).get(0).balance());
        assertEquals(4, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.pagos_aplicaciones", Integer.class));
    }

    @Test
    void bankToBankTransfersAreIdempotentAndReversibleWithCompensatingLedgerEntries() {
        UUID branch = UUID.randomUUID();
        var source = treasury.createBankAccount(adminSession,
                new ar.com.dimensiontech.gestion.treasury.TreasuryService.CreateBankAccount(
                        branch, "BANK-SOURCE-01", "Banco origen", "ARS", null, null));
        var destination = treasury.createBankAccount(adminSession,
                new ar.com.dimensiontech.gestion.treasury.TreasuryService.CreateBankAccount(
                        branch, "BANK-DEST-01", "Banco destino", "ARS", null, null));
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                     fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, 'saldo_inicial', 'ingreso', 100.00, 'ARS', now(),
                        'APERTURA-TEST', ?, now(), 'bank-opening-test')
                """, UUID.randomUUID(), source.id(), adminUser);

        var command = new ar.com.dimensiontech.gestion.treasury.TreasuryService.BankTransfer(
                source.id(), destination.id(), new java.math.BigDecimal("30.00"),
                "ARS", "TRANSFERENCIA-EXT-01", "bank-transfer-test-001");
        var transfer = treasury.transferBetweenBanks(adminSession, command);
        var replay = treasury.transferBetweenBanks(adminSession, command);
        assertEquals(transfer.id(), replay.id());
        assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(adminSession,
                new ar.com.dimensiontech.gestion.treasury.TreasuryService.BankTransfer(
                        source.id(), destination.id(), new java.math.BigDecimal("31.00"),
                        "ARS", "TRANSFERENCIA-EXT-01", "bank-transfer-test-001")));

        assertEquals(new java.math.BigDecimal("70.00"),
                jdbc.queryForObject("SELECT SUM(CASE WHEN sentido='ingreso' THEN importe ELSE -importe END) FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?",
                        java.math.BigDecimal.class, source.id()));
        assertEquals(new java.math.BigDecimal("30.00"),
                jdbc.queryForObject("SELECT SUM(CASE WHEN sentido='ingreso' THEN importe ELSE -importe END) FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?",
                        java.math.BigDecimal.class, destination.id()));

        var reversal = treasury.reverseBankTransfer(adminSession, transfer.id(), "bank-transfer-reverse-001");
        var reversalReplay = treasury.reverseBankTransfer(adminSession, transfer.id(), "bank-transfer-reverse-001");
        assertEquals(reversal.id(), reversalReplay.id());
        assertEquals(new java.math.BigDecimal("100.00"),
                jdbc.queryForObject("SELECT SUM(CASE WHEN sentido='ingreso' THEN importe ELSE -importe END) FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?",
                        java.math.BigDecimal.class, source.id()));
        assertEquals(new java.math.BigDecimal("0.00"),
                jdbc.queryForObject("SELECT SUM(CASE WHEN sentido='ingreso' THEN importe ELSE -importe END) FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?",
                        java.math.BigDecimal.class, destination.id()));
        assertEquals("REVERSADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.transferencias_tesoreria WHERE id = ?",
                String.class, transfer.id()));
    }

    @Test
    void bankReconciliationMatchesStatementLinesAndClosesOnlyBalancedStatements() {
        UUID branch = UUID.randomUUID();
        var bank = treasury.createBankAccount(adminSession,
                new ar.com.dimensiontech.gestion.treasury.TreasuryService.CreateBankAccount(
                        branch, "BANK-RECON-01", "Banco conciliación", "ARS", null, null));
        UUID openingMovement = UUID.randomUUID();
        UUID expenseMovement = UUID.randomUUID();
        UUID incomeMovement = UUID.randomUUID();
        java.time.LocalDate today = java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"));
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                     fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, 'saldo_inicial', 'ingreso', 100.00, 'ARS', now(),
                        'OPEN-RECON-01', ?, now(), 'recon-opening-01')
                """, openingMovement, bank.id(), adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                     fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, 'transferencia_salida', 'egreso', 30.00, 'ARS', now(),
                        'BANK-OUT-RECON-01', ?, now(), 'recon-out-01')
                """, expenseMovement, bank.id(), adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                     fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, 'transferencia_entrada', 'ingreso', 30.00, 'ARS', now(),
                        'BANK-IN-RECON-01', ?, now(), 'recon-in-01')
                """, incomeMovement, bank.id(), adminUser);

        var command = new ar.com.dimensiontech.gestion.treasury.BankReconciliationService.CreateCommand(
                bank.id(), today, today, "ARS", new java.math.BigDecimal("0.00"),
                new java.math.BigDecimal("100.00"), "EXTRACTO-001", "recon-key-001", null,
                List.of(
                    new ar.com.dimensiontech.gestion.treasury.BankReconciliationService.StatementLine(
                        "OPEN-RECON-01", today, "Saldo inicial", new java.math.BigDecimal("100.00"), "ingreso"),
                    new ar.com.dimensiontech.gestion.treasury.BankReconciliationService.StatementLine(
                        "BANK-OUT-RECON-01", today, "Transferencia salida", new java.math.BigDecimal("30.00"), "egreso"),
                    new ar.com.dimensiontech.gestion.treasury.BankReconciliationService.StatementLine(
                        "BANK-IN-RECON-01", today, "Transferencia entrada", new java.math.BigDecimal("30.00"), "ingreso")));
        var reconciliation = reconciliations.create(adminSession, command);
        var replay = reconciliations.create(adminSession, command);
        assertEquals(reconciliation.id(), replay.id());
        assertEquals(3, reconciliation.matchedCount());
        assertEquals(0, reconciliation.unmatchedCount());
        assertEquals(new java.math.BigDecimal("0.00"), reconciliation.difference());

        var closed = reconciliations.close(adminSession, reconciliation.id());
        assertEquals("CONCILIADA", closed.state());
        assertThrows(ResponseStatusException.class, () -> reconciliations.close(adminSession, reconciliation.id()));
    }

    @Test
    void cashClosureReconcilesEachPaymentMethodSeparately() {
        UUID branch = UUID.randomUUID();
        UUID box = UUID.randomUUID();
        UUID pos = UUID.randomUUID();
        UUID cashMethod = UUID.randomUUID();
        UUID transferMethod = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'CAS', 'Caseros', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("""
                INSERT INTO dimension_tech.cajas
                    (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, 'CAJA-MEDIO', 'Caja por medio', 'ARS', 'ACTIVA', true, now())
                """, box, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.puestos_pos
                    (id, sucursal_id, caja_id, codigo, nombre, activo)
                VALUES (?, ?, ?, 'POS-MEDIO', 'POS por medio', true)
                """, pos, branch, box);
        jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'EFECTIVO', 'Efectivo', null, false, true, true)", cashMethod);
        jdbc.update("INSERT INTO dimension_tech.medios_pago VALUES (?, 'TRANSFERENCIA', 'Transferencia', null, true, false, true)", transferMethod);
        for (String code : List.of("caja.abrir", "caja.movimiento", "caja.cerrar", "caja.ver")) {
            UUID permission = UUID.randomUUID();
            jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, ?, 'CAJA', 'GESTIONAR', 'CAJA')",
                    permission, code);
            jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                    UUID.randomUUID(), adminRole, permission);
        }
        var session = cash.openSession(adminSession,
                new ar.com.dimensiontech.gestion.cash.CashService.OpenSession(
                        box, pos, new java.math.BigDecimal("100.00")));
        cash.createManualMovement(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.ManualMovement(
                        new java.math.BigDecimal("50.00"), "entrada", "Ingreso efectivo", "cash-method-01"));
        UUID cashAccount = jdbc.queryForObject(
                "SELECT id FROM dimension_tech.tesoreria_cuentas WHERE codigo = 'CAJA-CAJA-MEDIO' AND moneda = 'ARS'",
                UUID.class);
        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                     fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, 'COBRO_TRANSFERENCIA', 'ingreso', 200.00, 'ARS',
                        now(), 'TRANSF-MEDIO-01', ?, now(), 'cash-transfer-method-01')
                """, movementId, cashAccount, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.caja_movimientos
                    (id, caja_id, caja_sesion_id, tesoreria_movimiento_id, tipo_movimiento, creado_en, medio_pago_id)
                VALUES (?, ?, ?, ?, 'VENTA_TRANSFERENCIA', now(), ?)
                """, UUID.randomUUID(), box, session.id(), movementId, transferMethod);

        var closed = cash.closeSession(adminSession, session.id(),
                new ar.com.dimensiontech.gestion.cash.CashService.CloseSession(null, null, List.of(
                        new ar.com.dimensiontech.gestion.cash.CashService.PaymentCount(
                                cashMethod, new java.math.BigDecimal("150.00")),
                        new ar.com.dimensiontech.gestion.cash.CashService.PaymentCount(
                                transferMethod, new java.math.BigDecimal("200.00")))));
        assertEquals("CERRADA", closed.state());
        assertEquals(new java.math.BigDecimal("350.00"), closed.theoreticalCash());
        UUID closureId = jdbc.queryForObject(
                "SELECT cierre_id FROM dimension_tech.caja_sesiones WHERE id = ?",
                UUID.class, session.id());
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.caja_cierres_detalles WHERE cierre_id = ?",
                Integer.class, closureId));
        assertEquals(new java.math.BigDecimal("0.00"), jdbc.queryForObject(
                "SELECT SUM(diferencia) FROM dimension_tech.caja_cierres_detalles WHERE cierre_id = ?",
                java.math.BigDecimal.class, closureId));
    }


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(ar.com.dimensiontech.gestion.integrations.mercadopago.PointEnvironment.class)
    void pointPosReservesThenSettlesInventoryCashAndTreasuryAndHandlesCancelAndProviderRejection(ar.com.dimensiontech.gestion.integrations.mercadopago.PointEnvironment environment) throws java.io.IOException {
        boolean production = environment == ar.com.dimensiontech.gestion.integrations.mercadopago.PointEnvironment.PRODUCTION;
        String databaseEnvironment = production ? "produccion" : "prueba";
        String account = production ? "production-account" : "sandbox-account";
        var pointScope = new PointOrderGateway.Scope(environment, account);
        if (production) jdbc.update("""
                INSERT INTO dimension_tech.mercado_pago_instalacion
                    (id, acceso_ref, publica_ref, cuenta_externa_ref, verificada_en, habilitada, ambiente)
                VALUES (1, 'ci-access', 'ci-public', ?, now(), true, 'production')
                """, account);
        UUID branch = UUID.randomUUID();
        UUID box = UUID.randomUUID();
        UUID pos = UUID.randomUUID();
        UUID warehouse = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID pointMethod = UUID.randomUUID();
        UUID treasuryAccount = UUID.randomUUID();
        UUID integrationId = UUID.randomUUID();

        jdbc.update("INSERT INTO dimension_tech.sucursales(id, codigo, nombre, zona_horaria, estado) VALUES (?, 'POINT', 'Caseros Point', 'America/Argentina/Buenos_Aires', 'ACTIVO')", branch);
        jdbc.update("""
                INSERT INTO dimension_tech.cajas
                    (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, 'PRINCIPAL-POINT', 'Caja principal', 'ARS', 'ACTIVA', true, now())
                """, box, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.puestos_pos
                    (id, sucursal_id, caja_id, codigo, nombre, activo)
                VALUES (?, ?, ?, 'POS-POINT', 'POS Point', true)
                """, pos, branch, box);
        jdbc.update("INSERT INTO dimension_tech.depositos VALUES (?, ?, true)", warehouse, branch);
        jdbc.update("""
                INSERT INTO dimension_tech.medios_pago
                    (id, codigo, nombre, proveedor, requiere_confirmacion, afecta_caja_fisica, activo)
                VALUES (?, ?, 'Mercado Pago Point', 'MERCADO_PAGO', true, false, true)
                """, pointMethod, production ? "MERCADO_PAGO_QR" : "MERCADO_PAGO_POINT");
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_cuentas
                    (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                VALUES (?, ?, 'MP-POINT-ARS', 'Cuenta Point', 'billetera', 'MERCADO_PAGO', 'ARS', true)
                """, treasuryAccount, branch);
        jdbc.execute("ALTER TABLE dimension_tech.medios_pago_cuentas ALTER id SET DEFAULT gen_random_uuid(), ALTER activo SET DEFAULT true");
        jdbc.execute("CREATE UNIQUE INDEX routing_active ON dimension_tech.medios_pago_cuentas(medio_pago_id,sucursal_id,moneda) WHERE activo");
        jdbc.execute("ALTER TABLE dimension_tech.auditoria_eventos ALTER id SET DEFAULT gen_random_uuid()");
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
                     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
                     creado_en, actualizado_en)
                VALUES (?, ?, 'CLI-POINT-01', 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now())
                """, customer, person);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, costo_referencia_actual,
                     moneda_costo_referencia, precio_venta_actual, moneda_precio_venta,
                     stock_minimo, estado, creado_en, actualizado_en)
                VALUES (?, 'POINT-001', 'Accesorio Point', ?, 'ACCESORIO', 'UNIDAD', true,
                        false, false, 15000, 'ARS', 40000, 'ARS', 1, 'ACTIVO', now(), now())
                """, product, UUID.randomUUID());
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 5, 0, 0, 5, now(), 0)
                """, UUID.randomUUID(), product, warehouse);
        jdbc.update("""
                INSERT INTO dimension_tech.configuracion_integraciones
                    (id, proveedor, producto, ambiente, cuenta_externa_ref, estado, creada_en)
                VALUES (?, 'MERCADO_PAGO', 'POINT', ?, ?, 'ACTIVA', now())
                """, integrationId, databaseEnvironment, account);
        for (String code : List.of("configuracion.administrar", "caja.abrir", "caja.ver", "ventas.crear", "ventas.ver", "inventario.ver")) {
            UUID permission = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'VENTAS', 'GESTIONAR', 'VENTA')
                    """, permission, code);
            jdbc.update("""
                    INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en)
                    VALUES (?, ?, ?, 'GLOBAL', now())
                    """, UUID.randomUUID(), adminRole, permission);
        }
        String bearer = "Bearer " + auth.login("admin@dimension.test", "AdminInicial-2026").accessToken();
        var invalid = new ManualRequest("PAX_A910__001", "Point Smart", branch, box, pointMethod, UUID.randomUUID());
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> terminalController.register(bearer, invalid)).getStatusCode().value());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.integraciones_terminales", Integer.class));
        var manual = new ManualRequest(
                "PAX_A910__001", "Point Smart", branch, box, pointMethod, treasuryAccount);
        var registered = terminalController.register(bearer, manual);
        assertEquals("MANUAL", registered.state());
        assertEquals("Point Smart", terminalController.assignments(bearer).getFirst().model());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> terminalController.register(bearer, manual)).getStatusCode().value());
        var session = cash.openSession(adminSession,
                new ar.com.dimensiontech.gestion.cash.CashService.OpenSession(
                        box, pos, new java.math.BigDecimal("10000.00")));

        var terminal = cash.catalog(adminSession, branch).pointTerminals().getFirst();
        assertEquals(box, terminal.boxId());
        assertEquals("PAX_A910__001", terminal.terminalId());
        assertEquals(pointMethod, terminal.paymentMethodId());
        java.util.Map<String, PointOrderGateway.CreatePointOrder> providerOrders = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.List<PointOrderGateway.CreatePointOrder> attemptedCreates = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.concurrent.atomic.AtomicInteger createCalls = new java.util.concurrent.atomic.AtomicInteger();
        when(pointGateway.create(any(), org.mockito.ArgumentMatchers.eq(pointScope))).thenAnswer(invocation -> {
            PointOrderGateway.CreatePointOrder command = invocation.getArgument(0);
            assertEquals("PAX_A910__001", command.terminalId());
            attemptedCreates.add(command);
            int number = createCalls.incrementAndGet();
            if (number == 4) {
                providerOrders.put("ORD-POINT-5", command);
                throw new org.springframework.web.client.ResourceAccessException("timeout de prueba");
            }
            if (number == 3) {
                throw org.springframework.web.client.HttpClientErrorException.create(
                        org.springframework.http.HttpStatus.BAD_REQUEST, "Bad Request",
                        org.springframework.http.HttpHeaders.EMPTY, """
                        {"errors":[{"code":"invalid_device_id","message":"Terminal desconectada",
                          "details":["device_id inválido","Bearer TEST-no-mostrar"]}],"access_token":"privado"}
                        """.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                        java.nio.charset.StandardCharsets.UTF_8);
            }
            String orderId = number == 5 ? "ORD-POINT-5" : "ORD-POINT-" + number;
            providerOrders.put(orderId, command);
            return new PointOrderGateway.PointOrder(orderId, "created", "created",
                    command.externalReference(), command.amount(), command.currency(),
                    command.terminalId(), "created");
        });
        when(pointGateway.get(any(), org.mockito.ArgumentMatchers.eq(pointScope))).thenAnswer(invocation -> {
            String orderId = invocation.getArgument(0);
            PointOrderGateway.CreatePointOrder command = providerOrders.get(orderId);
            boolean accredited = "ORD-POINT-1".equals(orderId) || "ORD-POINT-5".equals(orderId);
            String state = accredited ? "processed"
                    : "ORD-POINT-2".equals(orderId) ? "at_terminal" : "created";
            String detail = accredited ? "accredited"
                    : "ORD-POINT-2".equals(orderId) ? "waiting_for_card" : "created";
            return new PointOrderGateway.PointOrder(orderId, state, detail,
                    command.externalReference(), command.amount(), command.currency(),
                    command.terminalId(), state);
        });
        when(pointGateway.cancel(any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), org.mockito.ArgumentMatchers.eq(pointScope)))
                .thenAnswer(invocation -> {
                    String orderId = invocation.getArgument(0);
                    PointOrderGateway.CreatePointOrder command = providerOrders.get(orderId);
                    return new PointOrderGateway.PointOrder(orderId, "canceled", "canceled",
                            command.externalReference(), command.amount(), command.currency(),
                            command.terminalId(), "canceled");
                });

        if (production) loadSalesFloor(product, warehouse);
        var firstCommand = new PointPosService.StartCommand(session.id(), warehouse, customer,
                pointMethod, new java.math.BigDecimal("80000.00"), "point-sale-key-001",
                List.of(new PointPosService.LineInput(product, new java.math.BigDecimal("2.0000"))), terminal.terminalId());
        var staleTerminal = new PointPosService.StartCommand(session.id(), warehouse, customer, pointMethod,
                firstCommand.expectedAmount(), "point-sale-stale-001", firstCommand.lines(), "OTHER");
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> pointPos.start(adminSession, staleTerminal)).getStatusCode().value());
        if (production) {
            String changeStock = """
                    UPDATE dimension_tech.inventario_ubicacion_existencias SET cantidad_fisica = ?, cantidad_disponible = ?
                     WHERE ubicacion_id IN (SELECT id FROM dimension_tech.inventario_ubicaciones WHERE producto_id = ?)
                    """;
            jdbc.update(changeStock, 1, 1, product);
            var shortage = assertThrows(ResponseStatusException.class, () -> pointPos.start(adminSession, firstCommand));
            assertEquals(409, shortage.getStatusCode().value());
            assertTrue(shortage.getReason().contains("ubicación"));
            jdbc.update(changeStock, 5, 5, product);
            assertSalesFloor(product, 5, 0, 4);
        }
        var pending = pointPos.start(adminSession, firstCommand);
        if (production) assertSalesFloor(product, 5, 2, 2);
        var edit = new ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalController.EditManualRequest(
                "NEWLAND_N950__NCD300235653");
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> terminalController.editManual(bearer, registered.id(), edit)).getStatusCode().value());
        assertEquals("PENDIENTE_CONFIRMACION", pending.state());
        assertEquals(databaseEnvironment, jdbc.queryForObject("""
                SELECT op.ambiente FROM dimension_tech.operaciones_pago op
                JOIN dimension_tech.terminal_operaciones t ON t.id = op.terminal_operacion_id
                WHERE op.id = ? AND op.ambiente = t.ambiente
                """, String.class, pending.operationId()));
        assertEquals(pending.operationId(), pointPos.statusBySaleNumber(adminSession, branch,
                pending.externalReference()).operationId());
        assertEquals(new java.math.BigDecimal("3.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        assertEquals(new java.math.BigDecimal("5.0000"), jdbc.queryForObject("""
                SELECT cantidad_fisica FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ?
                """, java.math.BigDecimal.class, product, warehouse));
        assertEquals(new java.math.BigDecimal("2.0000"), jdbc.queryForObject("""
                SELECT cantidad_reservada FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ?
                """, java.math.BigDecimal.class, product, warehouse));

        pointReconciliation.reconcile();
        var confirmed = pointPos.start(adminSession, firstCommand);
        assertEquals("CONFIRMADA", confirmed.state());
        if (production) assertSalesFloor(product, 3, 0, 2);
        assertEquals(pending.saleId(), confirmed.saleId());
        assertEquals(pending.operationId(), confirmed.operationId());
        assertEquals("CONFIRMADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.ventas WHERE id = ?", String.class, pending.saleId()));
        assertEquals("CONFIRMADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.operaciones_pago WHERE id = ?", String.class, pending.operationId()));
        assertEquals(new java.math.BigDecimal("3.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        assertEquals(new java.math.BigDecimal("3.0000"), jdbc.queryForObject("""
                SELECT cantidad_fisica FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ?
                """, java.math.BigDecimal.class, product, warehouse));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_movimientos
                 WHERE tipo_movimiento = 'venta' AND referencia = ?
                """, Integer.class, confirmed.externalReference()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.pagos_aplicaciones WHERE operacion_pago_id = ?",
                Integer.class, confirmed.operationId()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos WHERE operacion_pago_id = ?",
                Integer.class, confirmed.operationId()));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.caja_movimientos
                 WHERE tesoreria_movimiento_id IN (
                    SELECT id FROM dimension_tech.tesoreria_movimientos WHERE operacion_pago_id = ?
                 )
                """, Integer.class, confirmed.operationId()));
        assertEquals(new java.math.BigDecimal("80000.00"), jdbc.queryForObject("""
                SELECT SUM(importe) FROM dimension_tech.tesoreria_movimientos WHERE operacion_pago_id = ?
                """, java.math.BigDecimal.class, confirmed.operationId()));
        assertThrows(ResponseStatusException.class, () -> pointPos.start(adminSession,
                new PointPosService.StartCommand(session.id(), warehouse, customer, pointMethod,
                        new java.math.BigDecimal("80000.00"), "point-sale-key-001",
                        List.of(new PointPosService.LineInput(product, java.math.BigDecimal.ONE)))));
        verify(pointGateway, times(1)).create(any(), any());

        var secondCommand = new PointPosService.StartCommand(session.id(), warehouse, customer,
                pointMethod, new java.math.BigDecimal("40000.00"), "point-sale-key-002",
                List.of(new PointPosService.LineInput(product, java.math.BigDecimal.ONE)));
        var secondPending = pointPos.start(adminSession, secondCommand);
        assertEquals("PENDIENTE_CONFIRMACION", secondPending.state());
        assertEquals(new java.math.BigDecimal("2.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        var cancelled = pointPos.cancel(adminSession, secondPending.operationId(),
                new PointPosService.CancelCommand("point-cancel-key-002", "El cliente desistió antes de pagar"));
        assertEquals("CANCELADA", cancelled.state());
        assertEquals("ANULADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.ventas WHERE id = ?", String.class, secondPending.saleId()));
        assertEquals("CANCELADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.operaciones_pago WHERE id = ?", String.class, secondPending.operationId()));
        assertEquals(new java.math.BigDecimal("3.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        var cancelReplay = pointPos.cancel(adminSession, secondPending.operationId(),
                new PointPosService.CancelCommand("point-cancel-key-002", "El cliente desistió antes de pagar"));
        assertEquals("CANCELADA", cancelReplay.state());
        if (production) assertSalesFloor(product, 3, 0, 2);
        verify(pointGateway, times(1)).cancel(
                org.mockito.ArgumentMatchers.eq("ORD-POINT-2"), any(), org.mockito.ArgumentMatchers.eq(true), org.mockito.ArgumentMatchers.eq(pointScope));

        var rejected = pointPos.start(adminSession, new PointPosService.StartCommand(
                session.id(), warehouse, customer, pointMethod, new java.math.BigDecimal("40000.00"), "point-sale-key-003",
                List.of(new PointPosService.LineInput(product, java.math.BigDecimal.ONE))));
        assertEquals("RECHAZADA", rejected.state());
        if (production) assertSalesFloor(product, 3, 0, 2);
        assertEquals("Mercado Pago · HTTP 400 · invalid_device_id · Terminal desconectada · device_id inválido", rejected.diagnostic());
        assertEquals(rejected.diagnostic(), pointPos.status(adminSession, rejected.operationId()).diagnostic());
        var edited = terminalController.editManual(bearer, registered.id(), edit);
        assertEquals(box, edited.boxId());
        assertEquals(edit.terminalId(), cash.catalog(adminSession, branch).pointTerminals().getFirst().terminalId());
        assertEquals("PAX_A910__001", attemptedCreates.getFirst().terminalId());
        terminalController.editManual(bearer, registered.id(),
                new ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalController.EditManualRequest(registered.terminalId()));
        assertEquals("RECHAZADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.operaciones_pago WHERE id = ?", String.class, rejected.operationId()));
        assertEquals("ANULADA", jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.ventas WHERE id = ?", String.class, rejected.saleId()));
        assertEquals(new java.math.BigDecimal("3.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos", Integer.class));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.caja_movimientos", Integer.class));

        var timeoutCommand = new PointPosService.StartCommand(session.id(), warehouse, customer,
                pointMethod, new java.math.BigDecimal("40000.00"), "point-sale-key-004",
                List.of(new PointPosService.LineInput(product, java.math.BigDecimal.ONE)));
        var uncertain = pointPos.start(adminSession, timeoutCommand);
        assertEquals("RESULTADO_INCIERTO", uncertain.state());
        if (production) assertSalesFloor(product, 3, 1, 1);
        assertEquals(new java.math.BigDecimal("2.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        var retry = pointPos.start(adminSession, timeoutCommand);
        assertEquals("PENDIENTE_CONFIRMACION", retry.state());
        assertEquals(uncertain.saleId(), retry.saleId());
        assertEquals(uncertain.operationId(), retry.operationId());
        assertEquals(attemptedCreates.get(3).idempotencyKey(), attemptedCreates.get(4).idempotencyKey());
        var timeoutReplay = pointPos.start(adminSession, timeoutCommand);
        assertEquals("CONFIRMADA", timeoutReplay.state());
        if (production) assertSalesFloor(product, 2, 0, 1);
        assertEquals(new java.math.BigDecimal("2.0000"),
                jdbc.queryForObject("""
                        SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                         WHERE producto_id = ? AND deposito_id = ?
                        """, java.math.BigDecimal.class, product, warehouse));
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.tesoreria_movimientos", Integer.class));
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.caja_movimientos", Integer.class));
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.inventario_movimientos WHERE tipo_movimiento = 'venta'",
                Integer.class));

        // CSV settlement import has its own Sandbox-only workflow.
        if (production) return;

        jdbc.execute("""
                CREATE TABLE dimension_tech.mercadopago_reportes_liquidacion (
                    id UUID PRIMARY KEY, cuenta_proveedor_ref VARCHAR(128), ambiente VARCHAR(12),
                    referencia_reporte VARCHAR(160), nombre_archivo VARCHAR(240), moneda CHAR(3),
                    fecha_desde TIMESTAMPTZ, fecha_hasta TIMESTAMPTZ, hash_archivo CHAR(64),
                    cantidad_lineas INTEGER, cantidad_conciliadas INTEGER, cantidad_observadas INTEGER,
                    estado VARCHAR(20), creado_por UUID, creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.mercadopago_liquidacion_detalles (
                    id UUID PRIMARY KEY, reporte_id UUID, numero_linea INTEGER, source_id VARCHAR(100),
                    order_mp VARCHAR(128), referencia_externa VARCHAR(255), tipo_registro VARCHAR(30),
                    descripcion VARCHAR(80), fecha_liquidacion TIMESTAMPTZ, moneda CHAR(3),
                    importe_bruto NUMERIC(18,2), comision_mp NUMERIC(18,2),
                    comision_financiacion NUMERIC(18,2), comision_envio NUMERIC(18,2),
                    impuestos NUMERIC(18,2), impuesto_telecomunicaciones NUMERIC(18,2),
                    neto_acreditado NUMERIC(18,2), neto_debitado NUMERIC(18,2),
                    detalle_impuesto VARCHAR(50), operacion_pago_id UUID,
                    movimiento_comision_id UUID, movimiento_impuesto_id UUID, movimiento_envio_id UUID,
                    estado_conciliacion VARCHAR(24), observacion_saneada VARCHAR(240), creado_en TIMESTAMPTZ
                )
                """);
        String settlementCsv = """
                DATE;SOURCE_ID;ORDER_MP;EXTERNAL_REFERENCE;RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;MP_FEE_AMOUNT;FINANCING_FEE_AMOUNT;SHIPPING_FEE_AMOUNT;TAXES_AMOUNT;TAX_AMOUNT_TELCO;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT;TAX_DETAIL
                2026-11-18T10:00:00.000-03:00;PAY-POINT-1;ORD-POINT-1;%s;release;payment;ARS;80000.00;-2400.00;0;0;-400.00;0;77200.00;0;Buenos Aires
                2026-11-18T10:01:00.000-03:00;PAY-POINT-5;ORD-POINT-5;%s;release;payment;ARS;1.00;0;0;0;0;0;1.00;0;
                """.formatted(confirmed.externalReference(), timeoutReplay.externalReference());
        var settlementImport = pointSettlementReconciliation.importCsv(adminSession,
                new ar.com.dimensiontech.gestion.integrations.mercadopago.PointSettlementReconciliationService.ImportCommand(
                        "SANDBOX-SETTLEMENT-001", "settlement-sandbox.csv", "ARS",
                        java.time.Instant.parse("2026-11-18T00:00:00Z"),
                        java.time.Instant.parse("2026-11-19T00:00:00Z"), settlementCsv));
        assertEquals(2, settlementImport.totalLines());
        assertEquals(1, settlementImport.matchedLines());
        assertEquals(1, settlementImport.observedLines());
        assertEquals("CON_DIFERENCIAS", settlementImport.state());
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                 WHERE operacion_pago_id = ? AND tipo_movimiento = 'comision_proveedor'
                   AND importe = 2400.00 AND sentido = 'egreso'
                """, Integer.class, confirmed.operationId()));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                 WHERE operacion_pago_id = ? AND tipo_movimiento = 'retencion_impuesto'
                   AND importe = 400.00 AND sentido = 'egreso'
                """, Integer.class, confirmed.operationId()));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                 WHERE reporte_id = ? AND estado_conciliacion = 'DIFERENCIA'
                """, Integer.class, settlementImport.reportId()));
        var settlementReplay = pointSettlementReconciliation.importCsv(adminSession,
                new ar.com.dimensiontech.gestion.integrations.mercadopago.PointSettlementReconciliationService.ImportCommand(
                        "SANDBOX-SETTLEMENT-001", "settlement-sandbox.csv", "ARS",
                        java.time.Instant.parse("2026-11-18T00:00:00Z"),
                        java.time.Instant.parse("2026-11-19T00:00:00Z"), settlementCsv));
        assertTrue(settlementReplay.replayed());
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                 WHERE operacion_pago_id = ? AND tipo_movimiento = 'comision_proveedor'
                """, Integer.class, confirmed.operationId()));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                 WHERE operacion_pago_id = ? AND tipo_movimiento = 'retencion_impuesto'
                """, Integer.class, confirmed.operationId()));
    }


}

-- DIMENSION TECH — catálogos iniciales para la primera instalación
-- No crea usuarios ni credenciales. El primer administrador se crea mediante el
-- procedimiento de puesta en marcha protegido y de un solo uso.
BEGIN;

INSERT INTO dimension_tech.areas (id, nombre, activa)
VALUES
  (gen_random_uuid(), 'Recepción', true),
  (gen_random_uuid(), 'Taller técnico', true),
  (gen_random_uuid(), 'Inventario y compras', true),
  (gen_random_uuid(), 'Caja y ventas', true),
  (gen_random_uuid(), 'Tesorería', true),
  (gen_random_uuid(), 'Administración', true)
ON CONFLICT (nombre) DO UPDATE SET activa = true;

INSERT INTO dimension_tech.roles (id, codigo, nombre, descripcion, nivel, activo)
VALUES
  (gen_random_uuid(), 'ADMIN_PRINCIPAL', 'Administrador principal', 'Acceso administrativo integral y entre sucursales.', 100, true),
  (gen_random_uuid(), 'ADMIN_SECUNDARIO', 'Administrador secundario', 'Acceso administrativo integral y entre sucursales.', 90, true),
  (gen_random_uuid(), 'RECEPCION', 'Recepción', 'Atención al cliente, alta y consulta de órdenes y presupuestos.', 30, true),
  (gen_random_uuid(), 'TALLER_TECNICO', 'Taller técnico', 'Trabajo técnico, intervenciones, repuestos y controles de calidad.', 30, true),
  (gen_random_uuid(), 'INVENTARIO_COMPRAS', 'Inventario y compras', 'Gestión de existencias, compras, recepciones y devoluciones.', 30, true),
  (gen_random_uuid(), 'CAJA_VENTAS', 'Caja y ventas', 'Operación de caja y ventas.', 30, true),
  (gen_random_uuid(), 'TESORERIA', 'Tesorería', 'Perfil reservado; las operaciones bancarias continúan limitadas a administradores.', 30, true)
ON CONFLICT (codigo) DO UPDATE
   SET nombre = EXCLUDED.nombre,
       descripcion = EXCLUDED.descripcion,
       nivel = EXCLUDED.nivel,
       activo = true;

INSERT INTO dimension_tech.puestos (id, area_id, nombre, descripcion, activo)
SELECT gen_random_uuid(), a.id, v.nombre, v.descripcion, true
  FROM (VALUES
    ('Recepción', 'Recepción', 'Atención inicial, clientes y órdenes'),
    ('Taller técnico', 'Técnico de taller', 'Diagnóstico, intervenciones y calidad'),
    ('Inventario y compras', 'Responsable de inventario y compras', 'Existencias, compras y recepciones'),
    ('Caja y ventas', 'Caja y ventas', 'Cobros y ventas'),
    ('Tesorería', 'Tesorería', 'Puesto administrativo reservado')
  ) AS v(area_nombre, nombre, descripcion)
  JOIN dimension_tech.areas a ON a.nombre = v.area_nombre
 WHERE NOT EXISTS (
   SELECT 1 FROM dimension_tech.puestos p
    WHERE p.area_id = a.id AND upper(p.nombre) = upper(v.nombre)
 );

CREATE TABLE IF NOT EXISTS dimension_tech.installation_bootstrap (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    completed_at TIMESTAMPTZ NOT NULL,
    administrator_user_id UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    organization_id UUID NOT NULL REFERENCES dimension_tech.organizaciones(id) ON DELETE RESTRICT
);

INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso, descripcion)
VALUES
  (gen_random_uuid(), 'caja.abrir', 'caja', 'abrir', 'sesion', 'Abrir una sesión de caja'),
  (gen_random_uuid(), 'caja.cerrar', 'caja', 'cerrar', 'sesion', 'Cerrar una sesión de caja'),
  (gen_random_uuid(), 'caja.movimiento', 'caja', 'registrar', 'movimiento', 'Registrar movimientos de caja'),
  (gen_random_uuid(), 'caja.ver', 'caja', 'ver', 'sesion', 'Consultar caja y sus movimientos'),
  (gen_random_uuid(), 'calidad.crear', 'calidad', 'crear', 'control', 'Crear controles de calidad'),
  (gen_random_uuid(), 'calidad.excepcion', 'calidad', 'aprobar', 'excepcion', 'Aprobar excepciones de calidad'),
  (gen_random_uuid(), 'calidad.finalizar', 'calidad', 'finalizar', 'control', 'Finalizar controles de calidad'),
  (gen_random_uuid(), 'calidad.registrar', 'calidad', 'registrar', 'resultado', 'Registrar pruebas de calidad'),
  (gen_random_uuid(), 'calidad.ver', 'calidad', 'ver', 'control', 'Consultar controles de calidad'),
  (gen_random_uuid(), 'clientes.crear', 'clientes', 'crear', 'cliente', 'Crear clientes'),
  (gen_random_uuid(), 'clientes.editar', 'clientes', 'editar', 'cliente', 'Editar clientes'),
  (gen_random_uuid(), 'clientes.ver', 'clientes', 'ver', 'cliente', 'Consultar clientes'),
  (gen_random_uuid(), 'compras.aprobar', 'compras', 'aprobar', 'compra', 'Aprobar compras y devoluciones'),
  (gen_random_uuid(), 'compras.crear', 'compras', 'crear', 'compra', 'Crear compras y registrar facturas'),
  (gen_random_uuid(), 'compras.recibir', 'compras', 'recibir', 'compra', 'Recibir mercadería'),
  (gen_random_uuid(), 'compras.ver', 'compras', 'ver', 'compra', 'Consultar compras y proveedores'),
  (gen_random_uuid(), 'intervenciones.asignar', 'intervenciones', 'asignar', 'intervencion', 'Asignar personal a intervenciones'),
  (gen_random_uuid(), 'intervenciones.crear', 'intervenciones', 'crear', 'intervencion', 'Crear intervenciones técnicas'),
  (gen_random_uuid(), 'intervenciones.trabajar', 'intervenciones', 'trabajar', 'intervencion', 'Registrar trabajo técnico'),
  (gen_random_uuid(), 'intervenciones.ver', 'intervenciones', 'ver', 'intervencion', 'Consultar intervenciones'),
  (gen_random_uuid(), 'inventario.ajustar', 'inventario', 'ajustar', 'existencia', 'Registrar ajustes de inventario'),
  (gen_random_uuid(), 'inventario.consumir', 'inventario', 'consumir', 'repuesto', 'Registrar consumo de repuestos'),
  (gen_random_uuid(), 'inventario.liberar', 'inventario', 'liberar', 'reserva', 'Liberar reservas de inventario'),
  (gen_random_uuid(), 'inventario.reservar', 'inventario', 'reservar', 'repuesto', 'Reservar repuestos'),
  (gen_random_uuid(), 'inventario.ver', 'inventario', 'ver', 'existencia', 'Consultar inventario'),
  (gen_random_uuid(), 'ordenes.cambiar_estado', 'ordenes', 'cambiar_estado', 'orden', 'Cambiar estado de órdenes'),
  (gen_random_uuid(), 'ordenes.crear', 'ordenes', 'crear', 'orden', 'Crear órdenes de reparación'),
  (gen_random_uuid(), 'ordenes.ver', 'ordenes', 'ver', 'orden', 'Consultar órdenes'),
  (gen_random_uuid(), 'presupuestos.autorizar', 'presupuestos', 'autorizar', 'presupuesto', 'Autorizar presupuestos'),
  (gen_random_uuid(), 'presupuestos.crear', 'presupuestos', 'crear', 'presupuesto', 'Crear presupuestos'),
  (gen_random_uuid(), 'presupuestos.ver', 'presupuestos', 'ver', 'presupuesto', 'Consultar presupuestos'),
  (gen_random_uuid(), 'ventas.crear', 'ventas', 'crear', 'venta', 'Crear ventas'),
  (gen_random_uuid(), 'ventas.ver', 'ventas', 'ver', 'venta', 'Consultar ventas')
ON CONFLICT (codigo) DO UPDATE
   SET modulo = EXCLUDED.modulo,
       accion = EXCLUDED.accion,
       recurso = EXCLUDED.recurso,
       descripcion = EXCLUDED.descripcion;

-- Los perfiles administrativos reciben todos los permisos y alcance global.
INSERT INTO dimension_tech.rol_permisos (id, rol_id, permiso_id, alcance, creado_en)
SELECT gen_random_uuid(), r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r
 CROSS JOIN dimension_tech.permisos p
 WHERE r.codigo IN ('ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO')
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

-- Recepción: clientes, órdenes y presupuestos; no autoriza presupuestos.
INSERT INTO dimension_tech.rol_permisos (id, rol_id, permiso_id, alcance, creado_en)
SELECT gen_random_uuid(), r.id, p.id, 'SUCURSAL', now()
  FROM dimension_tech.roles r
  JOIN dimension_tech.permisos p ON p.codigo IN
    ('clientes.crear','clientes.editar','clientes.ver','ordenes.crear','ordenes.ver','presupuestos.crear','presupuestos.ver','presupuestos.autorizar')
 WHERE r.codigo = 'RECEPCION'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

-- Taller: órdenes, intervenciones, repuestos y controles de calidad.
INSERT INTO dimension_tech.rol_permisos (id, rol_id, permiso_id, alcance, creado_en)
SELECT gen_random_uuid(), r.id, p.id, 'SUCURSAL', now()
  FROM dimension_tech.roles r
  JOIN dimension_tech.permisos p ON p.codigo IN
    ('ordenes.ver','ordenes.cambiar_estado','intervenciones.asignar','intervenciones.crear',
     'intervenciones.trabajar','intervenciones.ver','inventario.ver','inventario.reservar',
     'inventario.consumir','inventario.liberar','calidad.crear','calidad.registrar',
     'calidad.finalizar','calidad.ver')
 WHERE r.codigo = 'TALLER_TECNICO'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

-- Inventario y compras: existencias, compras, recepción y aprobación de compras.
INSERT INTO dimension_tech.rol_permisos (id, rol_id, permiso_id, alcance, creado_en)
SELECT gen_random_uuid(), r.id, p.id, 'SUCURSAL', now()
  FROM dimension_tech.roles r
  JOIN dimension_tech.permisos p ON p.codigo IN
    ('inventario.ajustar','inventario.consumir','inventario.liberar','inventario.reservar',
     'inventario.ver','compras.aprobar','compras.crear','compras.recibir','compras.ver')
 WHERE r.codigo = 'INVENTARIO_COMPRAS'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

-- Caja y ventas: operaciones comerciales; no incluye tesorería bancaria.
INSERT INTO dimension_tech.rol_permisos (id, rol_id, permiso_id, alcance, creado_en)
SELECT gen_random_uuid(), r.id, p.id, 'SUCURSAL', now()
  FROM dimension_tech.roles r
  JOIN dimension_tech.permisos p ON p.codigo IN
    ('caja.abrir','caja.cerrar','caja.movimiento','caja.ver','ventas.crear',
     'ventas.ver','clientes.ver','ordenes.ver','presupuestos.ver')
 WHERE r.codigo = 'CAJA_VENTAS'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

COMMIT;

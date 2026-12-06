-- DIMENSION TECH — verificación del catálogo inicial para una instalación nueva
BEGIN;

DO $$
DECLARE
  v_areas INTEGER;
  v_roles INTEGER;
  v_permissions INTEGER;
  v_admin_permissions INTEGER;
  v_secondary_permissions INTEGER;
  v_treasury_permissions INTEGER;
  v_positions INTEGER;
BEGIN
  IF to_regclass('dimension_tech.installation_bootstrap') IS NULL THEN
    RAISE EXCEPTION 'Falta el registro permanente que bloquea la repetición del alta inicial.';
  END IF;

  SELECT count(*) INTO v_areas
    FROM dimension_tech.areas
   WHERE activa = true
     AND nombre IN ('Recepción','Taller técnico','Inventario y compras',
                    'Caja y ventas','Tesorería','Administración');
  IF v_areas <> 6 THEN
    RAISE EXCEPTION 'El catálogo inicial debe contener las seis áreas operativas y administrativas; encontradas: %', v_areas;
  END IF;

  SELECT count(*) INTO v_roles
    FROM dimension_tech.roles
   WHERE activo = true
     AND codigo IN ('ADMIN_PRINCIPAL','ADMIN_SECUNDARIO','RECEPCION',
                    'TALLER_TECNICO','INVENTARIO_COMPRAS','CAJA_VENTAS','TESORERIA');
  IF v_roles <> 7 THEN
    RAISE EXCEPTION 'Faltan perfiles iniciales; encontrados: %', v_roles;
  END IF;

  SELECT count(*) INTO v_permissions FROM dimension_tech.permisos;
  IF v_permissions < 33 THEN
    RAISE EXCEPTION 'Catálogo de permisos incompleto: %', v_permissions;
  END IF;

  SELECT count(*) INTO v_admin_permissions
    FROM dimension_tech.rol_permisos rp
    JOIN dimension_tech.roles r ON r.id = rp.rol_id
   WHERE r.codigo = 'ADMIN_PRINCIPAL' AND rp.alcance = 'GLOBAL';
  SELECT count(*) INTO v_secondary_permissions
    FROM dimension_tech.rol_permisos rp
    JOIN dimension_tech.roles r ON r.id = rp.rol_id
   WHERE r.codigo = 'ADMIN_SECUNDARIO' AND rp.alcance = 'GLOBAL';
  IF v_admin_permissions <> v_permissions OR v_secondary_permissions <> v_permissions THEN
    RAISE EXCEPTION 'Los dos perfiles administrativos deben tener el catálogo completo y alcance global.';
  END IF;

  SELECT count(*) INTO v_treasury_permissions
    FROM dimension_tech.rol_permisos rp
    JOIN dimension_tech.roles r ON r.id = rp.rol_id
   WHERE r.codigo = 'TESORERIA';
  IF v_treasury_permissions <> 0 THEN
    RAISE EXCEPTION 'El perfil operativo de Tesorería no debe recibir permisos bancarios ni financieros.';
  END IF;

  SELECT count(*) INTO v_positions
    FROM dimension_tech.puestos p
    JOIN dimension_tech.areas a ON a.id = p.area_id
   WHERE p.activo = true AND (
      (a.nombre = 'Recepción' AND p.nombre = 'Recepción')
      OR (a.nombre = 'Taller técnico' AND p.nombre = 'Técnico de taller')
      OR (a.nombre = 'Inventario y compras' AND p.nombre = 'Responsable de inventario y compras')
      OR (a.nombre = 'Caja y ventas' AND p.nombre = 'Caja y ventas')
      OR (a.nombre = 'Tesorería' AND p.nombre = 'Tesorería')
   );
  IF v_positions <> 5 THEN
    RAISE EXCEPTION 'Faltan puestos iniciales: %', v_positions;
  END IF;
END $$;

ROLLBACK;

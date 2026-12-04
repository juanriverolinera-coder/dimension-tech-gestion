-- Historical employee fixture: intentionally reflects the pre-0049..0055 model.
BEGIN;

INSERT INTO dimension_tech.organizaciones
  (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
VALUES
  ('10000000-0000-4000-8000-000000000001', 'Legacy migration test', 'empresa', 'AR', 'activa', now(), now());

INSERT INTO dimension_tech.sucursales
  (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
VALUES
  ('10000000-0000-4000-8000-000000000002',
   '10000000-0000-4000-8000-000000000001',
   'LEGACY-01', 'Sucursal histórica', 'sucursal', 'AR',
   'America/Argentina/Buenos_Aires', 'activa', now(), now());

INSERT INTO dimension_tech.personas
  (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
   estado, creado_en, actualizado_en)
VALUES
  ('10000000-0000-4000-8000-000000000003',
   'Empleado', 'Histórico', 'OTRO', 'LEGACY-EMP-001', 'AR',
   'activo', now(), now());

INSERT INTO dimension_tech.empleados
  (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
VALUES
  ('10000000-0000-4000-8000-000000000004',
   '10000000-0000-4000-8000-000000000003',
   'LEGACY-001', current_date, 'ACTIVO', now());

INSERT INTO dimension_tech.usuarios
  (id, persona_id, empleado_id, email_login, hash_credencial, estado,
   mfa_obligatorio, credencial_actualizada_en, creado_en)
VALUES
  ('10000000-0000-4000-8000-000000000005',
   '10000000-0000-4000-8000-000000000003',
   '10000000-0000-4000-8000-000000000004',
   'legacy-migration@example.invalid', 'not-a-real-credential',
   'ACTIVO', false, now(), now());

INSERT INTO dimension_tech.roles
  (id, codigo, nombre, nivel, activo)
VALUES
  ('10000000-0000-4000-8000-000000000006',
   'LEGACY_TECNICO', 'Técnico histórico', 1, true);

INSERT INTO dimension_tech.areas (id, nombre, activa)
VALUES ('10000000-0000-4000-8000-000000000007', 'Taller', true);

INSERT INTO dimension_tech.puestos (id, area_id, nombre, descripcion, activo)
VALUES
  ('10000000-0000-4000-8000-000000000008',
   '10000000-0000-4000-8000-000000000007',
   'Técnico de reparación', 'Puesto histórico para backfill', true);

-- Legacy schema: no es_puesto or puesto_id columns yet.
INSERT INTO dimension_tech.usuario_roles
  (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
VALUES
  ('10000000-0000-4000-8000-000000000009',
   '10000000-0000-4000-8000-000000000005',
   '10000000-0000-4000-8000-000000000006',
   '10000000-0000-4000-8000-000000000002',
   '10000000-0000-4000-8000-000000000005', now());

INSERT INTO dimension_tech.asignaciones_laborales
  (id, empleado_id, sucursal_id, area_id, puesto_id, vigente_desde)
VALUES
  ('10000000-0000-4000-8000-000000000010',
   '10000000-0000-4000-8000-000000000004',
   '10000000-0000-4000-8000-000000000002',
   '10000000-0000-4000-8000-000000000007',
   '10000000-0000-4000-8000-000000000008',
   (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date);

COMMIT;

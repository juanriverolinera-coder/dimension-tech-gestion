BEGIN;

ALTER TABLE dimension_tech.company_branding
    ADD COLUMN legal_name VARCHAR(150),
    ADD COLUMN company_cuit CHAR(11) CHECK (company_cuit ~ '^[0-9]{11}$');

INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
VALUES ('configuracion.administrar', 'configuracion', 'administrar', 'configuracion',
        'Administrar identidad, datos comerciales y distribución Android')
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
SELECT r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r CROSS JOIN dimension_tech.permisos p
 WHERE r.codigo IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO', 'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
   AND p.codigo = 'configuracion.administrar'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

CREATE TABLE dimension_tech.android_releases (
    version_code INTEGER PRIMARY KEY CHECK (version_code > 0),
    version_name VARCHAR(64) NOT NULL,
    notes TEXT NOT NULL CHECK (length(notes) BETWEEN 1 AND 4000),
    mandatory BOOLEAN NOT NULL,
    storage_key UUID NOT NULL UNIQUE,
    size_bytes BIGINT NOT NULL CHECK (size_bytes BETWEEN 1 AND 157286400),
    sha256 CHAR(64) NOT NULL,
    signer_sha256 CHAR(64) NOT NULL,
    created_by UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMIT;

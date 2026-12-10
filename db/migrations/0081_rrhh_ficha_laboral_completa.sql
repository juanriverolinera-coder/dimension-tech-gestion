-- Legajo complementario. Conserva las cuentas y los datos operativos existentes.
BEGIN;

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_legajos (
    empleado_id UUID PRIMARY KEY REFERENCES dimension_tech.empleados(id),
    numero_legajo VARCHAR(40) NOT NULL UNIQUE CHECK (btrim(numero_legajo) <> ''),
    dni_cuil VARCHAR(30),
    telefono VARCHAR(50),
    direccion VARCHAR(200),
    contacto_emergencia_nombre VARCHAR(120),
    contacto_emergencia_telefono VARCHAR(50),
    fecha_ingreso DATE NOT NULL,
    puesto VARCHAR(80),
    modalidad VARCHAR(50),
    estado_laboral VARCHAR(30) NOT NULL CHECK (estado_laboral IN ('ACTIVO', 'LICENCIA', 'SUSPENDIDO', 'BAJA')),
    observaciones TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_historial_laboral (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    empleado_id UUID NOT NULL REFERENCES dimension_tech.empleados(id),
    sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    tipo_evento VARCHAR(30) NOT NULL CHECK (tipo_evento IN
        ('INGRESO', 'CAMBIO_PUESTO', 'CAMBIO_SUCURSAL', 'RECONOCIMIENTO', 'APERCIBIMIENTO', 'EGRESO')),
    titulo VARCHAR(150) NOT NULL CHECK (btrim(titulo) <> ''),
    detalle TEXT,
    fecha_evento DATE NOT NULL,
    registrado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_licencias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    empleado_id UUID NOT NULL REFERENCES dimension_tech.empleados(id),
    sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    tipo_licencia VARCHAR(30) NOT NULL CHECK (tipo_licencia IN ('VACACIONES', 'MEDICA', 'PERSONAL', 'ESTUDIO', 'OTRA')),
    fecha_inicio DATE NOT NULL,
    fecha_fin DATE NOT NULL,
    dias_totales INTEGER NOT NULL CHECK (dias_totales > 0),
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'APROBADA', 'RECHAZADA')),
    motivo TEXT,
    aprobado_por UUID REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (fecha_fin >= fecha_inicio AND dias_totales = fecha_fin - fecha_inicio + 1),
    CHECK ((estado = 'PENDIENTE') = (aprobado_por IS NULL))
);

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_adjuntos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    empleado_id UUID NOT NULL REFERENCES dimension_tech.empleados(id),
    tipo_documento VARCHAR(30) NOT NULL CHECK (tipo_documento IN ('DNI', 'ALTA_TEMPRANA', 'CONTRATO', 'CERTIFICADO_MEDICO', 'OTRO')),
    nombre_archivo VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    tamano_bytes BIGINT NOT NULL CHECK (tamano_bytes BETWEEN 1 AND 10485760),
    storage_key VARCHAR(500) NOT NULL UNIQUE,
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[a-f0-9]{64}$'),
    observacion VARCHAR(255),
    subido_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_rrhh_historial_empleado ON dimension_tech.rrhh_historial_laboral (empleado_id, fecha_evento DESC);
CREATE INDEX IF NOT EXISTS ix_rrhh_licencias_empleado ON dimension_tech.rrhh_licencias (empleado_id, fecha_inicio DESC);
CREATE INDEX IF NOT EXISTS ix_rrhh_adjuntos_empleado ON dimension_tech.rrhh_adjuntos (empleado_id, created_at DESC);

INSERT INTO dimension_tech.roles (codigo, nombre, descripcion, nivel, activo)
VALUES ('GERENCIA', 'Gerencia', 'Gestión de legajos en la sucursal asignada.', 80, true)
ON CONFLICT (codigo) DO NOTHING;

COMMIT;

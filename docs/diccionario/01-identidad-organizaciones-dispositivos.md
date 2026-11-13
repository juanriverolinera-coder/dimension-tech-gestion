# Diccionario de datos — Identidad, organizaciones y dispositivos

Estado: especificación relacional detallada para revisión. Tipos PostgreSQL. Todas las tablas usan UUID como PK salvo indicación; timestamps en UTC.

## Convenciones
- `id UUID PRIMARY KEY`; `creado_en TIMESTAMPTZ NOT NULL DEFAULT now()`; `actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now()` cuando la entidad sea mutable.
- `creado_por UUID REFERENCES usuarios(id)` y `actualizado_por UUID REFERENCES usuarios(id)` cuando haya actor humano.
- Los campos opcionales se marcan NULL; los demás NOT NULL.
- Las FK a maestros desactivados se conservan para historial; no se eliminan físicamente.
- Los campos sensibles requieren política de acceso de backend y auditoría.

## 1. `personas`
Identidad natural única compartida por clientes, empleados, contactos y autorizados.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| nombres | VARCHAR(120) | No | Nombre/s |
| apellidos | VARCHAR(120) | No | Apellido/s |
| tipo_documento | VARCHAR(16) | No | DNI, pasaporte, otro |
| numero_documento | VARCHAR(32) | No | Normalizado; unicidad por tipo y país cuando aplique |
| pais_documento | CHAR(2) | No | ISO 3166-1 alpha-2 |
| cuil | CHAR(11) | Sí | Dígitos; validar checksum cuando aplique |
| fecha_nacimiento | DATE | Sí | Dato personal restringido |
| email_principal | VARCHAR(254) | Sí | Normalizado |
| telefono_principal | VARCHAR(32) | Sí | E.164 si se puede normalizar |
| telefono_alternativo | VARCHAR(32) | Sí | E.164 si se puede normalizar |
| direccion_linea | VARCHAR(180) | Sí | Acceso restringido |
| localidad | VARCHAR(100) | Sí |  |
| provincia | VARCHAR(100) | Sí |  |
| codigo_postal | VARCHAR(16) | Sí |  |
| pais_residencia | CHAR(2) | Sí | ISO 3166-1 |
| observaciones | TEXT | Sí | Sin secretos ni datos innecesarios |
| estado | VARCHAR(16) | No | activa, restringida, inactiva |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |
| creado_por | UUID | Sí | FK usuarios |
| actualizado_por | UUID | Sí | FK usuarios |

Índices: unique parcial por (pais_documento,tipo_documento,numero_documento) normalizado; índice por email y teléfono normalizados. Duplicados se alertan y revisan; no fusionar automáticamente.

## 2. `organizaciones`
Identidad jurídica/comercial de empresas, entidades y personas jurídicas.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| razon_social | VARCHAR(180) | No | Nombre legal |
| nombre_fantasia | VARCHAR(180) | Sí |  |
| tipo_organizacion | VARCHAR(24) | No | sociedad, entidad, organismo, otra |
| cuit | CHAR(11) | Sí | 11 dígitos, validación checksum |
| condicion_iva | VARCHAR(32) | Sí | Catálogo fiscal vigente |
| email_general | VARCHAR(254) | Sí |  |
| telefono_general | VARCHAR(32) | Sí |  |
| sitio_web | VARCHAR(255) | Sí | URL |
| direccion_linea | VARCHAR(180) | Sí |  |
| localidad | VARCHAR(100) | Sí |  |
| provincia | VARCHAR(100) | Sí |  |
| codigo_postal | VARCHAR(16) | Sí |  |
| pais | CHAR(2) | No | ISO 3166-1 |
| estado | VARCHAR(16) | No | activa, restringida, inactiva |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |

Índices: unique parcial CUIT normalizado; búsqueda por razón social y fantasía. Cambios de razón social/CUIT requieren auditoría y validación fiscal; no sobrescribir snapshots históricos.

## 3. `clientes`
Perfil comercial de cliente, vinculado exactamente a una persona u organización.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| persona_id | UUID | Sí | FK personas; XOR con organizacion_id |
| organizacion_id | UUID | Sí | FK organizaciones; XOR con persona_id |
| codigo_cliente | VARCHAR(24) | No | Único, generado transaccionalmente |
| origen_alta | VARCHAR(24) | No | mostrador, web, referido, importacion, otro |
| categoria | VARCHAR(24) | No | particular, empresa, premium, gremio, otra |
| limite_credito | NUMERIC(18,2) | No | Default 0, moneda definida en cuenta comercial |
| moneda_credito | CHAR(3) | No | ISO 4217 |
| plazo_credito_dias | SMALLINT | No | Default 0; >= 0 |
| requiere_aprobacion_credito | BOOLEAN | No | Default true |
| estado | VARCHAR(16) | No | activo, observado, bloqueado, inactivo |
| motivo_estado | TEXT | Sí | Requerido para bloqueo/observación |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |
| creado_por | UUID | Sí | FK usuarios |

CHECK: exactamente uno entre persona_id y organizacion_id. Crédito sujeto a permiso y límites; cliente bloqueado puede operar contado si la regla comercial lo permite. Índices por código, persona, organización y estado.

## 4. `proveedores`
Perfil comercial del proveedor, vinculado exactamente a una persona u organización.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| persona_id | UUID | Sí | FK personas; XOR con organizacion_id |
| organizacion_id | UUID | Sí | FK organizaciones; XOR con persona_id |
| codigo_proveedor | VARCHAR(24) | No | Único |
| estado | VARCHAR(16) | No | activo, observado, suspendido, inactivo |
| condicion_pago | VARCHAR(24) | Sí | contado, anticipado, credito, configurable |
| plazo_pago_dias | SMALLINT | Sí | >= 0 |
| moneda_preferida | CHAR(3) | Sí | ISO 4217 |
| cuit_validado_en | TIMESTAMPTZ | Sí | Fuente/fecha de validación se amplía en historial |
| observaciones | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |

CHECK XOR persona/organización. Suspensión exige autorización especial; inactivar no elimina historial.

## 5. `proveedor_contactos`
Contactos operativos por proveedor.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor_id | UUID | No | FK proveedores |
| persona_id | UUID | Sí | FK personas |
| nombre_contacto | VARCHAR(160) | Sí | Si no existe persona canónica |
| rol_contacto | VARCHAR(48) | Sí | ventas, cobranzas, soporte, logística, otro |
| email | VARCHAR(254) | Sí |  |
| telefono | VARCHAR(32) | Sí |  |
| es_principal | BOOLEAN | No | Default false |
| estado | VARCHAR(16) | No | activo, inactivo |
| creado_en | TIMESTAMPTZ | No | UTC |

Regla: al menos persona_id o nombre_contacto; proveedor_id obligatorio. Índice por proveedor y estado.

## 6. `personas_vinculadas`
Relación entre persona/organización y contactos autorizados sin inferir autoridad automática.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| persona_titular_id | UUID | Sí | FK personas |
| organizacion_titular_id | UUID | Sí | FK organizaciones |
| persona_vinculada_id | UUID | No | FK personas |
| tipo_vinculo | VARCHAR(32) | No | familiar, representante, empleado, tutor, otro |
| descripcion | VARCHAR(180) | Sí |  |
| estado | VARCHAR(16) | No | activo, inactivo |
| creado_en | TIMESTAMPTZ | No | UTC |

CHECK: exactamente un titular (persona u organización); no implica permiso para entregar/retirar equipos.

## 7. `autorizaciones`
Permisos concretos otorgados por titular para una persona vinculada.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| persona_titular_id | UUID | Sí | FK personas |
| organizacion_titular_id | UUID | Sí | FK organizaciones |
| persona_autorizada_id | UUID | No | FK personas |
| alcance | VARCHAR(32) | No | consultar, aprobar_presupuesto, entregar, retirar, gestionar_cuenta, otro |
| valido_desde | TIMESTAMPTZ | No | UTC |
| valido_hasta | TIMESTAMPTZ | Sí | UTC |
| evidencia_archivo_id | UUID | Sí | FK archivos |
| otorgada_por | UUID | No | FK usuarios |
| revocada_en | TIMESTAMPTZ | Sí | UTC |
| revocada_por | UUID | Sí | FK usuarios |
| motivo_revocacion | TEXT | Sí |  |
| creado_en | TIMESTAMPTZ | No | UTC |

CHECK XOR titular. La autorización se valida por alcance y vigencia en cada operación sensible. Historial separado e inmutable.

## 8. `autorizaciones_historial`
Auditoría append-only de alta, modificación y revocación de autorizaciones.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| autorizacion_id | UUID | No | FK autorizaciones |
| accion | VARCHAR(16) | No | creada, modificada, revocada, vencida |
| datos_anteriores | JSONB | Sí | Snapshot saneado |
| datos_nuevos | JSONB | Sí | Snapshot saneado |
| actor_usuario_id | UUID | Sí | FK usuarios |
| ocurrido_en | TIMESTAMPTZ | No | UTC |
| motivo | TEXT | Sí |  |

## 9. `marcas`
Marcas de dispositivos/equipos.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| nombre | VARCHAR(100) | No | Único normalizado |
| estado | VARCHAR(16) | No | activa, inactiva |
| creado_en | TIMESTAMPTZ | No | UTC |

## 10. `modelos`
Modelos de dispositivos, dependientes de marca.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| marca_id | UUID | No | FK marcas |
| nombre | VARCHAR(120) | No |  |
| codigo_fabricante | VARCHAR(80) | Sí |  |
| variante | VARCHAR(80) | Sí | RAM/almacenamiento/región |
| estado | VARCHAR(16) | No | activo, inactivo |
| creado_en | TIMESTAMPTZ | No | UTC |

Unique recomendado: (marca_id,nombre,variante) normalizados.

## 11. `tipos_equipo`
Clasificación configurable del equipo.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| codigo | VARCHAR(24) | No | Único |
| nombre | VARCHAR(80) | No |  |
| requiere_imei | BOOLEAN | No | Default false |
| estado | VARCHAR(16) | No | activo, inactivo |

## 12. `equipos`
Identidad técnica del dispositivo; no representa la propiedad legal ni al cliente actual.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo_equipo_id | UUID | No | FK tipos_equipo |
| marca_id | UUID | No | FK marcas |
| modelo_id | UUID | Sí | FK modelos |
| fabricante_modelo_texto | VARCHAR(160) | Sí | Para modelo no catalogado |
| color | VARCHAR(48) | Sí |  |
| capacidad | VARCHAR(32) | Sí |  |
| numero_serie | VARCHAR(100) | Sí | Cifrado/mascarado según política |
| fecha_compra | DATE | Sí | Informativa |
| observaciones_tecnicas | TEXT | Sí | Sin credenciales |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |

CHECK: modelo_id debe corresponder a marca_id; si no hay modelo catalogado, exigir fabricante_modelo_texto. No guardar cliente_id fijo: la relación cliente-equipo se conoce por órdenes históricas.

## 13. `identificadores_equipo`
IMEI, IMEI2, serial u otros identificadores del dispositivo.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| equipo_id | UUID | No | FK equipos |
| tipo_identificador | VARCHAR(16) | No | imei1, imei2, serial, meid, otro |
| valor_cifrado | BYTEA | No | Cifrado en reposo |
| valor_hash | BYTEA | No | Hash para búsqueda exacta sin revelar |
| valor_mascara | VARCHAR(32) | No | Últimos dígitos visibles |
| pais_origen | CHAR(2) | Sí | ISO |
| estado_verificacion | VARCHAR(20) | No | pendiente, valido, invalido, bloqueado, desconocido |
| creado_en | TIMESTAMPTZ | No | UTC |

Índice unique sobre hash por tipo cuando el identificador sea globalmente único. No guardar IMEI completo en logs.

## 14. `verificaciones_identificadores`
Historial de validación de IMEI/serial contra fuentes autorizadas.

| Campo | Tipo | Nulo | Restricción / uso |
|---|---|---:|---|
| id | UUID | No | PK |
| identificador_equipo_id | UUID | No | FK identificadores_equipo |
| fuente | VARCHAR(40) | No | enacom, proveedor_autorizado, manual, otra |
| resultado | VARCHAR(20) | No | valido, invalido, bloqueado, sin_datos, error |
| referencia_consulta | VARCHAR(128) | Sí | No incluir credenciales |
| consultado_en | TIMESTAMPTZ | No | UTC |
| consultado_por | UUID | Sí | FK usuarios |
| evidencia_archivo_id | UUID | Sí | FK archivos |
| observaciones | TEXT | Sí |  |

## 15. Relaciones y reglas integrales

- `clientes` y `proveedores` son perfiles comerciales; no duplican identidad de `personas` o `organizaciones`.
- `empleados` referencia a `personas`; `usuarios` referencia a persona y opcionalmente empleado.
- Cada `modelo` pertenece a una marca; el equipo conserva tipo, marca y modelo consistentes.
- Un equipo puede aparecer en órdenes de distintos clientes a lo largo del tiempo; no fijar una relación propietaria perpetua.
- Un IMEI bloqueado exige evidencia y excepción administrativa auditada o rechazo de recepción.
- Hasta tres contactos autorizados por organización en el alcance inicial; límite configurable con auditoría.
- Datos de identidad, contacto e identificadores se exponen según necesidad; los perfiles técnicos no reciben nombre, teléfono ni email del cliente.

## 16. Pendientes de validación
- Catálogo de tipos y documentos admitidos por país.
- Proveedor/fuente y procedimiento operativo de consulta ENACOM.
- Política de retención y cifrado de identificadores completos.
- Normalización de domicilios y teléfonos si se incorpora geocodificación.

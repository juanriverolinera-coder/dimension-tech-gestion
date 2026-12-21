package ar.com.dimensiontech.gestion.rrhh;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class RrhhB3IntegrationTest {
    private static final String BASE = "/api/v1/rrhh";
    private static final String AUTH = "Authorization";
    private static final String DENEGADO = "No tenés permiso para acceder o modificar este legajo";
    private static final byte[] PDF = "%PDF-1.7\n%%EOF\n".getBytes(StandardCharsets.US_ASCII);

    @TempDir static Path storage;

    @LocalServerPort int port;
    @Autowired MockMvc http;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;
    @Autowired SessionTokenGenerator tokens;

    private final UUID organizacion = UUID.randomUUID();
    private final UUID area = UUID.randomUUID();
    private final UUID puesto = UUID.randomUUID();
    private final UUID caseros = UUID.randomUUID();
    private final UUID otraSucursal = UUID.randomUUID();
    private Cuenta admin;
    private Cuenta gerente;
    private Cuenta tecnico;
    private Cuenta recepcion;

    @DynamicPropertySource
    static void schema(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("SCHEMA_TEST_DB_URL"));
        registry.add("spring.datasource.username", () -> System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"));
        registry.add("spring.datasource.password", () -> System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        registry.add("dimension-tech.rrhh.storage-root", () -> storage.toString());
    }

    @BeforeEach
    void preparar() {
        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, 'RRHH integración', 'empresa', 'AR', 'activa', now(), now())
                """, organizacion);
        sucursal(caseros, "Caseros integración");
        sucursal(otraSucursal, "Otra sucursal integración");
        jdbc.update("INSERT INTO dimension_tech.areas (id, nombre, activa) VALUES (?, ?, true)", area, "RRHH " + area);
        jdbc.update("INSERT INTO dimension_tech.puestos (id, area_id, nombre, activo) VALUES (?, ?, 'Prueba RRHH', true)",
                puesto, area);
        admin = cuenta(null, "ADMIN_PRINCIPAL");
        gerente = cuenta(caseros, "GERENCIA");
        tecnico = cuenta(caseros, null);
        recepcion = cuenta(otraSucursal, null);
    }

    @AfterEach
    void limpiar() throws IOException {
        jdbc.update("""
                DELETE FROM dimension_tech.asignacion_puestos_adicionales apa
                 USING dimension_tech.asignaciones_laborales al
                 WHERE al.id = apa.asignacion_id AND al.area_id = ?
                """, area);
        jdbc.update("""
                DELETE FROM dimension_tech.puesto_roles
                 WHERE puesto_id IN (SELECT id FROM dimension_tech.puestos WHERE area_id = ?)
                """, area);
        for (Cuenta cuenta : new Cuenta[]{tecnico, recepcion, gerente, admin}) {
            if (cuenta == null) continue;
            jdbc.update("DELETE FROM dimension_tech.auditoria_eventos WHERE actor_usuario_id = ?", cuenta.usuario());
            for (String tabla : new String[]{"rrhh_adjuntos", "rrhh_licencias", "rrhh_historial_laboral", "rrhh_legajos", "rrhh_fichas_base"}) {
                jdbc.update("DELETE FROM dimension_tech." + tabla + " WHERE empleado_id = ?", cuenta.empleado());
            }
        }
        for (Cuenta cuenta : new Cuenta[]{tecnico, recepcion, gerente, admin}) {
            if (cuenta == null) continue;
            for (String tabla : new String[]{"sesiones", "usuario_permisos", "usuario_roles", "usuario_sucursal_asignaciones"}) {
                jdbc.update("DELETE FROM dimension_tech." + tabla + " WHERE usuario_id = ?", cuenta.usuario());
            }
            jdbc.update("DELETE FROM dimension_tech.usuarios WHERE id = ?", cuenta.usuario());
            jdbc.update("DELETE FROM dimension_tech.asignaciones_laborales WHERE empleado_id = ?", cuenta.empleado());
            jdbc.update("DELETE FROM dimension_tech.empleados WHERE id = ?", cuenta.empleado());
            jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", cuenta.persona());
        }
        jdbc.update("DELETE FROM dimension_tech.puestos WHERE area_id = ?", area);
        jdbc.update("DELETE FROM dimension_tech.areas WHERE id = ?", area);
        jdbc.update("DELETE FROM dimension_tech.sucursales WHERE id IN (?, ?)", caseros, otraSucursal);
        jdbc.update("DELETE FROM dimension_tech.organizaciones WHERE id = ?", organizacion);
        try (var files = Files.list(storage)) {
            for (Path file : files.toList()) Files.deleteIfExists(file);
        }
    }

    @Test
    void fichaYTablaPermitenCambiarTitularSoloEnLaMismaSucursal() throws Exception {
        UUID terminal = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivos_terminales
                    (id, identificador_hash, nombre, plataforma, confianza, sucursal_id,
                     puesto_codigo, asignado_por, asignado_en, registrado_en)
                VALUES (?, ?, 'motorola moto g42', 'ANDROID', 'CONFIABLE', ?, 'RECEPCION', ?, now(), now())
                """, terminal, tokens.digest(terminal.toString()), caseros, admin.usuario());
        try {
            var cambio = json.createObjectNode().put("sucursalId", caseros.toString())
                    .put("terminalId", terminal.toString()).put("empleadoId", tecnico.empleado().toString());
            cambiarTitular(tecnico.token(), cambio.toString()).andExpect(status().isForbidden());
            cambiarTitular(admin.token(), cambio.toString()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.equipo.nombre").value("motorola moto g42"));
            cambio.put("titularAnteriorId", tecnico.empleado().toString());
            cambio.put("empleadoId", recepcion.empleado().toString());
            cambiarTitular(admin.token(), cambio.toString()).andExpect(status().isConflict());
            cambio.put("empleadoId", gerente.empleado().toString());
            cambiarTitular(admin.token(), cambio.toString()).andExpect(status().isOk())
                    .andExpect(jsonPath("$.empleadoId").value(gerente.empleado().toString()));
            http.perform(get(tecnico.path()).header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.equipo").doesNotExist());
            cambio.putNull("empleadoId");
            cambiarTitular(admin.token(), cambio.toString()).andExpect(status().isConflict());
            cambio.put("titularAnteriorId", gerente.empleado().toString());
            cambiarTitular(admin.token(), cambio.toString()).andExpect(status().isNoContent());
            http.perform(get(gerente.path()).header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.equipo").doesNotExist());
        } finally {
            jdbc.update("DELETE FROM dimension_tech.dispositivos_terminales WHERE id = ?", terminal);
        }
    }

    private ResultActions cambiarTitular(String token, String cambio) throws Exception {
        return http.perform(put("/api/v1/rrhh/equipo").header(AUTH, token).contentType("application/json").content(cambio));
    }

    @Test
    void administracionTieneLosPermisosDeConfiguracionInformesYRrhh() throws Exception {
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_permisos (id, usuario_id, permiso_id, efecto, asignado_por, asignado_en)
                SELECT gen_random_uuid(), ?, id, 'DENEGAR', ?, now() FROM dimension_tech.permisos WHERE codigo = 'configuracion.administrar'
                """, admin.usuario(), admin.usuario());
        http.perform(get("/api/v1/configuration/commerce").header(AUTH, admin.token()))
                .andExpect(status().isOk());
        http.perform(get("/api/v1/auth/me/permissions").header(AUTH, admin.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$", org.hamcrest.Matchers.hasItems(
                        "configuracion.administrar", "informes.ver", "rrhh.gestionar")));
        http.perform(get("/api/v1/auth/me/permissions").header(AUTH, tecnico.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$", org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.hasItem("configuracion.administrar"))));
    }

    @Test
    void abreYEditaEmpleadoHeredadoSinDniYActualizaPermisosDelPuesto() throws Exception {
        UUID nuevoPuesto = UUID.randomUUID();
        String ruta = "/api/v1/employees/" + tecnico.empleado();
        jdbc.update("INSERT INTO dimension_tech.puestos (id, area_id, nombre, activo) VALUES (?, ?, 'Recepción de prueba', true)",
                nuevoPuesto, area);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
                SELECT ?, id, true, ? FROM dimension_tech.roles WHERE codigo = 'RECEPCION'
                """, nuevoPuesto, admin.usuario());
        jdbc.update("""
                INSERT INTO dimension_tech.rrhh_fichas_base (empleado_id, datos)
                VALUES (?, '{"telefono":{"numero":"anterior"},"banco":"Banco válido"}'::jsonb)
                """, tecnico.empleado());
        try {
            http.perform(get(ruta).header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.fichaBase.banco").value("Banco válido"));
            http.perform(put(ruta).header(AUTH, admin.token()).contentType("application/json").content("""
                    {"nombres":"Nombre corregido","apellidos":"RRHH","fechaIngreso":"2026-01-01",
                     "telefono":"1145678900","puestoId":"%s"}
                    """.formatted(nuevoPuesto)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.nombres").value("Nombre corregido"))
                    .andExpect(jsonPath("$.puestoId").value(nuevoPuesto.toString()))
                    .andExpect(jsonPath("$.acceso.permisos", org.hamcrest.Matchers.hasItem("clientes.ver")));
            assertEquals("OTRO", jdbc.queryForObject("SELECT tipo_documento FROM dimension_tech.personas WHERE id = ?",
                    String.class, tecnico.persona()));
            http.perform(get(ruta).header(AUTH, tecnico.token())).andExpect(status().isUnauthorized());
        } finally {
            jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE puesto_id = ?", nuevoPuesto);
            jdbc.update("DELETE FROM dimension_tech.asignaciones_laborales WHERE puesto_id = ?", nuevoPuesto);
            jdbc.update("DELETE FROM dimension_tech.puesto_roles WHERE puesto_id = ?", nuevoPuesto);
            jdbc.update("DELETE FROM dimension_tech.puestos WHERE id = ?", nuevoPuesto);
        }
    }

    @Test
    void altaCompletaAbreFichaSinCuentaNiHistorial() throws Exception {
        UUID terminal = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivos_terminales
                    (id, identificador_hash, nombre, plataforma, confianza, sucursal_id,
                     puesto_codigo, asignado_por, asignado_en, registrado_en)
                VALUES (?, ?, 'Notebook RRHH', 'WEB', 'CONFIABLE', ?, 'RECEPCION', ?, now(), now())
                """, terminal, tokens.digest(terminal.toString()), caseros, admin.usuario());
        String payload = """
                {"nombres":"Nombre de prueba","apellidos":"Empleado","dni":"88123456",
                 "sucursalId":"%s","puestoId":"%s",
                 "requiereAcceso":false,"numeroLegajo":"RRHH-88123456","equipo":{"terminalId":"%s"},
                 "fichaBase":{"cuil":"20881234560","fechaNacimiento":"1990-01-02","banco":"Banco de prueba"}}
                """.formatted(caseros, puesto, terminal);
        http.perform(post("/api/v1/employees").header(AUTH, tecnico.token()).contentType("application/json")
                .content(payload)).andExpect(status().isForbidden());
        var response = http.perform(post("/api/v1/employees").header(AUTH, admin.token())
                .contentType("application/json").content(payload)).andExpect(status().isCreated());
        var created = json.readTree(response.andReturn().getResponse().getContentAsByteArray());
        UUID employeeId = UUID.fromString(created.get("employeeId").asText());
        UUID personId = UUID.fromString(created.get("personId").asText());
        try {
            http.perform(get("/api/v1/employees/" + employeeId).header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.sucursalId").value(caseros.toString()))
                    .andExpect(jsonPath("$.requiereAcceso").value(false))
                    .andExpect(jsonPath("$.empleado.equipo.nombre").value("Notebook RRHH"))
                    .andExpect(jsonPath("$.empleado.legajo").value("RRHH-88123456"))
                    .andExpect(jsonPath("$.empleado.puesto").value("Prueba RRHH"))
                    .andExpect(jsonPath("$.fichaBase.nombreCompleto").value("Nombre de prueba Empleado"))
                    .andExpect(jsonPath("$.fichaBase.fechaNacimiento").value("1990-01-02"))
                    .andExpect(jsonPath("$.historial").isEmpty()).andExpect(jsonPath("$.adjuntos").isEmpty());
            jdbc.update("""
                    UPDATE dimension_tech.rrhh_fichas_base
                       SET datos = '{"fechaNacimiento":"sin informar","campoAntiguo":true,"banco":"Banco de prueba"}'::jsonb
                     WHERE empleado_id = ?
                    """, employeeId);
            http.perform(get("/api/v1/employees/" + employeeId).header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.fichaBase.dni").value("88123456"))
                    .andExpect(jsonPath("$.fichaBase.banco").value("Banco de prueba"));
            String cambios = """
                    {"nombres":"Nombre actualizado","apellidos":"Apellido actualizado","dni":"88123450",
                     "telefono":"1112345678","email":"nuevo@example.com","fechaIngreso":"2024-01-02"}
                    """;
            http.perform(put("/api/v1/employees/" + employeeId).header(AUTH, tecnico.token())
                    .contentType("application/json").content(cambios)).andExpect(status().isForbidden());
            http.perform(put("/api/v1/employees/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(cambios))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.nombres").value("Nombre actualizado"))
                    .andExpect(jsonPath("$.empleado.apellidos").value("Apellido actualizado"))
                    .andExpect(jsonPath("$.empleado.fechaIngreso").value("2024-01-02"))
                    .andExpect(jsonPath("$.fichaBase.dni").value("88123450"))
                    .andExpect(jsonPath("$.fichaBase.email").value("nuevo@example.com"));
            var edit = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(cambios);
            edit.putObject("equipo");
            http.perform(put("/api/v1/employees/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(edit.toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.equipo").doesNotExist());
            edit.putObject("equipo").put("terminalId", terminal.toString());
            http.perform(put("/api/v1/employees/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(edit.toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.equipo.nombre").value("Notebook RRHH"));
            http.perform(get("/api/v1/admin/devices").header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.assignedEmployeeName == 'Nombre actualizado Apellido actualizado')]").isNotEmpty());
            String pairing = """
                    {"branchId":"%s","workstationCode":"TALLER_TECNICO","deviceType":"CELULAR"}
                    """;
            for (UUID branch : new UUID[] {otraSucursal, caseros}) {
                var code = http.perform(post("/api/v1/admin/device-pairings").header(AUTH, admin.token())
                        .contentType("application/json").content(pairing.formatted(branch)))
                        .andExpect(status().isCreated()).andExpect(jsonPath("$.code").isNotEmpty())
                        .andReturn().getResponse().getContentAsByteArray();
                edit.putObject("equipo").put("vinculacionId", json.readTree(code).get("pairingId").asText());
                var result = http.perform(put("/api/v1/employees/" + employeeId).header(AUTH, admin.token())
                        .contentType("application/json").content(edit.toString()));
                if (branch.equals(caseros)) {
                    result.andExpect(status().isOk()).andExpect(jsonPath("$.empleado.equipo.pendiente").value(true))
                            .andExpect(jsonPath("$.empleado.equipo.tipo").value("CELULAR"));
                } else {
                    result.andExpect(status().isConflict());
                    http.perform(get("/api/v1/employees/" + employeeId).header(AUTH, admin.token()))
                            .andExpect(jsonPath("$.empleado.equipo.nombre").value("Notebook RRHH"));
                }
            }
            String dniOcupado = "88123451";
            jdbc.update("UPDATE dimension_tech.personas SET tipo_documento = 'DNI', numero_documento = ? WHERE id = ?",
                    dniOcupado, tecnico.persona());
            http.perform(put("/api/v1/employees/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(cambios.replace("88123450", dniOcupado)))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Ya existe una persona con ese DNI"));
            http.perform(post("/api/v1/employees").header(AUTH, admin.token())
                    .contentType("application/json").content(payload)).andExpect(status().isConflict());
            String sinCuenta = cambios.replace(",\"email\":\"nuevo@example.com\"", "");
            http.perform(put("/api/v1/rrhh/empleados/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(sinCuenta))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.requiereAcceso").value(false));
            org.junit.jupiter.api.Assertions.assertEquals(0, jdbc.queryForObject(
                    "SELECT count(*) FROM dimension_tech.usuarios WHERE empleado_id = ?", Integer.class, employeeId));
            jdbc.update("""
                    INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
                    SELECT ?, id, true, ? FROM dimension_tech.roles WHERE codigo = 'RECEPCION'
                    """, puesto, admin.usuario());
            String habilitar = cambios.replaceFirst("\\{", "{\"requiereAcceso\":true,");
            http.perform(put("/api/v1/rrhh/empleados/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(habilitar))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.requiereAcceso").value(true))
                    .andExpect(jsonPath("$.credencial.temporaryCredential").isNotEmpty());
            http.perform(get("/api/v1/rrhh/empleados/" + employeeId).header(AUTH, admin.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.credencial").doesNotExist());
            String deshabilitar = sinCuenta.replaceFirst("\\{", "{\"requiereAcceso\":false,");
            http.perform(put("/api/v1/rrhh/empleados/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(deshabilitar))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.requiereAcceso").value(false));
            http.perform(put("/api/v1/rrhh/empleados/" + employeeId).header(AUTH, admin.token())
                    .contentType("application/json").content(habilitar))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.credencial.temporaryCredential").isNotEmpty());
        } finally {
            jdbc.update("DELETE FROM dimension_tech.dispositivo_vinculaciones WHERE creado_por = ?", admin.usuario());
            jdbc.update("DELETE FROM dimension_tech.dispositivos_terminales WHERE id = ?", terminal);
            jdbc.update("DELETE FROM dimension_tech.auditoria_eventos WHERE actor_usuario_id = ?", admin.usuario());
            jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id IN (SELECT id FROM dimension_tech.usuarios WHERE empleado_id = ?)", employeeId);
            jdbc.update("DELETE FROM dimension_tech.usuario_sucursal_asignaciones WHERE usuario_id IN (SELECT id FROM dimension_tech.usuarios WHERE empleado_id = ?)", employeeId);
            jdbc.update("DELETE FROM dimension_tech.usuarios WHERE empleado_id = ?", employeeId);
            jdbc.update("DELETE FROM dimension_tech.rrhh_fichas_base WHERE empleado_id = ?", employeeId);
            jdbc.update("DELETE FROM dimension_tech.asignaciones_laborales WHERE empleado_id = ?", employeeId);
            jdbc.update("DELETE FROM dimension_tech.empleados WHERE id = ?", employeeId);
            jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", personId);
        }
    }

    @Test
    void fichaYSubrecursosToleranHistoriaIncompletaSinAmpliarPermisos() throws Exception {
        String employee = "/api/v1/employees/" + tecnico.empleado();
        http.perform(get(employee).header(AUTH, gerente.token()))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.fichaBase.nombreCompleto").value("Prueba RRHH"))
                .andExpect(jsonPath("$.empleado.legajo").isNotEmpty())
                .andExpect(jsonPath("$.empleado.puesto").value("Prueba RRHH"))
                .andExpect(jsonPath("$.legajo").isEmpty())
                .andExpect(jsonPath("$.historial").isEmpty());
        http.perform(get(employee + "/position").header(AUTH, gerente.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.permisos").isArray());
        for (String resource : new String[]{"/sessions", "/terminals"}) {
            http.perform(get(employee + resource).header(AUTH, gerente.token()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
            http.perform(get(employee + resource).header(AUTH, recepcion.token()))
                    .andExpect(status().isForbidden());
        }
        jdbc.update("DELETE FROM dimension_tech.asignaciones_laborales WHERE empleado_id = ?", tecnico.empleado());
        http.perform(get(employee).header(AUTH, gerente.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.sucursalId").value(caseros.toString()))
                .andExpect(jsonPath("$.acceso.puesto").isEmpty())
                .andExpect(jsonPath("$.acceso.permisos").isEmpty());
        http.perform(get(employee).header(AUTH, recepcion.token())).andExpect(status().isForbidden());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void fichaAbreYSeEditaConFormatoHeredadoYAntecedentesAusentes() throws Exception {
        // Reproduce un esquema heredado que aceptaba valores JSON escalares.
        jdbc.execute("ALTER TABLE dimension_tech.rrhh_fichas_base DROP CONSTRAINT rrhh_fichas_base_datos_check");
        jdbc.update("""
                INSERT INTO dimension_tech.rrhh_fichas_base (empleado_id, datos)
                VALUES (?, '"pendiente de carga"'::jsonb)
                """, tecnico.empleado());
        jdbc.update("DELETE FROM dimension_tech.asignaciones_laborales WHERE empleado_id = ?", tecnico.empleado());
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
                SELECT ?, id, true, ? FROM dimension_tech.roles WHERE codigo = 'RECEPCION'
                """, puesto, admin.usuario());
        String ruta = "/api/v1/employees/" + tecnico.empleado();
        http.perform(get(ruta).header(AUTH, admin.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fichaBase.nombreCompleto").value("Prueba RRHH"))
                .andExpect(jsonPath("$.historial").isEmpty());
        http.perform(put(ruta).header(AUTH, admin.token()).contentType("application/json").content("""
                {"nombres":"Nombre actualizado","apellidos":"RRHH","telefono":"1145678900",
                 "email":"contacto@example.invalid","fechaIngreso":"2026-01-01","puestoId":"%s"}
                """.formatted(puesto)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.empleado.nombres").value("Nombre actualizado"))
                .andExpect(jsonPath("$.fichaBase.telefono").value("1145678900"))
                .andExpect(jsonPath("$.puestoId").value(puesto.toString()));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void configuracionReconoceRolPrincipalHeredadoConEspacios() throws Exception {
        UUID rol = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                VALUES (?, ' admin_principal ', 'Principal heredado', 100, true)
                """, rol);
        jdbc.update("UPDATE dimension_tech.usuario_roles SET rol_id = ? WHERE usuario_id = ?", rol, admin.usuario());
        http.perform(get("/api/v1/auth/me/context").header(AUTH, admin.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.isAdministrator").value(true));
        http.perform(get("/api/v1/configuration/commerce").header(AUTH, admin.token()))
                .andExpect(status().isOk());
        http.perform(put("/api/v1/configuration/commerce").header(AUTH, admin.token()).contentType("application/json")
                        .content("{\"legalName\":\"Dimensión de prueba\",\"cuit\":\"30712345671\"}"))
                .andExpect(status().isOk());
        http.perform(get("/api/v1/configuration/commerce").header(AUTH, tecnico.token()))
                .andExpect(status().isForbidden());
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void legajoDeRecepcionLeeEstadosHeredadosSinSesionesNiTerminales() throws Exception {
        jdbc.execute("ALTER TABLE dimension_tech.rrhh_legajos DROP CONSTRAINT rrhh_legajos_estado_laboral_check");
        jdbc.update("UPDATE dimension_tech.puestos SET nombre = '001 - Recepción' WHERE id = ?", puesto);
        jdbc.update("""
                INSERT INTO dimension_tech.rrhh_legajos (empleado_id, numero_legajo, fecha_ingreso, estado_laboral)
                VALUES (?, ?, current_date, ' activo ')
                """, tecnico.empleado(), "HER-" + tecnico.empleado().toString().substring(0, 8));
        jdbc.update("DELETE FROM dimension_tech.sesiones WHERE usuario_id = ?", tecnico.usuario());
        String ruta = "/api/v1/rrhh/empleados/" + tecnico.empleado();
        http.perform(get(ruta).header(AUTH, admin.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.legajo.estadoLaboral").value("ACTIVO"))
                .andExpect(jsonPath("$.empleado.puesto").value("001 - Recepción"))
                .andExpect(jsonPath("$.acceso.sesiones").isEmpty());
        http.perform(put(ruta).header(AUTH, admin.token()).contentType("application/json").content("""
                {"nombres":"Recepción corregida","apellidos":"RRHH","fechaIngreso":"2026-01-01"}
                """)).andExpect(status().isOk()).andExpect(jsonPath("$.empleado.nombres").value("Recepción corregida"));
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void configuracionDelRolSeDevuelveAlIngresarYEnMeSinTablaAuxiliar() throws Exception {
        String huella = "terminal-de-prueba-" + tecnico.usuario();
        UUID terminal = UUID.randomUUID();
        String email = jdbc.queryForObject("SELECT email_login FROM dimension_tech.usuarios WHERE id = ?", String.class, tecnico.usuario());
        var clave = "ClavePruebaPuesto2026";
        jdbc.update("UPDATE dimension_tech.usuarios SET hash_credencial = ? WHERE id = ?",
                new ar.com.dimensiontech.gestion.security.CredentialEncoder().encode(clave), tecnico.usuario());
        jdbc.update("UPDATE dimension_tech.puestos SET nombre = 'Administración y supervisión' WHERE id = ?", puesto);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
                SELECT ?, id, true, ? FROM dimension_tech.roles WHERE codigo = 'RECEPCION'
                """, puesto, admin.usuario());
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles (usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                SELECT ?, id, ?, ?, now(), true, ? FROM dimension_tech.roles WHERE codigo = 'RECEPCION'
                """, tecnico.usuario(), caseros, admin.usuario(), puesto);
        jdbc.execute("DROP TABLE IF EXISTS dimension_tech.puesto_permisos");
        jdbc.update("""
                INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
                VALUES ('configuracion.prueba_supervision', 'configuracion', 'editar', 'prueba', 'Permiso sintético')
                """);
        jdbc.execute("SELECT dimension_tech.asegurar_configuracion_supervision()");
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivos_terminales
                    (id, identificador_hash, nombre, plataforma, confianza, sucursal_id,
                     puesto_codigo, asignado_por, asignado_en, registrado_en)
                VALUES (?, ?, 'Terminal de prueba', 'WEB', 'CONFIABLE', ?, 'RECEPCION', ?, now(), now())
                """, terminal, tokens.digest(huella), caseros, admin.usuario());
        UUID caja = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.puestos (id, area_id, nombre, activo) VALUES (?, ?, 'Caja de prueba', true)", caja, area);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles (puesto_id, rol_id, activo, asignado_por)
                SELECT ?, id, true, ? FROM dimension_tech.roles WHERE codigo = 'CAJA_VENTAS'
                """, caja, admin.usuario());
        String editar = """
                {"nombres":"Prueba","apellidos":"RRHH","fechaIngreso":"2026-01-01","puestosAdicionales":["%s"]}
                """;
        http.perform(put(tecnico.path()).header(AUTH, admin.token()).contentType("application/json")
                .content(editar.formatted(puesto))).andExpect(status().isBadRequest());
        http.perform(put(tecnico.path()).header(AUTH, admin.token()).contentType("application/json")
                .content(editar.formatted(caja))).andExpect(status().isOk())
                .andExpect(jsonPath("$.puestosAdicionales[0]").value(caja.toString()));
        try {
            var ingreso = http.perform(post("/api/v1/auth/login").contentType("application/json").content("""
                    {"email":"%s","password":"%s","deviceFingerprint":"%s","deviceName":"Terminal de prueba","devicePlatform":"WEB"}
                    """.formatted(email, clave, huella)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.workContext.isAdministrator").value(false))
                    .andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.hasItems("configuracion.administrar", "configuracion.prueba_supervision", "caja.ver", "ventas.ver", "ordenes.crear")))
                    .andReturn().getResponse().getContentAsByteArray();
            String bearer = "Bearer " + json.readTree(ingreso).path("accessToken").asText();
            http.perform(get("/api/v1/auth/me").header(AUTH, bearer))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.hasItems("configuracion.administrar", "configuracion.prueba_supervision", "caja.ver", "ventas.ver", "ordenes.crear")));
            http.perform(get("/api/v1/configuration/commerce").header(AUTH, bearer))
                    .andExpect(status().isOk());
            http.perform(put(tecnico.path()).header(AUTH, admin.token()).contentType("application/json")
                    .content(editar.formatted(caja).replace("[\"" + caja + "\"]", "[]"))).andExpect(status().isOk());
            http.perform(get("/api/v1/auth/me").header(AUTH, bearer)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("caja.ver"))));
            jdbc.update("UPDATE dimension_tech.puestos SET nombre = ? WHERE id = ?", "Recepción sin supervisión", puesto);
            http.perform(get("/api/v1/configuration/commerce").header(AUTH, bearer))
                    .andExpect(status().isForbidden());
        } finally {
            jdbc.update("DELETE FROM dimension_tech.intentos_acceso WHERE usuario_id = ?", tecnico.usuario());
            jdbc.update("DELETE FROM dimension_tech.sesiones WHERE dispositivo_id = ?", terminal);
            jdbc.update("DELETE FROM dimension_tech.dispositivos_acceso WHERE terminal_id = ?", terminal);
            jdbc.update("DELETE FROM dimension_tech.dispositivos_terminales WHERE id = ?", terminal);
        }
    }

    @Test
    void guardaFichaBaseYDocumentosCronologicosConControlDeAcceso() throws Exception {
        String ficha = tecnico.path() + "/ficha-base";
        String body = """
                {"nombreCompleto":"Prueba RRHH", "cuil":"20123456789",
                 "fechaNacimiento":"1990-04-10", "cbu":"1234567890123456789012", "banco":"Banco de prueba"}
                """;
        http.perform(put(ficha).header(AUTH, tecnico.token()).contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        http.perform(put(ficha).header(AUTH, gerente.token()).contentType("application/json").content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fechaNacimiento").value("1990-04-10"));
        http.perform(get("/api/v1/employees/" + tecnico.empleado()).header(AUTH, gerente.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fichaBase.cuil").value("20123456789"))
                .andExpect(jsonPath("$.legajo").isEmpty());
        http.perform(put(ficha).header(AUTH, gerente.token()).contentType("application/json")
                        .content("{\"cbu\":\"123\"}")).andExpect(status().isBadRequest());
        var response = http.perform(multipart(tecnico.path() + "/adjuntos")
                .file(new MockMultipartFile("archivo", "recibo.pdf", "application/pdf", PDF))
                .header(AUTH, gerente.token()).param("tipoDocumento", "OTRO")
                .param("carpeta", "DESARROLLO").param("claseDocumental", "Recibo de sueldo")
                .param("fechaDocumento", "2026-03-31"));
        String adjunto = id(response.andExpect(status().isCreated()).andExpect(jsonPath("$.carpeta").value("DESARROLLO")));
        http.perform(get("/api/v1/employees/" + tecnico.empleado()).header(AUTH, tecnico.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.adjuntos[0].fechaDocumento").value("2026-03-31"));
        http.perform(get(BASE + "/adjuntos/" + adjunto + "/descargar").header(AUTH, recepcion.token()))
                .andExpect(status().isForbidden());
        http.perform(get(BASE + "/adjuntos/" + adjunto + "/descargar").header(AUTH, tecnico.token()))
                .andExpect(status().isOk()).andExpect(content().bytes(PDF));
    }

    @Test
    void guardaLegajoHistorialYLicenciaConAuditoria() throws Exception {
        http.perform(get(BASE + "/empleados").header(AUTH, gerente.token()).param("sucursalId", caseros.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        http.perform(get(tecnico.path() + "/ficha").header(AUTH, gerente.token()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.legajo").isEmpty());
        String numero = "F-" + tecnico.empleado();
        guardar(gerente, tecnico, numero, "Inicial")
                .andExpect(status().isOk()).andExpect(jsonPath("$.numeroLegajo").value(numero));
        guardar(admin, tecnico, numero, "Actualizado")
                .andExpect(status().isOk()).andExpect(jsonPath("$.observaciones").value("Actualizado"));
        guardar(admin, recepcion, numero, "Duplicado").andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ya existe un empleado con ese número de legajo"));
        http.perform(post(tecnico.path() + "/historial").header(AUTH, gerente.token()).contentType("application/json")
                        .content("""
                                {"tipoEvento":"INGRESO","titulo":"Ingreso al taller","fechaEvento":"2026-01-01"}
                                """))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.registradoPor").value(gerente.usuario().toString()));
        licencia(gerente, "2026-01-01", "2025-12-31").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", org.hamcrest.Matchers.containsString("fecha de fin")));
        String licencia = id(licencia(gerente, "2026-01-01", "2026-01-03").andExpect(status().isCreated())
                .andExpect(jsonPath("$.diasTotales").value(3)).andExpect(jsonPath("$.estado").value("PENDIENTE")));
        resolver(tecnico, licencia).andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(DENEGADO));
        resolver(gerente, licencia).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("APROBADA"))
                .andExpect(jsonPath("$.aprobadoPor").value(gerente.usuario().toString()));
        resolver(gerente, licencia).andExpect(status().isConflict());
        String otraLicencia = id(licencia(gerente, "2026-02-01", "2026-02-01").andExpect(status().isCreated()));
        http.perform(patch(BASE + "/licencias/" + otraLicencia + "/estado").header(AUTH, gerente.token())
                        .contentType("application/json").content("{\"estado\":\"RECHAZADA\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("RECHAZADA"));
        http.perform(get(BASE + "/mi-ficha").header(AUTH, tecnico.token()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.legajo.observaciones").value("Actualizado"))
                .andExpect(jsonPath("$.historial[0].titulo").value("Ingreso al taller"))
                .andExpect(jsonPath("$.licencias[1].estado").value("APROBADA"));
        assertEquals(7, jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.auditoria_eventos
                WHERE modulo = 'RRHH' AND actor_usuario_id IN (?, ?)
                """, Integer.class, admin.usuario(), gerente.usuario()));
    }

    @Test
    void adjuntoPrivadoConLecturaPropiaYEscrituraRestringida() throws Exception {
        http.perform(get(tecnico.path() + "/ficha")).andExpect(status().isUnauthorized());
        http.perform(get(tecnico.path() + "/ficha").header(AUTH, tecnico.token())).andExpect(status().isOk());
        http.perform(get(gerente.path() + "/ficha").header(AUTH, tecnico.token()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value(DENEGADO));
        http.perform(get(recepcion.path() + "/ficha").header(AUTH, gerente.token())).andExpect(status().isForbidden());
        http.perform(get(BASE + "/empleados").header(AUTH, gerente.token()).param("sucursalId", otraSucursal.toString()))
                .andExpect(status().isForbidden());
        guardar(tecnico, tecnico, "AUTOCAMBIO", "No permitido").andExpect(status().isForbidden());
        http.perform(post(tecnico.path() + "/historial").header(AUTH, tecnico.token()).contentType("application/json")
                        .content("{\"tipoEvento\":\"INGRESO\",\"titulo\":\"No permitido\",\"fechaEvento\":\"2026-01-01\"}"))
                .andExpect(status().isForbidden());
        licencia(tecnico, "2026-01-01", "2026-01-02").andExpect(status().isForbidden());

        subir(tecnico, PDF).andExpect(status().isForbidden());
        subir(gerente, "<html>".getBytes(StandardCharsets.US_ASCII)).andExpect(status().isUnsupportedMediaType());
        String adjunto = id(subir(gerente, PDF).andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombreArchivo").value("contrato.pdf"))
                .andExpect(jsonPath("$.storageKey").doesNotExist()));
        String ruta = BASE + "/adjuntos/" + adjunto;
        http.perform(get(ruta + "/descargar").header(AUTH, tecnico.token())).andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf")).andExpect(content().bytes(PDF))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        http.perform(get(ruta + "/descargar").header(AUTH, recepcion.token())).andExpect(status().isForbidden());
        http.perform(delete(ruta).header(AUTH, tecnico.token())).andExpect(status().isForbidden());
        String key = jdbc.queryForObject("SELECT storage_key FROM dimension_tech.rrhh_adjuntos WHERE id = ?",
                String.class, UUID.fromString(adjunto));
        byte[] modificado = PDF.clone();
        modificado[5] = '2';
        Files.write(storage.resolve(key), modificado);
        http.perform(get(ruta + "/descargar").header(AUTH, tecnico.token()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("No se pudo acceder al archivo del legajo"));
        http.perform(delete(ruta).header(AUTH, admin.token())).andExpect(status().isNoContent());
        http.perform(get(ruta + "/descargar").header(AUTH, tecnico.token())).andExpect(status().isForbidden());
        try (var files = Files.list(storage)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void servidorRechazaAdjuntoSobredimensionadoEnEspanol() throws Exception {
        String cabecera = "--rrhh-test\r\nContent-Disposition: form-data; name=\"archivo\"; filename=\"prueba.pdf\""
                + "\r\nContent-Type: application/pdf\r\n\r\n";
        var body = HttpRequest.BodyPublishers.ofByteArrays(List.of(cabecera.getBytes(StandardCharsets.US_ASCII),
                new byte[10 * 1024 * 1024 + 1], "\r\n--rrhh-test--\r\n".getBytes(StandardCharsets.US_ASCII)));
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + tecnico.path()
                        + "/adjuntos?tipoDocumento=CONTRATO"))
                .header(AUTH, gerente.token()).header("Content-Type", "multipart/form-data; boundary=rrhh-test")
                .POST(body).build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(413, response.statusCode());
            assertEquals("El archivo supera el límite de 10 MB", json.readTree(response.body()).path("message").asText());
        }
    }

    @Test
    void panelGerencialDeSucursalSinActividadDevuelveCerosYSinFilas() throws Exception {
        var report = "/api/v1/admin/reports";
        http.perform(get(report).header(AUTH, admin.token()).param("from", "2026-01-01").param("to", "2026-01-31")
                        .param("branchId", caseros.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ordersReceived").value(0))
                .andExpect(jsonPath("$.ordersClosed").value(0)).andExpect(jsonPath("$.ordersOpen").value(0))
                .andExpect(jsonPath("$.ordersOverdue").value(0)).andExpect(jsonPath("$.salesCount").value(0))
                .andExpect(jsonPath("$.lowStockProducts").value(0)).andExpect(jsonPath("$.salesByCurrency").isEmpty())
                .andExpect(jsonPath("$.purchasesByCurrency").isEmpty()).andExpect(jsonPath("$.treasuryByCurrency").isEmpty());
        http.perform(get(report).header(AUTH, admin.token()).locale(java.util.Locale.forLanguageTag("es-AR"))
                        .param("from", "1990-01-01").param("to", "1990-01-31"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ordersReceived").value(0))
                .andExpect(jsonPath("$.salesByCurrency").isEmpty())
                .andExpect(jsonPath("$.comparison.metrics[0].delta").value(0));
        http.perform(get(report + "/rankings").header(AUTH, admin.token()).param("from", "2026-01-01").param("to", "2026-01-31")
                        .param("branchId", caseros.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.consumption").isEmpty()).andExpect(jsonPath("$.sales").isEmpty())
                .andExpect(jsonPath("$.salesTotalsByCurrency[*].amount", org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.comparesEqualTo(0))));
    }

    private ResultActions guardar(Cuenta actor, Cuenta empleado, String numero, String observaciones) throws Exception {
        return http.perform(put(empleado.path() + "/legajo").header(AUTH, actor.token()).contentType("application/json")
                .content("""
                        {"numeroLegajo":"%s","fechaIngreso":"2026-01-01","estadoLaboral":"ACTIVO","observaciones":"%s"}
                        """.formatted(numero, observaciones)));
    }

    private ResultActions licencia(Cuenta actor, String desde, String hasta) throws Exception {
        return http.perform(post(tecnico.path() + "/licencias").header(AUTH, actor.token()).contentType("application/json")
                .content("{\"tipoLicencia\":\"VACACIONES\",\"fechaInicio\":\"%s\",\"fechaFin\":\"%s\"}".formatted(desde, hasta)));
    }

    private ResultActions resolver(Cuenta actor, String licencia) throws Exception {
        return http.perform(patch(BASE + "/licencias/" + licencia + "/estado").header(AUTH, actor.token())
                .contentType("application/json").content("{\"estado\":\"APROBADA\"}"));
    }

    private ResultActions subir(Cuenta actor, byte[] bytes) throws Exception {
        return http.perform(multipart(tecnico.path() + "/adjuntos")
                .file(new MockMultipartFile("archivo", "../../contrato.pdf", "application/pdf", bytes))
                .header(AUTH, actor.token()).param("tipoDocumento", "CONTRATO"));
    }

    private String id(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsByteArray()).get("id").asText();
    }

    private void sucursal(UUID id, String nombre) {
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now())
                """, id, organizacion, id.toString().substring(0, 12), nombre);
    }

    private Cuenta cuenta(UUID sucursal, String rol) {
        UUID persona = UUID.randomUUID();
        UUID empleado = sucursal == null ? null : UUID.randomUUID();
        UUID usuario = UUID.randomUUID();
        String tag = persona.toString().substring(0, 12);
        jdbc.update("""
                INSERT INTO dimension_tech.personas (id, nombres, apellidos, tipo_documento, numero_documento,
                    pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Prueba', 'RRHH', 'OTRO', ?, 'AR', 'activo', now(), now())
                """, persona, tag);
        if (empleado != null) {
            jdbc.update("""
                    INSERT INTO dimension_tech.empleados (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
                    VALUES (?, ?, ?, current_date, 'ACTIVO', now())
                    """, empleado, persona, tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.asignaciones_laborales (empleado_id, sucursal_id, area_id, puesto_id, vigente_desde)
                    VALUES (?, ?, ?, ?, (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
                    """, empleado, sucursal, area, puesto);
        }
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                    mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, ?, 'HASH-SINTETICO', 'ACTIVO', false, now(), now())
                """, usuario, persona, empleado, tag + "@example.invalid");
        if (sucursal != null) {
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_sucursal_asignaciones (id, usuario_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (gen_random_uuid(), ?, ?, ?, now())
                    """, usuario, sucursal, usuario);
        }
        if (rol != null) {
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles (usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                    SELECT ?, id, ?, ?, now() FROM dimension_tech.roles WHERE codigo = ?
                    """, usuario, sucursal, usuario, rol);
        }
        String token = tokens.generate();
        jdbc.update("""
                INSERT INTO dimension_tech.sesiones (usuario_id, token_hash, creada_en, expira_en, ultima_actividad_en)
                VALUES (?, ?, now(), now() + interval '30 minutes', now())
                """, usuario, tokens.digest(token));
        return new Cuenta(persona, empleado, usuario, "Bearer " + token);
    }

    private record Cuenta(UUID persona, UUID empleado, UUID usuario, String token) {
        String path() { return BASE + "/empleados/" + empleado; }
    }
}

package ar.com.dimensiontech.gestion.integrations.arca;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Administrative, non-secret fiscal configuration for this installed database. */
@Service
public class ArcaInstallationConfigurationService {
    private final JdbcTemplate jdbc;

    public ArcaInstallationConfigurationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Configuration get() {
        List<Configuration> rows = jdbc.query("""
                SELECT cuit_emisor, razon_social, condicion_iva, punto_venta,
                       domicilio_fiscal, ambiente, certificado_numero_serie,
                       certificado_valido_hasta, certificado_verificado,
                       clave_verificada, wsaa_verificado, wsfev1_verificado,
                       estado, emision_habilitada, ultima_verificacion_en,
                       (certificado_pendiente_secret_ref IS NOT NULL) AS renovacion_pendiente,
                       certificado_pendiente_numero_serie, certificado_pendiente_valido_hasta
                  FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1
                """, (rs, n) -> new Configuration(
                rs.getString("cuit_emisor"), rs.getString("razon_social"),
                rs.getString("condicion_iva"), (Integer) rs.getObject("punto_venta"),
                rs.getString("domicilio_fiscal"), rs.getString("ambiente"),
                rs.getString("certificado_numero_serie"),
                rs.getObject("certificado_valido_hasta", java.time.OffsetDateTime.class),
                rs.getBoolean("certificado_verificado"), rs.getBoolean("clave_verificada"),
                rs.getBoolean("wsaa_verificado"), rs.getBoolean("wsfev1_verificado"),
                rs.getString("estado"), rs.getBoolean("emision_habilitada"),
                rs.getObject("ultima_verificacion_en", java.time.OffsetDateTime.class),
                rs.getBoolean("renovacion_pendiente"), rs.getString("certificado_pendiente_numero_serie"),
                rs.getObject("certificado_pendiente_valido_hasta", java.time.OffsetDateTime.class)));
        return rows.isEmpty() ? Configuration.empty() : rows.get(0);
    }

    @org.springframework.transaction.annotation.Transactional
    public Configuration save(UpdateCommand command) {
        validate(command);
        jdbc.execute("SELECT pg_advisory_xact_lock(104, 2)");
        var previous = jdbc.query("""
                SELECT ambiente, emision_habilitada, cuit_emisor, punto_venta FROM dimension_tech.arca_instalacion_configuracion
                WHERE id = 1 FOR UPDATE
                """, (rs, row) -> new EnvironmentState(rs.getString(1), rs.getBoolean(2), rs.getString(3), (Integer) rs.getObject(4)));
        String environment = command.ambiente() != null ? command.ambiente()
                : previous.isEmpty() ? "HOMOLOGACION" : previous.getFirst().name();
        if (!previous.isEmpty() && (!environment.equals(previous.getFirst().name())
                || !java.util.Objects.equals(command.cuitEmisor().strip(), previous.getFirst().cuit())
                || !java.util.Objects.equals(command.puntoVenta(), previous.getFirst().point()))) {
            if (previous.getFirst().enabled() || Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT 1 FROM dimension_tech.comprobantes_fiscales
                    WHERE estado IN ('PENDIENTE','ENVIANDO','INCIERTA'))
                    """, Boolean.class))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Desactivá ARCA y resolvé las solicitudes fiscales pendientes antes de cambiar el entorno, CUIT o punto de venta");
            }
        }
        jdbc.update("""
                INSERT INTO dimension_tech.arca_instalacion_configuracion
                    (id, cuit_emisor, razon_social, condicion_iva, punto_venta,
                     domicilio_fiscal, ambiente, estado, emision_habilitada, actualizado_en)
                VALUES (1, ?, ?, ?, ?, ?, ?, 'PENDIENTE_VERIFICACION', FALSE, now())
                ON CONFLICT (id) DO UPDATE SET
                    cuit_emisor = EXCLUDED.cuit_emisor,
                    razon_social = EXCLUDED.razon_social,
                    condicion_iva = EXCLUDED.condicion_iva,
                    punto_venta = EXCLUDED.punto_venta,
                    domicilio_fiscal = EXCLUDED.domicilio_fiscal,
                    ambiente = EXCLUDED.ambiente,
                    certificado_verificado = FALSE,
                    clave_verificada = FALSE,
                    wsaa_verificado = FALSE,
                    wsfev1_verificado = FALSE,
                    estado = 'PENDIENTE_VERIFICACION',
                    emision_habilitada = FALSE,
                    ultima_verificacion_en = NULL,
                    actualizado_en = now()
                """, command.cuitEmisor().trim(), command.razonSocial().trim(),
                command.condicionIva().trim(), command.puntoVenta(),
                command.domicilioFiscal().trim(), environment);
        jdbc.update("""
                INSERT INTO dimension_tech.arca_configuracion_auditoria
                    (evento, resultado, codigo_correlacion, detalle_saneado)
                VALUES ('DATOS_FISCALES_GUARDADOS', 'OK', gen_random_uuid(),
                        'Se actualizaron datos fiscales; verificaciones reiniciadas')
                """);
        return get();
    }

    private void validate(UpdateCommand c) {
        if (c == null || c.cuitEmisor() == null || !c.cuitEmisor().trim().matches("[0-9]{11}")
                || c.razonSocial() == null || c.razonSocial().isBlank() || c.razonSocial().length() > 160
                || c.condicionIva() == null || c.condicionIva().isBlank() || c.condicionIva().length() > 40
                || c.puntoVenta() == null || c.puntoVenta() < 1 || c.puntoVenta() > 99998
                || c.domicilioFiscal() == null || c.domicilioFiscal().isBlank()
                || c.domicilioFiscal().length() > 240
                || (c.ambiente() != null && !java.util.Set.of("HOMOLOGACION", "PRODUCCION").contains(c.ambiente()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Revisá CUIT, razón social, condición de IVA, punto de venta y domicilio fiscal");
        }
    }

    private record EnvironmentState(String name, boolean enabled, String cuit, Integer point) {}

    public record UpdateCommand(String cuitEmisor, String razonSocial, String condicionIva,
            Integer puntoVenta, String domicilioFiscal, String ambiente) {
        public UpdateCommand(String cuitEmisor, String razonSocial, String condicionIva, Integer puntoVenta, String domicilioFiscal) {
            this(cuitEmisor, razonSocial, condicionIva, puntoVenta, domicilioFiscal, null);
        }
    }

    public record Configuration(String cuitEmisor, String razonSocial, String condicionIva,
            Integer puntoVenta, String domicilioFiscal, String ambiente,
            String certificadoNumeroSerie, java.time.OffsetDateTime certificadoValidoHasta,
            boolean certificadoVerificado, boolean claveVerificada, boolean wsaaVerificado,
            boolean wsfev1Verificado, String estado, boolean emisionHabilitada,
            java.time.OffsetDateTime ultimaVerificacionEn, boolean renovacionPendiente,
            String certificadoPendienteNumeroSerie, java.time.OffsetDateTime certificadoPendienteValidoHasta) {
        static Configuration empty() {
            return new Configuration(null, null, null, null, null, "HOMOLOGACION",
                    null, null, false, false, false, false, "INCOMPLETA", false, null, false, null, null);
        }
    }
}

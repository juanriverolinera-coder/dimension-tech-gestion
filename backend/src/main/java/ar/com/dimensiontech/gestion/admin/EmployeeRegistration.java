package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.admin.AdministrationController.CreateEmployeeRequest;
import ar.com.dimensiontech.gestion.admin.AdministrationController.EmployeeCreated;
import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EmployeeRegistration {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public EmployeeRegistration(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public EmployeeCreated create(SessionUser actor, CreateEmployeeRequest request) {
        return create(actor, request, true);
    }

    @Transactional
    public EmployeeCreated create(SessionUser actor, CreateEmployeeRequest request, boolean requierePerfil) {
        auth.requireAdministrator(actor);
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();
        String documentNumber = request.documentNumber().replaceAll("[^0-9]", "");
        if (!documentNumber.matches("\\d{7,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El DNI debe contener entre 7 y 9 dígitos");
        }
        String employeeCode = request.employeeCode().trim().toUpperCase(Locale.ROOT);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "empleado-dni:" + documentNumber);
        Integer duplicateDocument = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.personas
                 WHERE tipo_documento = 'DNI' AND numero_documento = ? AND pais_documento = 'AR'
                """, Integer.class, documentNumber);
        Integer duplicateCode = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.empleados WHERE upper(legajo) = upper(?)
                """, Integer.class, employeeCode);
        if (duplicateDocument != null && duplicateDocument > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una persona con ese DNI");
        }
        if (duplicateCode != null && duplicateCode > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El legajo ya está utilizado");
        }
        UUID personId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
                     email_principal, telefono_principal, estado, creado_en, actualizado_en,
                     creado_por, actualizado_por)
                VALUES (?, ?, ?, 'DNI', ?, 'AR', ?, ?, 'ACTIVO', ?, ?, ?, ?)
                """, personId, firstName, lastName, documentNumber,
                blankToNull(request.email()), blankToNull(request.phone()),
                java.sql.Timestamp.from(now), java.sql.Timestamp.from(now), actor.userId(), actor.userId());
        LocalDate hireDate = request.hireDate() == null
                ? LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")) : request.hireDate();
        jdbc.update("""
                INSERT INTO dimension_tech.empleados
                    (id, persona_id, legajo, fecha_ingreso, estado_laboral, tipo_contratacion, creado_en)
                VALUES (?, ?, ?, ?, 'ACTIVO', 'EMPLEADO', ?)
                """, employeeId, personId, employeeCode, java.sql.Date.valueOf(hireDate), java.sql.Timestamp.from(now));
        auth.assignEmployeeAtHire(actor, employeeId, request.branchId(), request.positionId(), hireDate, requierePerfil);
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, motivo, ocurrido_en)
                VALUES (?, ?, 'EMPLEADO_CREADO', 'ADMINISTRACION', 'empleados', ?, 'EXITO', ?, now())
                """, UUID.randomUUID(), actor.userId(), employeeId, employeeCode);
        return new EmployeeCreated(employeeId, personId, employeeCode, firstName + " " + lastName, "ACTIVO");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

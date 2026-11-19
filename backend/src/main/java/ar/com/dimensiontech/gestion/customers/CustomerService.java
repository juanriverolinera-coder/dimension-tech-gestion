package ar.com.dimensiontech.gestion.customers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CustomerService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public CustomerService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public Customer create(SessionUser actor, CreateCustomer command) {
        auth.requirePermission(actor, "clientes.crear", null);
        validate(command);
        UUID personId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        String code = "CLI-" + customerId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        String country = command.documentCountry() == null ? "AR" : command.documentCountry().trim().toUpperCase(java.util.Locale.ROOT);
        String email = blankToNull(command.email());
        String phone = blankToNull(command.phone());
        Integer duplicateDocument = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.personas
                 WHERE upper(tipo_documento) = upper(?)
                   AND numero_documento = ? AND pais_documento = ?
                """, Integer.class, command.documentType().trim(), command.documentNumber().trim(), country);
        if (duplicateDocument != null && duplicateDocument > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una persona con ese documento");
        }

        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
                     email_principal, telefono_principal, estado, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVO', now(), now())
                """, personId, command.firstName().trim(), command.lastName().trim(),
                command.documentType().trim().toUpperCase(java.util.Locale.ROOT),
                command.documentNumber().trim(), country, email, phone);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria,
                     limite_credito, moneda_credito, plazo_credito_dias,
                     requiere_aprobacion_credito, estado, creado_en, actualizado_en, creado_por)
                VALUES (?, ?, ?, 'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, false, 'ACTIVO', now(), now(), ?)
                """, customerId, personId, code, actor.userId());
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'CLIENTE_CREADO', 'CLIENTES', 'clientes', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor.userId(), customerId);
        return new Customer(customerId, code, command.firstName().trim(), command.lastName().trim(),
                command.documentType().trim().toUpperCase(java.util.Locale.ROOT),
                command.documentNumber().trim(), email, phone, "ACTIVO");
    }

    @Transactional
    public Customer update(SessionUser actor, UUID customerId, CreateCustomer command) {
        auth.requirePermission(actor, "clientes.editar", null);
        validate(command);
        UUID personId;
        List<UUID> people = jdbc.query("""
                SELECT persona_id FROM dimension_tech.clientes
                 WHERE id = ? AND upper(estado) <> 'ELIMINADO'
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), customerId);
        if (people.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        personId = people.get(0);
        String country = command.documentCountry() == null ? "AR" : command.documentCountry().trim().toUpperCase(java.util.Locale.ROOT);
        Integer duplicateDocument = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.personas
                 WHERE id <> ? AND upper(tipo_documento) = upper(?)
                   AND numero_documento = ? AND pais_documento = ?
                """, Integer.class, personId, command.documentType().trim(),
                command.documentNumber().trim(), country);
        if (duplicateDocument != null && duplicateDocument > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe otra persona con ese documento");
        }
        jdbc.update("""
                UPDATE dimension_tech.personas
                   SET nombres = ?, apellidos = ?, tipo_documento = ?, numero_documento = ?,
                       pais_documento = ?, email_principal = ?, telefono_principal = ?,
                       actualizado_en = now()
                 WHERE id = ?
                """, command.firstName().trim(), command.lastName().trim(),
                command.documentType().trim().toUpperCase(java.util.Locale.ROOT),
                command.documentNumber().trim(), country, blankToNull(command.email()),
                blankToNull(command.phone()), personId);
        jdbc.update("UPDATE dimension_tech.clientes SET actualizado_en = now() WHERE id = ?", customerId);
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'CLIENTE_ACTUALIZADO', 'CLIENTES', 'clientes', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor.userId(), customerId);
        return findById(customerId);
    }

    @Transactional(readOnly = true)
    public List<Customer> list(SessionUser actor, String search, int limit) {
        auth.requirePermission(actor, "clientes.ver", null);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String term = search == null ? "" : search.trim();
        return jdbc.query("""
                SELECT c.id, c.codigo_cliente, p.nombres, p.apellidos, p.tipo_documento,
                       p.numero_documento, p.email_principal, p.telefono_principal, c.estado
                  FROM dimension_tech.clientes c
                  JOIN dimension_tech.personas p ON p.id = c.persona_id
                 WHERE upper(c.estado) <> 'ELIMINADO'
                   AND (? = '' OR p.nombres ILIKE '%' || ? || '%'
                        OR p.apellidos ILIKE '%' || ? || '%'
                        OR p.numero_documento ILIKE '%' || ? || '%'
                        OR COALESCE(p.telefono_principal, '') ILIKE '%' || ? || '%'
                        OR c.codigo_cliente ILIKE '%' || ? || '%')
                 ORDER BY p.apellidos, p.nombres
                 LIMIT ?
                """, (rs, row) -> new Customer(
                    rs.getObject("id", UUID.class), rs.getString("codigo_cliente"),
                    rs.getString("nombres"), rs.getString("apellidos"),
                    rs.getString("tipo_documento"), rs.getString("numero_documento"),
                    rs.getString("email_principal"), rs.getString("telefono_principal"),
                    rs.getString("estado")),
                term, term, term, term, term, term, safeLimit);
    }

    @Transactional(readOnly = true)
    public Customer get(SessionUser actor, UUID customerId) {
        auth.requirePermission(actor, "clientes.ver", null);
        List<Customer> rows = jdbc.query("""
                SELECT c.id, c.codigo_cliente, p.nombres, p.apellidos, p.tipo_documento,
                       p.numero_documento, p.email_principal, p.telefono_principal, c.estado
                  FROM dimension_tech.clientes c
                  JOIN dimension_tech.personas p ON p.id = c.persona_id
                 WHERE c.id = ?
                """, (rs, row) -> new Customer(
                    rs.getObject("id", UUID.class), rs.getString("codigo_cliente"),
                    rs.getString("nombres"), rs.getString("apellidos"),
                    rs.getString("tipo_documento"), rs.getString("numero_documento"),
                    rs.getString("email_principal"), rs.getString("telefono_principal"),
                    rs.getString("estado")), customerId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        return rows.get(0);
    }

    private Customer findById(UUID customerId) {
        List<Customer> rows = jdbc.query("""
                SELECT c.id, c.codigo_cliente, p.nombres, p.apellidos, p.tipo_documento,
                       p.numero_documento, p.email_principal, p.telefono_principal, c.estado
                  FROM dimension_tech.clientes c
                  JOIN dimension_tech.personas p ON p.id = c.persona_id
                 WHERE c.id = ?
                """, (rs, row) -> new Customer(
                    rs.getObject("id", UUID.class), rs.getString("codigo_cliente"),
                    rs.getString("nombres"), rs.getString("apellidos"),
                    rs.getString("tipo_documento"), rs.getString("numero_documento"),
                    rs.getString("email_principal"), rs.getString("telefono_principal"),
                    rs.getString("estado")), customerId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        return rows.get(0);
    }

    private void validate(CreateCustomer c) {
        if (c == null || blank(c.firstName()) || blank(c.lastName()) || blank(c.documentType())
                || blank(c.documentNumber())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Nombre, apellido, tipo y número de documento son obligatorios");
        }
        if (c.firstName().length() > 120 || c.lastName().length() > 120
                || c.documentType().length() > 16 || c.documentNumber().length() > 32) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uno o más datos exceden el largo permitido");
        }
        if (c.documentCountry() != null && c.documentCountry().trim().length() != 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El país del documento debe usar código ISO de dos letras");
        }
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    public record CreateCustomer(String firstName, String lastName, String documentType,
                                 String documentNumber, String documentCountry, String email, String phone) {}
    public record Customer(UUID id, String code, String firstName, String lastName,
                           String documentType, String documentNumber, String email,
                           String phone, String status) {}
}

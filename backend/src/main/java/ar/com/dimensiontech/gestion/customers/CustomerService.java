package ar.com.dimensiontech.gestion.customers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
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
        lockDocument(command.documentType().trim().toUpperCase(java.util.Locale.ROOT), command.documentNumber().trim(), country);
        Integer duplicateDocument = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.personas
                 WHERE upper(tipo_documento) = upper(?)
                   AND numero_documento = ? AND pais_documento = ?
                """, Integer.class, command.documentType().trim(), command.documentNumber().trim(), country);
        if (duplicateDocument != null && duplicateDocument > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un cliente registrado con ese número de documento");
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
        List<UUID> personIds = jdbc.query("""
                SELECT persona_id FROM dimension_tech.clientes
                 WHERE id = ? AND upper(estado) <> 'ELIMINADO'
                 FOR UPDATE
                """, (rs, row) -> rs.getObject("persona_id", UUID.class), customerId);
        if (personIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        }
        UUID personId = personIds.get(0);
        String country = command.documentCountry() == null ? "AR"
                : command.documentCountry().trim().toUpperCase(java.util.Locale.ROOT);
        String documentType = command.documentType().trim().toUpperCase(java.util.Locale.ROOT);
        String documentNumber = command.documentNumber().trim();
        lockDocument(documentType, documentNumber, country);
        Integer duplicateDocument = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.personas
                 WHERE id <> ?
                   AND upper(tipo_documento) = upper(?)
                   AND numero_documento = ? AND pais_documento = ?
                """, Integer.class, personId, documentType, documentNumber, country);
        if (duplicateDocument != null && duplicateDocument > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un cliente registrado con ese número de documento");
        }
        String email = blankToNull(command.email());
        String phone = blankToNull(command.phone());
        jdbc.update("""
                UPDATE dimension_tech.personas
                   SET nombres = ?, apellidos = ?, tipo_documento = ?, numero_documento = ?,
                       pais_documento = ?, email_principal = ?, telefono_principal = ?, actualizado_en = now()
                 WHERE id = ?
                """, command.firstName().trim(), command.lastName().trim(), documentType,
                documentNumber, country, email, phone, personId);
        touchAndAuditCustomer(actor, customerId);
        CustomerMetadata metadata = jdbc.queryForObject("""
                SELECT codigo_cliente, estado FROM dimension_tech.clientes WHERE id = ?
                """, (rs, row) -> new CustomerMetadata(
                    rs.getString("codigo_cliente"), rs.getString("estado")), customerId);
        return new Customer(customerId, metadata.code(), command.firstName().trim(), command.lastName().trim(),
                documentType, documentNumber, email, phone, metadata.status());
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
                 WHERE c.codigo_cliente <> 'SISTEMA-CF' AND upper(c.estado) <> 'ELIMINADO'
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
                 WHERE c.id = ? AND upper(c.estado) <> 'ELIMINADO'
                """, (rs, row) -> new Customer(
                    rs.getObject("id", UUID.class), rs.getString("codigo_cliente"),
                    rs.getString("nombres"), rs.getString("apellidos"),
                    rs.getString("tipo_documento"), rs.getString("numero_documento"),
                    rs.getString("email_principal"), rs.getString("telefono_principal"),
                    rs.getString("estado")), customerId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public CustomerDetail detail(SessionUser actor, UUID customerId) {
        Customer customer = get(actor, customerId);
        ContactDetails contact = jdbc.queryForObject("""
                SELECT p.pais_documento, p.observaciones
                  FROM dimension_tech.clientes c JOIN dimension_tech.personas p ON p.id = c.persona_id
                 WHERE c.id = ?
                """, (rs, row) -> new ContactDetails(rs.getString(1), rs.getString(2)), customerId);
        List<UUID> branches = jdbc.query("""
                SELECT DISTINCT sucursal_id FROM dimension_tech.ordenes WHERE cliente_id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), customerId).stream()
                .filter(Objects::nonNull)
                .filter(branch -> canViewOrders(actor, branch))
                .toList();
        List<CustomerOrder> orders = branches.isEmpty() ? List.of() : new NamedParameterJdbcTemplate(jdbc).query("""
                SELECT o.id, o.numero_orden, o.fecha_recepcion, eo.nombre AS estado,
                       o.equipo_id, concat_ws(' ', b.nombre, COALESCE(m.nombre, e.fabricante_modelo_texto)) AS equipo
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                  JOIN dimension_tech.equipos e ON e.id = o.equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                 WHERE o.cliente_id = :customerId AND o.sucursal_id IN (:branches)
                 ORDER BY o.fecha_recepcion DESC, o.id
                """, Map.of("customerId", customerId, "branches", branches),
                (rs, row) -> new CustomerOrder(rs.getObject("id", UUID.class), rs.getString("numero_orden"),
                    rs.getTimestamp("fecha_recepcion").toInstant(), rs.getString("estado"),
                    new CustomerEquipment(rs.getObject("equipo_id", UUID.class), rs.getString("equipo"))));
        List<CustomerEquipment> registered = jdbc.query("""
                SELECT e.id, concat_ws(' ', b.nombre, COALESCE(m.nombre, e.fabricante_modelo_texto)) AS nombre
                  FROM dimension_tech.clientes_equipos ce
                  JOIN dimension_tech.equipos e ON e.id = ce.equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                 WHERE ce.cliente_id = ? ORDER BY nombre, e.id
                """, (rs, row) -> new CustomerEquipment(rs.getObject(1, UUID.class), rs.getString(2)), customerId);
        List<CustomerEquipment> equipment = java.util.stream.Stream.concat(registered.stream(),
                orders.stream().map(CustomerOrder::equipment)).distinct().toList();
        return new CustomerDetail(customer, contact.documentCountry(), contact.notes(), equipment, orders);
    }

    @Transactional
    public void updateProfile(SessionUser actor, UUID customerId, UpdateProfile profile) {
        auth.requirePermission(actor, "clientes.editar", null);
        List<UUID> people = jdbc.query("""
                SELECT persona_id FROM dimension_tech.clientes
                 WHERE id = ? AND persona_id IS NOT NULL AND upper(estado) <> 'ELIMINADO'
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), customerId);
        if (people.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        }
        jdbc.update("""
                UPDATE dimension_tech.personas
                   SET nombres = ?, apellidos = ?, email_principal = ?, telefono_principal = ?,
                       observaciones = ?, actualizado_en = now()
                 WHERE id = ?
                """, profile.firstName().trim(), profile.lastName().trim(), blankToNull(profile.email()),
                blankToNull(profile.phone()), blankToNull(profile.notes()), people.getFirst());
        touchAndAuditCustomer(actor, customerId);
    }

    private void touchAndAuditCustomer(SessionUser actor, UUID customerId) {
        jdbc.update("""
                UPDATE dimension_tech.clientes SET actualizado_en = now()
                 WHERE id = ?
                """, customerId);
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'CLIENTE_ACTUALIZADO', 'CLIENTES', 'clientes', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor.userId(), customerId);
    }

    private boolean canViewOrders(SessionUser actor, UUID branch) {
        try {
            return auth.effectivePermissions(actor, branch).contains("ordenes.ver");
        } catch (ResponseStatusException error) {
            if (error.getStatusCode() == HttpStatus.FORBIDDEN) return false;
            throw error;
        }
    }

    private void lockDocument(String type, String number, String country) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null,
                type + ":" + number + ":" + country);
    }

    private record ContactDetails(String documentCountry, String notes) {}
    public record UpdateProfile(String firstName, String lastName, String email, String phone, String notes) {}
    public record CustomerEquipment(UUID id, String name) {}
    public record CustomerOrder(UUID id, String number, Instant receivedAt, String status, CustomerEquipment equipment) {}
    public record CustomerDetail(Customer customer, String documentCountry, String notes,
                                 List<CustomerEquipment> equipment, List<CustomerOrder> orders) {}

    private record CustomerMetadata(String code, String status) {}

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

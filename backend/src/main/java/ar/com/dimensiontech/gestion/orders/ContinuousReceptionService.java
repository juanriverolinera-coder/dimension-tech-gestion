package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.customers.CustomerService;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ContinuousReceptionService {
    private static final String ASSOCIATIONS = """
            WITH asociados AS (
                SELECT cliente_id, equipo_id FROM dimension_tech.recepcion_cliente_equipos WHERE sucursal_id = :branch
                UNION
                SELECT cliente_id, equipo_id FROM dimension_tech.ordenes WHERE sucursal_id = :branch
            )
            """;

    private final NamedParameterJdbcTemplate jdbc;
    private final AuthService auth;
    private final CustomerService customers;
    private final EquipmentService equipment;

    public ContinuousReceptionService(NamedParameterJdbcTemplate jdbc, AuthService auth,
                                      CustomerService customers, EquipmentService equipment) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.customers = customers;
        this.equipment = equipment;
    }

    @Transactional(readOnly = true)
    public List<Match> search(SessionUser actor, UUID branch, String query) {
        requireBranch(actor, branch, "clientes.ver", "equipos.ver", "ordenes.ver");
        String text = query.strip().toLowerCase(Locale.ROOT);
        String key = text.replaceAll("[\\s-]", "");
        if (text.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La búsqueda admite hasta 120 caracteres");
        }
        if (key.length() < 2) return List.of();
        var matches = jdbc.query(ASSOCIATIONS + """
                SELECT c.id, c.codigo_cliente, p.nombres, p.apellidos, p.tipo_documento,
                       p.numero_documento, p.email_principal, p.telefono_principal, c.estado
                  FROM dimension_tech.clientes c
                  JOIN dimension_tech.personas p ON p.id = c.persona_id
                 WHERE upper(c.estado) = 'ACTIVO'
                   AND (strpos(lower(regexp_replace(concat_ws(' ', p.nombres, p.apellidos), '[[:space:]-]', '', 'g')), :key) > 0
                     OR strpos(lower(regexp_replace(concat_ws(' ', p.apellidos, p.nombres), '[[:space:]-]', '', 'g')), :key) > 0
                     OR strpos(lower(regexp_replace(p.numero_documento, '[[:space:]-]', '', 'g')), :key) > 0
                     OR strpos(lower(regexp_replace(p.telefono_principal, '[[:space:]-]', '', 'g')), :key) > 0
                     OR EXISTS (SELECT 1 FROM asociados a JOIN dimension_tech.equipos e ON e.id = a.equipo_id
                                WHERE a.cliente_id = c.id
                                  AND strpos(lower(regexp_replace(e.numero_serie, '[[:space:]-]', '', 'g')), :key) > 0))
                 ORDER BY p.apellidos, p.nombres, c.id
                 LIMIT 20
                """, Map.of("branch", branch, "key", key),
                (rs, row) -> new CustomerService.Customer(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getString(7), rs.getString(8), rs.getString(9)));
        if (matches.isEmpty()) return List.of();
        var parameters = Map.of("branch", branch, "ids", matches.stream().map(CustomerService.Customer::id).toList());
        var devices = jdbc.query(ASSOCIATIONS + """
                SELECT a.cliente_id, e.id, concat_ws(' ', b.nombre, coalesce(m.nombre, e.fabricante_modelo_texto)),
                       e.numero_serie
                  FROM asociados a JOIN dimension_tech.equipos e ON e.id = a.equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                 WHERE a.cliente_id IN (:ids)
                 ORDER BY 3, e.id
                """, parameters, (rs, row) -> Map.entry(rs.getObject(1, UUID.class),
                    new Device(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4))));
        var orders = jdbc.query("""
                SELECT cliente_id, id, numero_orden, fecha_recepcion, estado
                  FROM (
                    SELECT o.cliente_id, o.id, o.numero_orden, o.fecha_recepcion, s.nombre AS estado,
                           row_number() OVER (PARTITION BY o.cliente_id ORDER BY o.fecha_recepcion DESC, o.id) AS posicion
                      FROM dimension_tech.ordenes o JOIN dimension_tech.estados_orden s ON s.id = o.estado_orden_id
                     WHERE o.sucursal_id = :branch AND o.cliente_id IN (:ids)
                  ) recientes WHERE posicion <= 5 ORDER BY posicion
                """, parameters, (rs, row) -> Map.entry(rs.getObject(1, UUID.class),
                    new RecentOrder(rs.getObject(2, UUID.class), rs.getString(3),
                            rs.getTimestamp(4).toInstant(), rs.getString(5))));
        return matches.stream().map(customer -> new Match(customer,
                devices.stream().filter(entry -> entry.getKey().equals(customer.id())).map(Map.Entry::getValue).toList(),
                orders.stream().filter(entry -> entry.getKey().equals(customer.id())).map(Map.Entry::getValue).toList()))
                .toList();
    }

    @Transactional
    public Selection register(SessionUser actor, Registration request) {
        UUID branch = request.branchId();
        requireBranch(actor, branch, "clientes.ver", "equipos.crear", "ordenes.crear");
        if ((request.customerId() == null) == (request.customer() == null) || request.equipment() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Seleccioná un cliente o ingresá sus datos y completá los datos del equipo");
        }
        var deviceData = request.equipment();
        if (tooLong(deviceData.manufacturerModel(), 160) || tooLong(deviceData.serialNumber(), 100)
                || tooLong(deviceData.color(), 48) || tooLong(deviceData.capacity(), 32)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uno o más datos del equipo exceden el largo permitido");
        }
        CustomerService.Customer customer;
        if (request.customerId() == null) {
            auth.requirePermission(actor, "clientes.crear", branch);
            var data = request.customer();
            if (tooLong(data.phone(), 32) || tooLong(data.email(), 254)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El correo o el teléfono exceden el largo permitido");
            }
            customer = customers.create(actor, data);
        } else {
            customer = customers.get(actor, request.customerId());
            if (!"ACTIVO".equalsIgnoreCase(customer.status())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "El cliente seleccionado no está activo");
            }
        }
        var device = equipment.create(actor, deviceData);
        jdbc.update("""
                INSERT INTO dimension_tech.recepcion_cliente_equipos (sucursal_id, cliente_id, equipo_id, creado_por)
                VALUES (:branch, :customer, :device, :actor)
                """, Map.of("branch", branch, "customer", customer.id(), "device", device.id(), "actor", actor.userId()));
        String model = device.modelName() == null ? device.manufacturerModel() : device.modelName();
        return new Selection(branch, customer, new Device(device.id(),
                model == null ? device.brandName() : device.brandName() + " " + model, device.serialNumber()));
    }

    private boolean tooLong(String value, int limit) {
        return value != null && value.strip().length() > limit;
    }

    private void requireBranch(SessionUser actor, UUID branch, String... permissions) {
        var context = auth.workContext(actor);
        if (branch == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná una sucursal");
        }
        if (!context.isAdministrator() && !branch.equals(context.branchId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La sucursal no corresponde a tu sesión");
        }
        for (String permission : permissions) auth.requirePermission(actor, permission, branch);
        if (context.isAdministrator() && !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.sucursales
                                WHERE id = :branch AND upper(estado) IN ('ACTIVO', 'ACTIVA'))
                """, Map.of("branch", branch), Boolean.class))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal activa no encontrada");
        }
    }

    public record Registration(UUID branchId, UUID customerId, CustomerService.CreateCustomer customer,
                               EquipmentService.CreateEquipment equipment) {}
    public record Device(UUID id, String name, String serialNumber) {}
    public record RecentOrder(UUID id, String number, Instant receivedAt, String status) {}
    public record Match(CustomerService.Customer customer, List<Device> equipment, List<RecentOrder> orders) {}
    public record Selection(UUID branchId, CustomerService.Customer customer, Device equipment) {}
}

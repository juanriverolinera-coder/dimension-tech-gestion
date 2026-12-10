package ar.com.dimensiontech.gestion.orders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.customers.CustomerService;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
        "spring.datasource.url=${SCHEMA_TEST_DB_URL}",
        "spring.datasource.username=${SCHEMA_TEST_DB_USER:postgres}",
        "spring.datasource.password=${SCHEMA_TEST_DB_PASSWORD:postgres}"
})
@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class ContinuousReceptionIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ContinuousReceptionService reception;
    @Autowired ContinuousReceptionController controller;
    @Autowired ObjectMapper json;
    @Autowired OrderService orders;
    @MockBean AuthService auth;

    @Test
    void registersAndFindsDevicesAndRollsBackCustomerOnDuplicateImei() throws Exception {
        UUID org = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        String tag = user.toString().substring(0, 8);
        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                """, org, "Organización A3 " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, 'Sucursal A3', 'principal', 'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now())
                """, branch, org, "A3-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Recepción', ?, 'OTRO', ?, 'AR', 'ACTIVO', now(), now())
                """, person, tag, "A3-" + tag);
        String email = tag + "@example.invalid";
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, email_login, hash_credencial, estado, mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, 'PRUEBA', 'activo', false, now(), now())
                """, user, person, email);
        jdbc.update("""
                INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
                VALUES (?, ?, 'Celular A3', false, 'activo')
                """, type, "A3-" + tag);
        jdbc.update("INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en) VALUES (?, ?, 'activa', now())",
                brand, "Marca A3 " + tag);

        var actor = new AuthService.SessionUser(UUID.randomUUID(), user, email, false);
        when(auth.authenticate("sesion-a3")).thenReturn(actor);
        when(auth.workContext(actor)).thenReturn(new AuthService.WorkContext(false, branch,
                "Sucursal A3", null, "Recepción", "RECEPCION", "Recepción", "Recepción"));
        var http = MockMvcBuilders.standaloneSetup(controller).build();
        var customer = new CustomerService.CreateCustomer("Celeste", "Paz " + tag, "DNI", "8300-1550", "AR", null, "11 8889-2345");
        var device = new EquipmentService.CreateEquipment(type, brand, null, "Modelo Z", null, null, "98765-43210 12345", null);
        String response = http.perform(post("/api/v1/reception/registrations").header("Authorization", "Bearer sesion-a3")
                .contentType("application/json").content(json.writeValueAsString(
                        new ContinuousReceptionService.Registration(branch, null, customer, device))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.branchId").value(branch.toString()))
                .andReturn().getResponse().getContentAsString();
        var selection = json.readValue(response, ContinuousReceptionService.Selection.class);
        for (String query : new String[]{"83001550", "1188892345", "Paz-" + tag + "   Celeste", "987654321012345"}) {
            http.perform(get("/api/v1/reception/search").header("Authorization", "Bearer sesion-a3")
                            .param("branchId", branch.toString()).param("q", query))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].customer.id").value(selection.customer().id().toString()))
                    .andExpect(jsonPath("$[0].equipment[0].id").value(selection.equipment().id().toString()))
                    .andExpect(jsonPath("$[0].orders").isEmpty());
        }
        var extra = new EquipmentService.CreateEquipment(type, brand, null, "Modelo Y", null, null, "AB-" + tag, null);
        reception.register(actor, new ContinuousReceptionService.Registration(branch, selection.customer().id(), null, extra));
        assertEquals(2, reception.search(actor, branch, "AB" + tag).getFirst().equipment().size());

        jdbc.update("""
                INSERT INTO dimension_tech.estados_orden (id, codigo, nombre, orden_visual, es_final, activo)
                VALUES (?, 'RECIBIDA', 'Recibida', 1, false, true) ON CONFLICT (codigo) DO NOTHING
                """, UUID.randomUUID());
        UUID status = jdbc.queryForObject("SELECT id FROM dimension_tech.estados_orden WHERE codigo = 'RECIBIDA'", UUID.class);
        var order = orders.create(actor, new OrderService.CreateOrder(branch, selection.customer().id(),
                selection.equipment().id(), status, "NORMAL", "MOSTRADOR", null, "No enciende", null,
                null, false, true, true, "RECEPCION-1", null), "recepcion-a3-" + tag);
        http.perform(get("/api/v1/reception/search").header("Authorization", "Bearer sesion-a3")
                        .param("branchId", branch.toString()).param("q", tag))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].orders[0].number").value(order.number()));
        http.perform(get("/api/v1/reception/search").header("Authorization", "Bearer sesion-a3")
                        .param("branchId", UUID.randomUUID().toString()).param("q", tag))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("La sucursal no corresponde a tu sesión"));

        var duplicateDni = new CustomerService.CreateCustomer("Otra", "Persona", "DNI", "83001550", "AR", null, null);
        assertEquals(409, assertThrows(ResponseStatusException.class, () -> reception.register(actor,
                new ContinuousReceptionService.Registration(branch, null, duplicateDni, extra))).getStatusCode().value());
        var newCustomer = new CustomerService.CreateCustomer("Nueva", "Persona", "DNI", "83001551", "AR", null, null);
        var duplicateImei = new EquipmentService.CreateEquipment(type, brand, null, "Modelo Z", null, null, "987654321012345", null);
        http.perform(post("/api/v1/reception/registrations").header("Authorization", "Bearer sesion-a3")
                        .contentType("application/json").content(json.writeValueAsString(
                                new ContinuousReceptionService.Registration(branch, null, newCustomer, duplicateImei))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Ya existe un equipo registrado con ese IMEI o número de serie."));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.personas WHERE numero_documento = ?", Integer.class, "83001551"));
        verify(auth, atLeastOnce()).requirePermission(actor, "ordenes.crear", branch);
        verify(auth, atLeastOnce()).requirePermission(actor, "ordenes.ver", branch);
    }
}

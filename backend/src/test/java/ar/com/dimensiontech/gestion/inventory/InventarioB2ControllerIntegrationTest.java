package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class InventarioB2ControllerIntegrationTest {
    private static final String BASE = "/api/v1/inventario";
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path fotos;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void fotosAutenticadasPermitenReemplazoYRechazanOtrosArchivos() {
        withDatabase((jdbc, http, fixture, token) -> {
            var product = alta(jdbc, http, fixture, token, "productos", """
                    "nombre":"Producto fotografiado", "categoriaComercial":"Mostrador"
                    """);
            String id = product.path("itemId").asText();
            String path = BASE + "/" + id + "/foto";
            String branch = fixture.branchId().toString();
            byte[] png = Base64.getDecoder().decode(
                    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jUioAAAAASUVORK5CYII=");
            http.perform(get(path).header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isNotFound());
            http.perform(multipart(org.springframework.http.HttpMethod.PUT, path)
                            .file(new org.springframework.mock.web.MockMultipartFile("foto", "producto.png", "image/png", png))
                            .header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isNoContent());
            http.perform(get(path).param("sucursalId", branch)).andExpect(status().isUnauthorized());
            http.perform(get(path).header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isOk()).andExpect(content().contentType("image/png"))
                    .andExpect(content().bytes(png));
            http.perform(multipart(org.springframework.http.HttpMethod.PUT, path)
                            .file(new org.springframework.mock.web.MockMultipartFile("foto", "falsa.png", "image/png", new byte[12]))
                            .header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isBadRequest());
            var jpg = new java.io.ByteArrayOutputStream();
            ImageIO.write(new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB), "JPEG", jpg);
            http.perform(multipart(org.springframework.http.HttpMethod.PUT, path)
                            .file(new org.springframework.mock.web.MockMultipartFile("foto", "producto.jpg", "image/jpeg", jpg.toByteArray()))
                            .header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isNoContent());
            http.perform(get(path).header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"))
                    .andExpect(content().bytes(jpg.toByteArray()));
        });
    }

    @Test
    void transfiereStockEntreDepositoYSalonSinCambiarElTotal() {
        withDatabase((jdbc, http, fixture, token) -> {
            var product = alta(jdbc, http, fixture, token, "productos", """
                    "nombre":"Producto con salón", "categoriaComercial":"Mostrador"
                    """);
            var path = BASE + "/" + product.get("itemId").asText() + "/transferencias-internas";
            String payload = """
                    {"sucursalId":"%s","depositoId":"%s","haciaSalon":%s,"cantidad":%d}
                    """;
            http.perform(post(path).header("Authorization", token).contentType("application/json")
                            .content(payload.formatted(fixture.branchId(), fixture.warehouseId(), true, 3)))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.stockSalon").value(3))
                    .andExpect(jsonPath("$.stockDeposito").value(2)).andExpect(jsonPath("$.stockDisponible").value(5));
            http.perform(post(path).header("Authorization", token).contentType("application/json")
                            .content(payload.formatted(fixture.branchId(), fixture.warehouseId(), true, 3)))
                    .andExpect(status().isConflict());
            http.perform(post(path).header("Authorization", token).contentType("application/json")
                            .content(payload.formatted(fixture.branchId(), fixture.warehouseId(), false, 2)))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.stockSalon").value(1))
                    .andExpect(jsonPath("$.stockDeposito").value(4));
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", fixture.branchId().toString())
                            .param("tipoItem", "PRODUCTO").param("q", "Producto con salón"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].stockSalon").value(1))
                    .andExpect(jsonPath("$.items[0].stockDeposito").value(4));
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.inventario_transferencias_internas WHERE producto_id = ?
                    """, Integer.class, UUID.fromString(product.get("itemId").asText())));
        });
    }

    @Test
    void altasPorRamaConBusquedaPaginadaYPrecios() {
        withDatabase((jdbc, http, fixture, token) -> {
            var part = alta(jdbc, http, fixture, token, "repuestos", """
                    "nombre":"Pantalla compatible", "descripcion":"Módulo con marco", "modeloCompatible":"Modelo B2-75",
                    "marcaDispositivo":"Marca CI", "calidadRepuesto":"OLED", "ubicacionGaveta":"A-12",
                    "stockMinimo":2, "costoUnitario":800.50, "monedaCosto":"ARS", "precioVentaArs":1000
                    """);
            var product = alta(jdbc, http, fixture, token, "productos", """
                    "nombre":"Funda de mostrador", "categoriaComercial":"Fundas",
                    "codigoBarrasFabricante":"BAR-FUNDA-CI", "precioVentaArs":600.50, "precioVentaUsd":2.25
                    """);
            assertTrue(part.get("sku").asText().matches("[A-Z]{3}-[0-9]{3,}"));
            http.perform(get(BASE + "/categorias").header("Authorization", token)
                            .param("sucursalId", fixture.branchId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[*].id",
                            org.hamcrest.Matchers.hasItem(categoria(jdbc, fixture).toString())));
            assertTrue(product.get("sku").asText().matches("FUN-[0-9]{3,}"));
            assertEquals(new java.math.BigDecimal("800.50"), jdbc.queryForObject("""
                    SELECT costo_unitario_snapshot FROM dimension_tech.inventario_movimientos
                     WHERE id = ?
                    """, java.math.BigDecimal.class, UUID.fromString(part.get("movimientoId").asText())));

            http.perform(get(BASE).header("Authorization", token).param("sucursalId", fixture.branchId().toString())
                            .param("depositoId", fixture.warehouseId().toString())
                            .param("tipoItem", "REPUESTO").param("q", "b2-75").param("size", "1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items[0].itemId").value(part.get("itemId").asText()))
                    .andExpect(jsonPath("$.items[0].descripcion").value("Módulo con marco"))
                    .andExpect(jsonPath("$.items[0].stockMinimo").value(2))
                    .andExpect(jsonPath("$.items[0].costoUnitario").value(800.5));
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", fixture.branchId().toString())
                            .param("tipoItem", "PRODUCTO").param("q", "BAR-FUNDA-CI"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].precioVentaArs").value(600.5))
                    .andExpect(jsonPath("$.items[0].precioVentaUsd").value(2.25));
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", fixture.branchId().toString())
                            .param("page", "10").param("size", "1").param("q", "BAR-FUNDA-CI"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items").isEmpty());
        });
    }

    @Test
    void cuarentenaDevolucionReingresoYBajaQuedanRegistrados() {
        withDatabase((jdbc, http, fixture, token) -> {
            var item = alta(jdbc, http, fixture, token, "productos", "\"nombre\":\"Cuarentena CI\"").get("itemId").asText();
            String path = BASE + "/" + item;
            String branch = fixture.branchId().toString();
            http.perform(post(path + "/cuarentena").header("Authorization", token).contentType("application/json")
                            .content("{\"sucursalId\":\"%s\",\"cantidad\":6,\"motivo\":\"Control\"}".formatted(branch)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("No hay suficiente stock disponible"));
            mover(http, path + "/cuarentena", token, branch, 2, "\"referenciaExterna\":\"ORD-100\"", 3, 2);
            mover(http, path + "/devoluciones", token, branch, 1, "\"referenciaExterna\":\"DEV-10\"", 3, 3);
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", branch)
                            .param("soloEnCuarentena", "true").param("depositoId", fixture.warehouseId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].stockCuarentena").value(3));
            mover(http, path + "/cuarentena/resolver", token, branch, 2, "\"aprobarReingreso\":true", 5, 1);
            mover(http, path + "/cuarentena/resolver", token, branch, 1, "\"aprobarReingreso\":false", 5, 0);
            http.perform(post(path + "/cuarentena/resolver").header("Authorization", token).contentType("application/json")
                            .content("""
                                    {"sucursalId":"%s","cantidad":1,"aprobarReingreso":true,"motivo":"Control"}
                                    """.formatted(branch)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("No hay suficiente stock en cuarentena"));

            JsonNode historico = json.readTree(http.perform(get(BASE + "/cuarentena/movimientos").header("Authorization", token)
                            .param("sucursalId", branch).param("itemId", item))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4))
                    .andReturn().getResponse().getContentAsByteArray()).get("items");
            var rows = historico.valueStream().toList();
            assertEquals(List.of("BAJA_RMA", "DEVOLUCION_CLIENTE", "ENVIO_CUARENTENA", "REINGRESO_APROBADO"),
                    rows.stream().map(row -> row.get("tipoMovimiento").asText()).sorted().toList());
            assertTrue(rows.stream().allMatch(row -> row.get("usuarioId").asText().equals(fixture.userId().toString())));
            assertTrue(rows.stream().anyMatch(row -> row.path("referenciaExterna").asText().equals("ORD-100")));
            assertTrue(rows.stream().allMatch(row -> row.hasNonNull("creadoEn") && row.path("motivo").asText().equals("Control")));
        });
    }

    @Test
    void pngDecodificableYEscaneoAisladoPorSucursal() {
        withDatabase((jdbc, http, fixture, token) -> {
            var item = alta(jdbc, http, fixture, token, "productos", """
                    "nombre":"Etiqueta CI", "sku":"QR/%s+CI", "codigoBarrasFabricante":"BAR-CI"
                    """.formatted(fixture.tag()));
            String branch = fixture.branchId().toString();
            String itemId = item.get("itemId").asText();
            String prefix = BASE + "/" + itemId + "/etiqueta-qr";
            JsonNode label = json.readTree(http.perform(get(prefix).header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.formatosImpresion[0].anchoEtiquetaMm").value(50))
                    .andExpect(jsonPath("$.formatosImpresion[1].formato").value("A4"))
                    .andReturn().getResponse().getContentAsByteArray());
            String payload = label.get("qrPayload").asText();
            assertEquals("DT-INV|SUC:" + branch + "|SKU:QR%2F" + fixture.tag().toUpperCase(java.util.Locale.ROOT)
                    + "%2BCI", payload);
            byte[] png = http.perform(get(prefix + "/png").header("Authorization", token).param("sucursalId", branch))
                    .andExpect(status().isOk()).andExpect(content().contentType("image/png"))
                    .andReturn().getResponse().getContentAsByteArray();
            assertArrayEquals(png, Base64.getDecoder().decode(label.get("qrImageBase64").asText()));
            var image = ImageIO.read(new ByteArrayInputStream(png));
            String decoded = new MultiFormatReader().decode(new BinaryBitmap(
                    new HybridBinarizer(new BufferedImageLuminanceSource(image)))).getText();
            assertEquals(payload, decoded);
            for (String codigo : List.of(decoded, item.get("sku").asText(), "BAR-CI")) {
                http.perform(get(BASE + "/escanear").header("Authorization", token).param("sucursalId", branch)
                                .param("codigo", codigo))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.itemId").value(itemId))
                        .andExpect(jsonPath("$.stockDisponible").value(5)).andExpect(jsonPath("$.stockCuarentena").value(0));
            }
            http.perform(get(BASE + "/escanear").header("Authorization", token).param("sucursalId", branch)
                            .param("codigo", payload.replace(branch, UUID.randomUUID().toString())))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El código QR corresponde a otra sucursal"));
            http.perform(get(BASE + "/escanear").header("Authorization", token).param("sucursalId", branch)
                            .param("codigo", "SKU-INEXISTENTE"))
                    .andExpect(status().isNotFound()).andExpect(jsonPath("$.message").isString());
            http.perform(get(prefix + "/png").param("sucursalId", branch))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isString());
        });
    }

    @Test
    void empleadoRespetaSucursalCostosPrivadosYRevocacionDeTerminal() {
        withDatabase((jdbc, http, fixture, token) -> {
            var item = alta(jdbc, http, fixture, token, "productos", """
                    "nombre":"Costo privado CI", "costoUnitario":20, "monedaCosto":"ARS"
                    """);
            UUID terminal = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.dispositivos_terminales
                        (id, identificador_hash, nombre, plataforma, confianza, sucursal_id,
                         puesto_codigo, asignado_por, asignado_en, registrado_en)
                    VALUES (?, ?, 'Terminal CI', 'WEB', 'CONFIABLE', ?, 'RECEPCION', ?, now(), now())
                    """, terminal, new SessionTokenGenerator().digest("terminal-" + fixture.tag()),
                    fixture.branchId(), fixture.userId());
            jdbc.update("UPDATE dimension_tech.sesiones SET dispositivo_id = ? WHERE usuario_id = ?",
                    terminal, fixture.userId());
            jdbc.update("""
                    DELETE FROM dimension_tech.usuario_roles ur USING dimension_tech.roles r
                     WHERE ur.usuario_id = ? AND ur.rol_id = r.id AND r.codigo = 'ADMIN_PRINCIPAL'
                    """, fixture.userId());
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", UUID.randomUUID().toString()))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").isString());
            http.perform(get(BASE + "/escanear").header("Authorization", token)
                            .param("sucursalId", fixture.branchId().toString()).param("codigo", item.get("sku").asText()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.costoUnitario").doesNotExist());
            http.perform(post(BASE + "/productos").header("Authorization", token).contentType("application/json")
                            .content(altaBody(fixture, jdbc, "\"nombre\":\"Sin permiso\"")))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").isString());
            jdbc.update("UPDATE dimension_tech.dispositivos_terminales SET revocado_en = now() WHERE id = ?", terminal);
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", fixture.branchId().toString()))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isString());
        });
    }

    @Test
    void rubrosComercialesSeparadosYProductoConMarcaModeloColor() {
        withDatabase((jdbc, http, fixture, token) -> {
            String sucursal = fixture.branchId().toString();
            String body = """
                    {"sucursalId":"%s","nombre":"Accesorios de viaje"}
                    """.formatted(sucursal);
            var creado = json.readTree(http.perform(post(BASE + "/categorias/comerciales").header("Authorization", token)
                            .contentType("application/json").content(body))
                    .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
            String rubro = creado.get("id").asText();
            http.perform(post(BASE + "/categorias/comerciales").header("Authorization", token)
                            .contentType("application/json").content(body.replace("Accesorios de viaje", "  accesorios de viaje  ")))
                    .andExpect(status().isConflict());
            http.perform(get(BASE + "/categorias").header("Authorization", token).param("sucursalId", sucursal)
                            .param("tipoItem", "PRODUCTO"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].nombre", org.hamcrest.Matchers.hasItem("Accesorios de viaje")))
                    .andExpect(jsonPath("$[*].codigo", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("REP_BATERIA"))));
            http.perform(get(BASE + "/categorias").header("Authorization", token).param("sucursalId", sucursal)
                            .param("tipoItem", "REPUESTO"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[*].codigo", org.hamcrest.Matchers.hasItem("REP_BATERIA")))
                    .andExpect(jsonPath("$[*].nombre", org.hamcrest.Matchers.not(org.hamcrest.Matchers.hasItem("Accesorios de viaje"))));
            String producto = """
                    {"sucursalId":"%s","depositoId":"%s","rubroId":"%s","stockInicial":2,
                     "nombre":"Adaptador universal","marca":"Prueba marca","modelo":"Viaje X1","color":"Azul"}
                    """.formatted(sucursal, fixture.warehouseId(), rubro);
            String repuesto = jdbc.queryForObject("SELECT id FROM dimension_tech.categorias_productos WHERE codigo = 'REP_BATERIA'", UUID.class)
                    .toString();
            http.perform(post(BASE + "/productos").header("Authorization", token).contentType("application/json")
                            .content(producto.replace(rubro, repuesto)))
                    .andExpect(status().isBadRequest());
            http.perform(post(BASE + "/productos").header("Authorization", token).contentType("application/json").content(producto))
                    .andExpect(status().isCreated());
            http.perform(get(BASE).header("Authorization", token).param("sucursalId", sucursal)
                            .param("tipoItem", "PRODUCTO").param("q", "Viaje X1"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(1))
                    .andExpect(jsonPath("$.items[0].categoriaComercial").value("Accesorios de viaje"))
                    .andExpect(jsonPath("$.items[0].marca").value("Prueba marca"))
                    .andExpect(jsonPath("$.items[0].modelo").value("Viaje X1"))
                    .andExpect(jsonPath("$.items[0].color").value("Azul"));
        });
    }

    @Test
    void altasYMovimientosUsanElDepositoUnicoInclusoSinExistenciaPrevia() {
        withDatabase((jdbc, http, fixture, token) -> {
            String sucursal = fixture.branchId().toString();
            String sinDeposito = "\"depositoId\":\"" + fixture.warehouseId() + "\",";
            for (String ruta : java.util.List.of("productos", "repuestos")) {
                http.perform(post(BASE + "/" + ruta).header("Authorization", token).contentType("application/json")
                                .content(altaBody(fixture, jdbc, "\"nombre\":\"Alta automática\"").replace(sinDeposito, "")))
                        .andExpect(status().isCreated()).andExpect(jsonPath("$.depositoId").value(fixture.warehouseId().toString()));
            }
            var item = alta(jdbc, http, fixture, token, "productos", "\"nombre\":\"Devuelto al depósito\"");
            var id = item.get("itemId").asText();
            jdbc.update("DELETE FROM dimension_tech.inventario_existencias WHERE producto_id = ?", UUID.fromString(id));
            http.perform(post(BASE + "/" + id + "/devoluciones").header("Authorization", token)
                            .contentType("application/json").content("""
                                    {"sucursalId":"%s","cantidad":1,"motivo":"Devolución sin existencia previa"}
                                    """.formatted(sucursal)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.depositoId").value(fixture.warehouseId().toString()))
                    .andExpect(jsonPath("$.stockCuarentena").value(1));
        });
    }

    @Test
    void consultaDepositosPorRutaDedicadaConSucursalAutorizada() {
        withDatabase((jdbc, http, fixture, token) -> {
            var ruta = "/api/v1/inventory/warehouses";
            http.perform(get(ruta).param("branchId", fixture.branchId().toString()))
                    .andExpect(status().isUnauthorized());
            http.perform(get(ruta).header("Authorization", token).param("branchId", fixture.branchId().toString()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(fixture.warehouseId().toString()));
            http.perform(get(ruta).header("Authorization", token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isArray());
        });
    }

    private JsonNode alta(JdbcTemplate jdbc, MockMvc http, InventoryServiceFullSchemaIntegrationTest.Fixture fixture,
                           String token, String ruta, String fields) throws Exception {
        return json.readTree(http.perform(post(BASE + "/" + ruta).header("Authorization", token)
                        .contentType("application/json").content(altaBody(fixture, jdbc, fields)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray());
    }

    private String altaBody(InventoryServiceFullSchemaIntegrationTest.Fixture fixture, JdbcTemplate jdbc, String fields) {
        return altaBody(fixture, categoria(jdbc, fixture), fields);
    }

    private String altaBody(InventoryServiceFullSchemaIntegrationTest.Fixture fixture, UUID categoria, String fields) {
        return """
                {"sucursalId":"%s","depositoId":"%s","categoriaId":"%s","stockInicial":5,%s}
                """.formatted(fixture.branchId(), fixture.warehouseId(), categoria, fields);
    }

    private UUID categoria(JdbcTemplate jdbc, InventoryServiceFullSchemaIntegrationTest.Fixture fixture) {
        return jdbc.queryForObject("SELECT categoria_id FROM dimension_tech.productos WHERE id = ?",
                UUID.class, fixture.productId());
    }

    private void mover(MockMvc http, String path, String token, String branch, int cantidad,
                       String field, int disponible, int cuarentena) throws Exception {
        http.perform(post(path).header("Authorization", token).contentType("application/json")
                        .content("""
                                {"sucursalId":"%s","cantidad":%d,"motivo":"Control",%s}
                                """.formatted(branch, cantidad, field)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.stockDisponible").value(disponible))
                .andExpect(jsonPath("$.stockCuarentena").value(cuarentena));
    }

    private void withDatabase(Scenario scenario) {
        var dataSource = new DriverManagerDataSource(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(dataSource);
        var tokens = new SessionTokenGenerator();
        var auth = new AuthService(jdbc, new CredentialEncoder(), tokens);
        var queries = new InventarioB2Consultas(jdbc, auth);
        var service = new InventoryService(jdbc, auth);
        var http = MockMvcBuilders.standaloneSetup(new InventarioB2Controller(service,
                queries, new InventarioQrService(queries), auth, new InventarioSalonService(jdbc, auth, queries),
                new ProductoFotos(fotos.toString(), jdbc, auth, queries)),
                new InventoryController(service, org.mockito.Mockito.mock(InventoryLocationService.class), auth)).build();
        new TransactionTemplate(new DataSourceTransactionManager(dataSource)).executeWithoutResult(status -> {
            var fixture = InventoryServiceFullSchemaIntegrationTest.seed(jdbc);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles (id, usuario_id, rol_id, asignado_por, asignado_en)
                    SELECT ?, ?, id, ?, now() FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL'
                    """, UUID.randomUUID(), fixture.userId(), fixture.userId());
            String token = tokens.generate();
            jdbc.update("""
                    INSERT INTO dimension_tech.sesiones
                        (id, usuario_id, token_hash, creada_en, expira_en, ultima_actividad_en)
                    VALUES (?, ?, ?, now(), now() + interval '30 minutes', now())
                    """, UUID.randomUUID(), fixture.userId(), tokens.digest(token));
            try {
                scenario.run(jdbc, http, fixture, "Bearer " + token);
            } catch (Exception error) {
                throw new IllegalStateException(error);
            } finally {
                status.setRollbackOnly();
            }
        });
    }

    @FunctionalInterface
    private interface Scenario {
        void run(JdbcTemplate jdbc, MockMvc http, InventoryServiceFullSchemaIntegrationTest.Fixture fixture, String token)
                throws Exception;
    }
}

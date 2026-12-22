package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.admin.ManagementReportsController;
import ar.com.dimensiontech.gestion.budgets.BudgetService;
import ar.com.dimensiontech.gestion.budgets.LaborImportService;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import org.springframework.mock.web.MockMultipartFile;
import ar.com.dimensiontech.gestion.budgets.TariffService;
import ar.com.dimensiontech.gestion.orders.SparePartService;
import ar.com.dimensiontech.gestion.purchases.PurchaseService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Runs the real InventoryService against the database populated by all ordered
 * PostgreSQL migrations. Sequential lifecycle scenarios run in a transaction
 * that rolls back. The concurrent reservation scenario uses independent committed
 * synthetic fixtures and is restricted to the disposable SCHEMA_TEST_DB_URL
 * database created by backend CI.
 */
class InventoryServiceFullSchemaIntegrationTest {
    private static MockMultipartFile excelCopy(String fixture) {
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
                var output = new java.io.ByteArrayOutputStream()) {
            var sheet = workbook.createSheet();
            int index = 0;
            for (String line : fixture.lines().toList()) {
                var row = sheet.createRow(index++);
                int column = 0;
                for (String cell : line.split(";")) row.createCell(column++).setCellValue(cell);
            }
            workbook.write(output);
            return new MockMultipartFile("file", "ejemplo.xlsx",
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", output.toByteArray());
        } catch (java.io.IOException e) {
            throw new AssertionError(e);
        }
    }

    @Test
    void laborSheetUpsertsOncePerListAndKeepsHistory() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank());
        var source = new DriverManagerDataSource(url, System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(source);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
            status.setRollbackOnly();
            Fixture f = seed(jdbc);
            var actor = new AuthService.SessionUser(UUID.randomUUID(), f.userId(), "admin@example.invalid", false);
            var auth = org.mockito.Mockito.mock(AuthService.class);
            var service = new TariffService(jdbc, auth);
            var importer = new LaborImportService(auth, jdbc, service, new EquipmentService(jdbc, auth));
            String csv = """
                    Dimensión Tech
                    Fecha 01/01
                    Tipo de Servicio;Tipo de Equipo;Particular;Taller/Local;Comisión;Gremio
                    Cambio de módulo;Celular;$24.500,00;$54.486,60;100;90
                    CAMBIO  DE MODULO; CELULAR ;24500;54486,60;100;90
                    Cambio de módulo;Notebook;300;200;100;80
                    Nota aclaratoria: importes en pesos
                    """;
            var file = new MockMultipartFile("file", "ejemplo.csv", "text/csv", csv.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var before = service.administration(actor);
            var preview = importer.process(actor, file, null);
            assertEquals(before, service.administration(actor));
            assertEquals(2, preview.created());
            assertEquals(3, preview.omitted());
            assertEquals(1, preview.repeated());
            importer.process(actor, file, preview.revision());
            var saved = service.administration(actor);
            assertThrows(ResponseStatusException.class, () -> importer.process(actor, file, preview.revision()));
            var second = importer.process(actor, file, null);
            assertEquals(0, second.created());
            assertEquals(0, second.updated());
            assertEquals(2, second.unchanged());
            importer.process(actor, file, second.revision());
            assertEquals(saved, service.administration(actor));
            var excel = excelCopy(csv);
            var crossFormat = importer.process(actor, excel, null);
            assertEquals(2, crossFormat.unchanged());
            importer.process(actor, excel, crossFormat.revision());
            assertEquals(saved, service.administration(actor));
            var conflict = new MockMultipartFile("file", "conflicto.csv", "text/csv",
                    csv.replace("24500", "24000").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            assertThrows(ResponseStatusException.class, () -> importer.process(actor, conflict, null));
            assertEquals(saved, service.administration(actor));
            var changed = new MockMultipartFile("file", "ejemplo.csv", "text/csv",
                    csv.replace("$24.500,00", "26000").replace("24500", "26000")
                            .replace("Cambio de módulo", "CAMBIO DE MODULO").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var update = importer.process(actor, changed, null);
            assertEquals(1, update.updated());
            assertEquals(0, update.created());
            importer.process(actor, changed, update.revision());
            for (var list : saved) {
                if (!List.of("PARTICULAR","TALLER_LOCAL","COMISION","GREMIO").contains(list.code())) continue;
                var versions = service.listVersions(actor, list.id());
                var details = list.currentVersion().details();
                assertEquals(2, details.stream().filter(r -> r.description().equals("Cambio de módulo")).count());
                var first = details.stream().filter(r -> r.scope().contains("Celular")).findFirst().orElseThrow();
                assertTrue(first.workCode().startsWith("MO-"));
                if (list.code().equals("PARTICULAR")) {
                    assertEquals(new BigDecimal("24500.00"), first.amount());
                    assertEquals(new BigDecimal("26000.00"), versions.getFirst().details().stream()
                            .filter(r -> r.workCode().equals(first.workCode())).findFirst().orElseThrow().amount());
                    assertEquals(list.currentVersion().id(), versions.get(1).id());
                } else assertEquals(list.currentVersion().id(), versions.getFirst().id());
            }
        });
    }

    @Test
    void laborPricesAreVersionedAndAppliedToTheOrder() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank());
        var source = new DriverManagerDataSource(url, System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(source);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
            status.setRollbackOnly();
            Fixture f = seed(jdbc);
            var actor = new AuthService.SessionUser(UUID.randomUUID(), f.userId(), "admin@example.invalid", false);
            var auth = org.mockito.Mockito.mock(AuthService.class);
            var service = new TariffService(jdbc, auth);
            var budgets = new BudgetService(jdbc, auth, new com.fasterxml.jackson.databind.ObjectMapper(), service);
            var lists = service.initializeCatalog(actor).stream()
                    .filter(t -> List.of("PARTICULAR", "TALLER_LOCAL").contains(t.code())).toList();
            assertEquals(2, lists.size());
            var changes = lists.stream().map(t -> new TariffService.PriceChange(t.id(),
                    t.currentVersion() == null ? null : t.currentVersion().id(), null, "LAB", "Cambio de módulo",
                    new BigDecimal(t.code().equals("PARTICULAR") ? "200.00" : "150.00"), true)).toList();
            var catalog = service.savePrices(actor, changes);
            for (var change : changes) {
                var list = catalog.stream().filter(t -> t.id().equals(change.tariffId())).findFirst().orElseThrow();
                var row = list.currentVersion().details().stream().filter(r -> r.workCode().equals("LAB")).findFirst().orElseThrow();
                var budget = budgets.createVersionForCurrentTariff(actor, f.orderId(), list.id(),
                        List.of(new BudgetService.BudgetLine("MANO_OBRA", null, row.id(), BigDecimal.ONE)), null, null);
                assertEquals(0, change.amount().compareTo(budget.total()));
                var update = new TariffService.PriceChange(list.id(), list.currentVersion().id(), row.id(),
                        null, null, BigDecimal.TEN, false);
                var saved = service.savePrices(actor, List.of(update));
                assertTrue(saved.stream().filter(t -> t.id().equals(list.id())).flatMap(t -> t.currentVersion().details().stream())
                        .anyMatch(r -> r.workCode().equals("LAB") && !r.active() && r.amount().compareTo(BigDecimal.TEN) == 0));
                assertThrows(ResponseStatusException.class, () -> service.savePrices(actor, List.of(update)));
            }
        });
    }

    @Test
    void dashboardShowsWorkshopModuleWithoutStockAndItsPurchaseRequest() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank());
        var source = new DriverManagerDataSource(url, System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(source);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(status -> {
            status.setRollbackOnly();
            Fixture f = seed(jdbc);
            var actor = new AuthService.SessionUser(UUID.randomUUID(), f.userId(), "admin@example.invalid", false);
            var auth = org.mockito.Mockito.mock(AuthService.class);
            org.mockito.Mockito.when(auth.authenticate("admin")).thenReturn(actor);
            org.mockito.Mockito.when(auth.effectivePermissions(actor, f.branchId())).thenReturn(java.util.List.of("ordenes.ver"));
            org.mockito.Mockito.when(auth.managementReportBranch(actor, null)).thenReturn(f.branchId());
            var reports = new ManagementReportsController(jdbc, auth);
            jdbc.update("UPDATE dimension_tech.inventario_existencias SET cantidad_disponible=0, cantidad_fisica=0 WHERE producto_id=?", f.productId());
            jdbc.update("""
                    UPDATE dimension_tech.inventario_ubicacion_existencias SET cantidad_disponible=0, cantidad_fisica=0
                    WHERE ubicacion_id IN (SELECT id FROM dimension_tech.inventario_ubicaciones WHERE producto_id=?)
                    """, f.productId());
            assertTrue(reports.shortages("Bearer admin", null).isEmpty());
            var parts = new SparePartService(jdbc, auth, new InventoryService(jdbc, auth));
            var part = parts.create(actor, f.orderId(), new SparePartService.CreateSparePart(
                    f.productId(), f.warehouseId(), null, BigDecimal.ONE, "TALLER", "dashboard-" + f.tag()));
            var rows = reports.shortages("Bearer admin", null);
            assertEquals(1, rows.size());
            var row = rows.getFirst();
            assertEquals(part.purchaseRequestId(), row.requestId());
            assertEquals("PENDIENTE", row.requestState());
            assertEquals("CI-OT-" + f.tag(), row.orderNumber());
            assertTrue(row.equipment().contains("Modelo sintético"));
            assertEquals("CI-SKU-" + f.tag(), row.sku());
            assertEquals(0, row.available().signum());
            assertEquals(0, row.missing().compareTo(BigDecimal.ONE));
            jdbc.update("UPDATE dimension_tech.productos SET stock_minimo=3 WHERE id=?", f.productId());
            assertEquals(2, reports.shortages("Bearer admin", null).size());
            jdbc.update("UPDATE dimension_tech.inventario_existencias SET cantidad_disponible=2, cantidad_fisica=2 WHERE producto_id=?", f.productId());
            var refill = reports.shortages("Bearer admin", null);
            assertEquals(1, refill.size());
            assertNull(refill.getFirst().orderId());
            assertEquals(0, refill.getFirst().missing().compareTo(BigDecimal.valueOf(2)));
            jdbc.update("UPDATE dimension_tech.inventario_existencias SET cantidad_disponible=5, cantidad_fisica=5 WHERE producto_id=?", f.productId());
            assertTrue(reports.shortages("Bearer admin", null).isEmpty());

            jdbc.update("UPDATE dimension_tech.productos SET stock_minimo=0 WHERE id=?", f.productId());
            jdbc.update("UPDATE dimension_tech.inventario_existencias SET cantidad_disponible=0, cantidad_fisica=0 WHERE producto_id=?", f.productId());
            parts.decidePurchase(actor, part.id(), new SparePartService.PurchaseDecision(true, null));
            UUID supplier = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.proveedores(id, codigo_proveedor, persona_id, estado, creado_en, actualizado_en)
                    SELECT ?, ?, persona_id, 'ACTIVO', now(), now() FROM dimension_tech.usuarios WHERE id=?
                    """, supplier, "P-" + f.tag(), f.userId());
            var purchases = new PurchaseService(jdbc, auth);
            var purchase = purchases.create(actor, new PurchaseService.CreatePurchase(supplier, f.branchId(),
                    "ARS", BigDecimal.ZERO, null, null, java.util.List.of(
                    new PurchaseService.PurchaseLineInput(f.productId(), BigDecimal.ONE, BigDecimal.TEN)), row.requestId()));
            var ordered = reports.shortages("Bearer admin", null).getFirst();
            assertEquals(0, ordered.incoming().compareTo(BigDecimal.ONE));
            assertEquals(0, ordered.missing().signum());

            assertEquals(purchase.id(), purchases.search(actor, f.branchId(), purchase.number()).getFirst().id());
            var catalog = new InventarioB2Consultas(jdbc, auth);
            var employee = new AuthService.SessionUser(UUID.randomUUID(), f.userId(), "employee@example.invalid", false);
            org.mockito.Mockito.doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN))
                    .when(auth).requireAdministrator(employee);
            org.mockito.Mockito.when(auth.workContext(actor)).thenReturn(new AuthService.WorkContext(
                    true, null, null, null, null, "ADMIN", null, null, null));
            assertEquals(403, assertThrows(ResponseStatusException.class,
                    () -> catalog.cambiarEstado(employee, f.branchId(), f.productId(), true)).getStatusCode().value());
            var previousOrder = parts.list(actor, f.orderId());
            var previousPurchase = purchases.get(actor, purchase.id());
            assertFalse(previousOrder.isEmpty());
            catalog.cambiarEstado(actor, f.branchId(), f.productId(), true);
            assertTrue(parts.catalog(actor, f.orderId()).products().stream().noneMatch(p -> p.id().equals(f.productId())));
            assertEquals(1, catalog.listar(actor, f.branchId(), null, null, f.tag(), false, 0, 10, true).total());
            assertEquals(previousOrder, parts.list(actor, f.orderId()));
            assertEquals(previousPurchase, purchases.get(actor, purchase.id()));
            catalog.cambiarEstado(actor, f.branchId(), f.productId(), false);
            assertTrue(parts.catalog(actor, f.orderId()).products().stream().anyMatch(p -> p.id().equals(f.productId())));
            var equipment = new ar.com.dimensiontech.gestion.equipment.EquipmentService(jdbc, auth);
            var brand = equipment.brand(actor, "Marca " + f.tag());
            assertEquals(brand.id(), equipment.model(actor, brand.id(), "Modelo").brandId());
        });
    }


    @Test
    void physicalWithdrawalCustodyResolutionAndIdempotencyMatchMigratedSchema() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        InventoryService inventory = new InventoryService(jdbc, auth);

        transaction.executeWithoutResult(status -> {
            Fixture f = seed(jdbc);
            UUID interventionId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_intervenciones
                        (id, orden_id, tipo_intervencion, descripcion, estado, prioridad,
                         creado_por, creado_en)
                    VALUES (?, ?, 'REPARACION', 'Cambio de módulo de carga', 'EN_CURSO',
                            'NORMAL', ?, now())
                    """, interventionId, f.orderId(), f.userId());
            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), f.userId(), "inventory-ci@example.invalid", false);

            jdbc.update("UPDATE dimension_tech.productos SET modelo_compatible = 'A04' WHERE id = ?", f.productId());
            InventoryService.InventoryCatalog catalog = inventory.catalog(actor, f.branchId());
            var option = catalog.products().stream().filter(product -> product.id().equals(f.productId())).findFirst().orElseThrow();
            assertTrue(option.model().contains("A04"));
            assertTrue(option.availableByWarehouse().get(f.warehouseId()).signum() > 0);
            assertTrue(catalog.warehouses().stream().anyMatch(warehouse -> warehouse.id().equals(f.warehouseId())));

            InventoryService.ReserveCommand reserveCommand = new InventoryService.ReserveCommand(
                    f.productId(), f.warehouseId(), f.orderId(), interventionId,
                    new BigDecimal("3.0000"), null, "full-schema-reserve-" + f.tag());
            InventoryService.Reservation reservation = inventory.reserve(actor, reserveCommand);
            assertEquals(reservation.id(), inventory.reserve(actor, reserveCommand).id());

            UUID requirementId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos
                        (id, orden_id, sucursal_id, producto_id, deposito_id, intervencion_id,
                         cantidad_requerida, cantidad_disponible_snapshot, cantidad_reservada,
                         cantidad_faltante, origen, estado, idempotency_key, creado_por,
                         creado_en, actualizado_en)
                    VALUES (?, ?, ?, ?, ?, ?, 3, 5, 3, 0, 'TALLER', 'RESERVADO', ?, ?, now(), now())
                    """, requirementId, f.orderId(), f.branchId(), f.productId(), f.warehouseId(),
                    interventionId, "full-schema-need-" + f.tag(), f.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos_reservas
                        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
                    VALUES (?, ?, ?, 3, now())
                    """, UUID.randomUUID(), requirementId, reservation.id());

            InventoryService.Stock reserved = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("5.0000"), reserved.physical());
            assertEquals(new BigDecimal("3.0000"), reserved.reserved());
            assertEquals(new BigDecimal("2.0000"), reserved.available());

            InventoryService.WithdrawalCommand withdrawal = new InventoryService.WithdrawalCommand(
                    interventionId, new BigDecimal("2.0000"), "Retiro parcial para intervención",
                    "full-schema-withdraw-" + f.tag());
            InventoryService.CustodySummary custody =
                    inventory.withdrawReservation(actor, reservation.id(), withdrawal);
            InventoryService.CustodySummary withdrawalReplay =
                    inventory.withdrawReservation(actor, reservation.id(), withdrawal);
            assertEquals(custody.id(), withdrawalReplay.id());
            assertEquals(new BigDecimal("2.0000"), custody.withdrawnQuantity());
            assertEquals(new BigDecimal("2.0000"), custody.pendingQuantity());

            InventoryService.Stock afterWithdrawal = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("3.0000"), afterWithdrawal.physical());
            assertEquals(new BigDecimal("1.0000"), afterWithdrawal.reserved());
            assertEquals(new BigDecimal("2.0000"), afterWithdrawal.available());

            InventoryService.CustodySummary consumed = inventory.resolveCustody(actor, custody.id(),
                    new InventoryService.CustodyResolutionCommand("CONSUMIR", new BigDecimal("1.0000"),
                            "Repuesto instalado", "full-schema-custody-consume-" + f.tag()));
            assertEquals(new BigDecimal("1.0000"), consumed.consumedQuantity());
            assertEquals(new BigDecimal("1.0000"), consumed.pendingQuantity());

            InventoryService.CustodySummary returned = inventory.resolveCustody(actor, custody.id(),
                    new InventoryService.CustodyResolutionCommand("DEVOLVER", new BigDecimal("0.5000"),
                            "Remanente sin utilizar, en buen estado",
                            "full-schema-custody-return-" + f.tag()));
            assertEquals(new BigDecimal("0.5000"), returned.returnedQuantity());
            assertEquals(new BigDecimal("0.5000"), returned.pendingQuantity());

            InventoryService.CustodySummary quarantined = inventory.resolveCustody(actor, custody.id(),
                    new InventoryService.CustodyResolutionCommand("CUARENTENA", new BigDecimal("0.5000"),
                            "Unidad defectuosa detectada en taller",
                            "full-schema-custody-quarantine-" + f.tag()));
            assertEquals(new BigDecimal("0.5000"), quarantined.quarantineQuantity());
            assertEquals(BigDecimal.ZERO.setScale(4), quarantined.pendingQuantity());
            assertEquals("RESUELTA", quarantined.state());

            InventoryService.Stock afterCustody = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("4.0000"), afterCustody.physical());
            assertEquals(new BigDecimal("1.5000"), afterCustody.reserved());
            assertEquals(new BigDecimal("0.5000"), afterCustody.blocked());
            assertEquals(new BigDecimal("2.0000"), afterCustody.available());
            assertEquals(BigDecimal.ZERO.setScale(4), jdbc.queryForObject("""
                    SELECT cantidad_faltante FROM dimension_tech.orden_repuestos WHERE id = ?
                    """, BigDecimal.class, requirementId));
            assertEquals(new BigDecimal("1.5000"), jdbc.queryForObject("""
                    SELECT cantidad_reservada FROM dimension_tech.orden_repuestos WHERE id = ?
                    """, BigDecimal.class, requirementId));
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.orden_repuestos_reservas WHERE orden_repuesto_id = ?
                    """, Integer.class, requirementId));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.solicitudes_compra WHERE orden_repuesto_id = ?
                    """, Integer.class, requirementId));

            assertEquals(new BigDecimal("0.5000"), jdbc.queryForObject("""
                    SELECT le.cantidad_fisica
                      FROM dimension_tech.inventario_ubicacion_existencias le
                      JOIN dimension_tech.inventario_ubicaciones l ON l.id = le.ubicacion_id
                     WHERE l.producto_id = ? AND l.deposito_id = ? AND l.zona = 'CUARENTENA'
                    """, BigDecimal.class, f.productId(), f.warehouseId()));
            assertEquals(BigDecimal.ZERO.setScale(4), jdbc.queryForObject("""
                    SELECT le.cantidad_disponible
                      FROM dimension_tech.inventario_ubicacion_existencias le
                      JOIN dimension_tech.inventario_ubicaciones l ON l.id = le.ubicacion_id

                     WHERE l.producto_id = ? AND l.deposito_id = ? AND l.zona = 'CUARENTENA'
                    """, BigDecimal.class, f.productId(), f.warehouseId()));
            var listedCustodies = inventory.custodiesForOrder(actor, f.orderId());
            assertEquals(1, listedCustodies.size());
            assertEquals(custody.id(), listedCustodies.get(0).id());
            assertEquals(new BigDecimal("1.0000"), listedCustodies.get(0).consumedQuantity());
            assertEquals(new BigDecimal("0.5000"), listedCustodies.get(0).returnedQuantity());
            assertEquals(new BigDecimal("0.5000"), listedCustodies.get(0).quarantineQuantity());

            assertThrows(ResponseStatusException.class, () -> inventory.consumeReservation(
                    actor, reservation.id(), new BigDecimal("1.0000"), "direct-consume-is-closed-" + f.tag()));

            inventory.releaseReservation(actor, reservation.id(), "Liberar solo la unidad nunca retirada");
            InventoryService.Stock afterRelease = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("4.0000"), afterRelease.physical());
            assertEquals(new BigDecimal("0.5000"), afterRelease.reserved());
            assertEquals(new BigDecimal("0.5000"), afterRelease.blocked());
            assertEquals(new BigDecimal("3.0000"), afterRelease.available());

            var summary = inventory.reservationsForOrder(actor, f.orderId()).stream()
                    .filter(item -> item.id().equals(reservation.id())).findFirst().orElseThrow();
            assertEquals(new BigDecimal("1.0000"), summary.consumedQuantity());
            assertEquals(new BigDecimal("2.0000"), summary.withdrawnQuantity());
            assertEquals(new BigDecimal("0.5000"), summary.returnedQuantity());
            assertEquals(new BigDecimal("0.5000"), summary.quarantineQuantity());
            assertEquals(new BigDecimal("1.0000"), summary.releasedQuantity());
            assertEquals(BigDecimal.ZERO.setScale(4), summary.remainingQuantity());
            Fixture partialFixture = seed(jdbc);
            UUID partialInterventionId = UUID.randomUUID();

            jdbc.update("""
                    INSERT INTO dimension_tech.orden_intervenciones
                        (id, orden_id, tipo_intervencion, descripcion, estado, prioridad,
                         creado_por, creado_en)
                    VALUES (?, ?, 'REPARACION', 'Prueba de saldo sin ubicación QR', 'EN_CURSO',
                            'NORMAL', ?, now())
                    """, partialInterventionId, partialFixture.orderId(), partialFixture.userId());

            AuthService.SessionUser partialActor = new AuthService.SessionUser(
                    UUID.randomUUID(), partialFixture.userId(), "inventory-partial-ci@example.invalid", false);

            // Global available stock can include units not yet assigned to a QR compartment.
            // A defect replacement may reserve only the physically located portion and must
            // leave the unlocated balance for administration instead of creating a purchase.
            InventoryService.ReserveCommand partialLocationReserveCommand = new InventoryService.ReserveCommand(
                    partialFixture.productId(), partialFixture.warehouseId(), partialFixture.orderId(), partialInterventionId,
                    new BigDecimal("1.5000"), null, "full-schema-partial-location-reserve-" + partialFixture.tag());
            InventoryService.Reservation partialLocationReservation =
                    inventory.reserve(partialActor, partialLocationReserveCommand);
            UUID partialLocationNeedId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos
                        (id, orden_id, sucursal_id, producto_id, deposito_id, intervencion_id,
                         cantidad_requerida, cantidad_disponible_snapshot, cantidad_reservada,
                         cantidad_faltante, origen, estado, idempotency_key, creado_por,
                         creado_en, actualizado_en)
                    VALUES (?, ?, ?, ?, ?, ?, 1.5, 3, 1.5, 0, 'TALLER', 'CUBIERTO', ?, ?, now(), now())
                    """, partialLocationNeedId, partialFixture.orderId(), partialFixture.branchId(), partialFixture.productId(), partialFixture.warehouseId(),
                    partialInterventionId, "full-schema-partial-location-need-" + partialFixture.tag(), partialFixture.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos_reservas
                        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
                    VALUES (?, ?, ?, 1.5, now())
                    """, UUID.randomUUID(), partialLocationNeedId, partialLocationReservation.id());
            InventoryService.CustodySummary partialLocationCustody = inventory.withdrawReservation(partialActor,
                    partialLocationReservation.id(), new InventoryService.WithdrawalCommand(partialInterventionId,
                            new BigDecimal("1.5000"), "Retiro para prueba de saldo sin ubicación",
                            "full-schema-partial-location-withdraw-" + partialFixture.tag()));
            jdbc.update("""
                    UPDATE dimension_tech.inventario_ubicacion_existencias le
                       SET cantidad_fisica = 0.5000, cantidad_disponible = 0.5000
                      FROM dimension_tech.inventario_ubicaciones l
                     WHERE l.id = le.ubicacion_id AND l.producto_id = ? AND l.deposito_id = ?
                       AND l.zona = 'ALMACENAMIENTO'
                    """, partialFixture.productId(), partialFixture.warehouseId());
            InventoryService.CustodySummary partiallyRefilled = inventory.resolveCustody(partialActor,
                    partialLocationCustody.id(), new InventoryService.CustodyResolutionCommand(
                            "CUARENTENA", new BigDecimal("1.0000"),
                            "Dos unidades defectuosas; parte del saldo global todavía no tiene ubicación QR",
                            "full-schema-partial-location-quarantine-" + partialFixture.tag()));
            assertEquals(new BigDecimal("1.0000"), partiallyRefilled.quarantineQuantity());
            assertEquals(new BigDecimal("0.5000"), jdbc.queryForObject("""
                    SELECT cantidad_faltante FROM dimension_tech.orden_repuestos WHERE id = ?
                    """, BigDecimal.class, partialLocationNeedId));
            assertEquals(new BigDecimal("0.5000"), jdbc.queryForObject("""
                    SELECT cantidad_reservada FROM dimension_tech.orden_repuestos WHERE id = ?
                    """, BigDecimal.class, partialLocationNeedId));
            assertEquals("PARCIAL", jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.orden_repuestos WHERE id = ?
                    """, String.class, partialLocationNeedId));
            assertEquals(0, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.solicitudes_compra WHERE orden_repuesto_id = ?
                    """, Integer.class, partialLocationNeedId));

            InventoryService.ReserveCommand fullReserveCommand = new InventoryService.ReserveCommand(
                    f.productId(), f.warehouseId(), f.orderId(), interventionId,
                    new BigDecimal("1.0000"), null, "full-schema-full-reserve-" + f.tag());
            InventoryService.Reservation fullReservation = inventory.reserve(actor, fullReserveCommand);
            jdbc.update("""
                    UPDATE dimension_tech.orden_repuestos
                       SET cantidad_requerida = cantidad_requerida + 1,
                           cantidad_reservada = cantidad_reservada + 1,
                           cantidad_faltante = 0,
                           estado = 'RESERVADO',
                           actualizado_en = now()
                     WHERE id = ?
                    """, requirementId);
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos_reservas
                        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
                    VALUES (?, ?, ?, 1, now())
                    """, UUID.randomUUID(), requirementId, fullReservation.id());
            InventoryService.CustodySummary fullCustody = inventory.withdrawReservation(actor,
                    fullReservation.id(), new InventoryService.WithdrawalCommand(interventionId,
                            new BigDecimal("1.0000"), "Retiro completo", "full-schema-full-withdraw-" + f.tag()));
            inventory.resolveCustody(actor, fullCustody.id(),
                    new InventoryService.CustodyResolutionCommand("CONSUMIR", new BigDecimal("1.0000"),
                            "Repuesto instalado", "full-schema-full-consume-" + f.tag()));
            assertEquals("consumida", jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.inventario_reservas WHERE id = ?
                    """, String.class, fullReservation.id()));

            InventoryService.Movement adjustment = inventory.adjust(actor,
                    new InventoryService.AdjustmentCommand(f.productId(), f.warehouseId(),
                            new BigDecimal("1.0000"), "entrada", "Ajuste sintético de prueba",
                            "full-schema-adjust-" + f.tag()));
            assertEquals("ajuste", jdbc.queryForObject("""
                    SELECT tipo_movimiento FROM dimension_tech.inventario_movimientos WHERE id = ?
                    """, String.class, adjustment.id()));

            jdbc.update("UPDATE dimension_tech.orden_intervenciones SET estado = 'COMPLETADA' WHERE id = ?",
                    interventionId);
            assertEquals(fullReservation.id(), inventory.reserve(actor, fullReserveCommand).id(),
                    "An idempotent retry must return the original reservation after the intervention is completed");
            assertThrows(ResponseStatusException.class, () -> inventory.reserve(actor,
                    new InventoryService.ReserveCommand(f.productId(), f.warehouseId(), f.orderId(), interventionId,
                            new BigDecimal("1.0000"), null, "full-schema-new-reserve-after-completion-" + f.tag())));

            assertThrows(ResponseStatusException.class, () -> inventory.adjust(actor,
                    new InventoryService.AdjustmentCommand(f.productId(), f.warehouseId(),
                            new BigDecimal("99.0000"), "salida", "No permitir stock negativo",
                            "full-schema-negative-" + f.tag())));

            status.setRollbackOnly();
        });
    }

    @Test
    void replacingQrLocationCreatesANewImmutableSkuIdentity() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        InventoryLocationService locations = new InventoryLocationService(jdbc, auth);

        transaction.executeWithoutResult(status -> {
            Fixture f = seed(jdbc);
            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), f.userId(), "inventory-location-ci@example.invalid", false);
            UUID oldLocationId = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.inventario_ubicaciones
                     WHERE producto_id = ? AND deposito_id = ?
                       AND zona = 'ALMACENAMIENTO' AND estado = 'ACTIVA'
                    """, UUID.class, f.productId(), f.warehouseId());
            UUID oldQrToken = jdbc.queryForObject("""
                    SELECT qr_token FROM dimension_tech.inventario_ubicaciones WHERE id = ?
                    """, UUID.class, oldLocationId);
            String oldQrPayload = locations.resolveQr(actor, "DTLOC:" + oldQrToken).qrPayload();
            UUID replacementProductId = UUID.randomUUID();
            UUID categoryId = jdbc.queryForObject("""
                    SELECT categoria_id FROM dimension_tech.productos WHERE id = ?
                    """, UUID.class, f.productId());
            jdbc.update("""
                    INSERT INTO dimension_tech.productos
                        (id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
                         controla_stock, permite_stock_negativo, requiere_numero_serie,
                         costo_referencia_actual, moneda_costo_referencia, stock_minimo,
                         stock_objetivo, estado, creado_en, actualizado_en)
                    VALUES (?, ?, 'Repuesto de reemplazo CI', ?, 'repuesto', 'unidad',
                            true, false, false, 1000, 'ARS', 0, 5, 'activo', now(), now())
                    """, replacementProductId, "CI-SKU-REPLACEMENT-" + f.tag(), categoryId);
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_existencias
                        (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                         cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                    VALUES (?, ?, ?, 0, 0, 0, 0, now(), 0)
                    """, UUID.randomUUID(), replacementProductId, f.warehouseId());

            assertThrows(ResponseStatusException.class, () -> locations.assignProduct(actor, oldLocationId,
                    new InventoryLocationService.AssignProduct(replacementProductId,
                            "No reasignar un QR con existencias")));

            jdbc.update("""
                    UPDATE dimension_tech.inventario_existencias
                       SET cantidad_fisica = 0, cantidad_reservada = 0,
                           cantidad_bloqueada = 0, cantidad_disponible = 0,
                           actualizado_en = now(), version = version + 1
                     WHERE producto_id = ? AND deposito_id = ?
                    """, f.productId(), f.warehouseId());
            jdbc.update("""
                    UPDATE dimension_tech.inventario_ubicacion_existencias
                       SET cantidad_fisica = 0, cantidad_reservada = 0,
                           cantidad_bloqueada = 0, cantidad_disponible = 0,
                           actualizado_en = now(), version = version + 1
                     WHERE ubicacion_id = ?
                    """, oldLocationId);

            InventoryLocationService.LocationView replacement = locations.assignProduct(actor, oldLocationId,
                    new InventoryLocationService.AssignProduct(replacementProductId,
                            "Reemplazo controlado de SKU; QR anterior fuera de servicio"));

            assertNotEquals(oldLocationId, replacement.id());
            assertNotEquals(oldQrPayload, replacement.qrPayload());
            assertTrue(replacement.qrPayload().contains(":" + replacement.branchCode() + ":" + replacement.sku() + ":"));
            assertEquals(replacementProductId, replacement.productId());
            String tamperedQr = replacement.qrPayload().replace(":" + replacement.sku() + ":", ":SKU-ALTERADO:");
            assertThrows(ResponseStatusException.class, () -> locations.resolveQr(actor, tamperedQr));
            assertEquals("INACTIVA", jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.inventario_ubicaciones WHERE id = ?
                    """, String.class, oldLocationId));
            assertEquals(f.productId(), jdbc.queryForObject("""
                    SELECT producto_id FROM dimension_tech.inventario_ubicaciones WHERE id = ?
                    """, UUID.class, oldLocationId));
            assertThrows(ResponseStatusException.class,
                    () -> locations.resolveQr(actor, oldQrPayload));
            assertEquals(replacement.id(), locations.resolveQr(actor, replacement.qrPayload()).id());
            status.setRollbackOnly();
        });
    }

    @Test
    void concurrentReservationsCannotOversubscribeAvailableStock() throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        InventoryService inventory = new InventoryService(jdbc, auth);

        // Commit only synthetic setup so two independent PostgreSQL transactions can see it.
        // This test runs only against SCHEMA_TEST_DB_URL, a disposable CI database;
        // SQL lifecycle suites separately use BEGIN/ROLLBACK for fixture isolation.
        Fixture f = seed(jdbc);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), f.userId(), "inventory-concurrency-ci@example.invalid", false);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> reserveThree = () -> {
                ready.countDown();
                if (!start.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent reservation barrier timed out");
                }
                try {
                    transaction.execute(status -> inventory.reserve(actor,
                            new InventoryService.ReserveCommand(f.productId(), f.warehouseId(), f.orderId(),
                                    null, new BigDecimal("3.0000"), null,
                                    "concurrent-reserve-" + UUID.randomUUID())));
                    return true;
                } catch (ResponseStatusException expected) {
                    if (expected.getStatusCode().value() != 409) throw expected;
                    return false;
                }
            };
            Future<Boolean> first = pool.submit(reserveThree);
            Future<Boolean> second = pool.submit(reserveThree);
            assertTrue(ready.await(10, java.util.concurrent.TimeUnit.SECONDS),
                    "Both PostgreSQL workers must reach the start barrier");
            start.countDown();
            boolean firstReserved = first.get(30, java.util.concurrent.TimeUnit.SECONDS);
            boolean secondReserved = second.get(30, java.util.concurrent.TimeUnit.SECONDS);

            assertNotEquals(firstReserved, secondReserved,
                    "Exactly one 3-unit reservation may succeed against 5 available units");
            assertEquals(new BigDecimal("3.0000"), jdbc.queryForObject("""
                    SELECT cantidad_reservada FROM dimension_tech.inventario_existencias
                     WHERE producto_id = ? AND deposito_id = ?
                    """, BigDecimal.class, f.productId(), f.warehouseId()));
            assertEquals(new BigDecimal("2.0000"), jdbc.queryForObject("""
                    SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                     WHERE producto_id = ? AND deposito_id = ?
                    """, BigDecimal.class, f.productId(), f.warehouseId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.inventario_reservas
                     WHERE producto_id = ? AND deposito_id = ? AND estado = 'activa'
                    """, Integer.class, f.productId(), f.warehouseId()));
        } finally {
            start.countDown();
            pool.shutdownNow();
        }
    }

    static Fixture seed(JdbcTemplate jdbc) {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID organization = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID role = UUID.randomUUID();
        UUID area = UUID.randomUUID();
        UUID position = UUID.randomUUID();
        UUID customerPerson = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID deviceType = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        UUID model = UUID.randomUUID();
        UUID equipment = UUID.randomUUID();
        UUID orderState = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID warehouse = UUID.randomUUID();
        UUID stock = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                """, organization, "Organización sintética " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                     estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                        'activa', now(), now())
                """, branch, organization, "CI-" + tag, "Sucursal sintética " + tag);

        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Usuario', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, person, tag, "U-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.empleados
                    (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
                VALUES (?, ?, ?, current_date, 'ACTIVO', now())
                """, employee, person, "CI-EMP-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, ?, 'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL',
                        'activo', false, now(), now())
                """, user, person, employee, "inventory-" + tag + "@example.invalid");

        jdbc.update("""
                INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                VALUES (?, ?, 'Rol sintético inventario', 1, true)
                """, role, "CI_INVENTORY_" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.areas (id, nombre, activa)
                VALUES (?, ?, true)
                """, area, "Inventario " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.puestos
                    (id, area_id, nombre, descripcion, activo)
                VALUES (?, ?, 'Responsable de inventario', 'Puesto sintético para integración', true)
                """, position, area);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles
                    (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                VALUES (?, ?, ?, true, ?, now())
                """, UUID.randomUUID(), position, role, user);
        jdbc.update("""
                INSERT INTO dimension_tech.asignaciones_laborales
                    (id, empleado_id, sucursal_id, area_id, puesto_id,
                     jornada, vigente_desde, motivo_cambio)
                VALUES (?, ?, ?, ?, ?, 'COMPLETA', (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date, 'ALTA DE EMPLEADO')
                """, UUID.randomUUID(), employee, branch, area, position);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_sucursal_asignaciones
                    (id, usuario_id, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), user, branch, user);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en,
                     es_puesto, puesto_id)
                VALUES (?, ?, ?, ?, ?, now(), true, ?)
                """, UUID.randomUUID(), user, role, branch, user, position);

        for (String code : new String[] {
                "inventario.ver", "inventario.reservar", "inventario.consumir",
                "inventario.liberar", "inventario.ajustar"
        }) {
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'INVENTARIO', 'GESTIONAR', 'STOCK')
                    ON CONFLICT (codigo) DO NOTHING
                    """, UUID.randomUUID(), code);
            UUID permission = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.permisos WHERE codigo = ?
                    """, UUID.class, code);
            jdbc.update("""
                    INSERT INTO dimension_tech.rol_permisos
                        (id, rol_id, permiso_id, alcance, creado_en)
                    VALUES (?, ?, ?, 'GLOBAL', now())
                    """, UUID.randomUUID(), role, permission);
        }

        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Cliente', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, customerPerson, tag, "C-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria,
                     limite_credito, moneda_credito, plazo_credito_dias,
                     requiere_aprobacion_credito, estado, creado_en, actualizado_en)
                VALUES (?, ?, ?, 'manual', 'particular', 0, 'ARS', 0, false,
                        'activo', now(), now())
                """, customer, customerPerson, "CLI-" + tag);

        jdbc.update("""
                INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
                VALUES (?, ?, 'Teléfono sintético', false, 'activo')
                """, deviceType, "CI-CEL-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
                VALUES (?, ?, 'activa', now())
                """, brand, "Marca sintética " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
                VALUES (?, ?, ?, 'activo', now())
                """, model, brand, "Modelo sintético " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.equipos
                    (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, now(), now())
                """, equipment, deviceType, brand, model);

        jdbc.update("""
                INSERT INTO dimension_tech.estados_orden
                    (id, codigo, nombre, orden_visual, es_final, activo)
                VALUES (?, ?, 'Recibida CI', 1, false, true)
                """, orderState, "CI-RECIBIDA-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id,
                     cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
                     fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, ?, 1, 2099, ?, ?, ?, ?, 'normal', 'mostrador',
                        now(), ?, now(), now())
                """, order, "CI-OT-" + tag, branch, customer, equipment, orderState, user);

        jdbc.update("""
                INSERT INTO dimension_tech.categorias_productos
                    (id, codigo, nombre, orden_visual, activa, creado_en)
                VALUES (?, ?, 'Repuestos sintéticos CI', 1, true, now())
                """, category, "CI-CAT-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
                     controla_stock, permite_stock_negativo, requiere_numero_serie,
                     costo_referencia_actual, moneda_costo_referencia, stock_minimo,
                     stock_objetivo, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'Módulo sintético CI', ?, 'repuesto', 'unidad',
                        true, false, false, 1000, 'ARS', 0, 5, 'activo', now(), now())
                """, product, "CI-SKU-" + tag, category);
        jdbc.update("""
                INSERT INTO dimension_tech.depositos
                    (id, sucursal_id, codigo, nombre, tipo, permite_venta, activo)
                VALUES (?, ?, ?, 'Depósito sintético CI', 'principal', true, true)
                """, warehouse, branch, "CI-DEP-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 5, 0, 0, 5, now(), 1)
                """, stock, product, warehouse);

        UUID location = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones
                    (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
                     creada_por, creada_en, actualizada_en, zona)
                VALUES (?, ?, ?, 'Compartimiento sintético CI', ?, ?, 'ACTIVA', ?, now(), now(), 'ALMACENAMIENTO')
                """, location, warehouse, "CI-LOC-" + tag, product, UUID.randomUUID(), user);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicacion_existencias
                    (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                     cantidad_disponible, actualizado_en)
                VALUES (?, 5, 0, 0, 5, now())
                """, location);

        return new Fixture(tag, user, branch, order, product, warehouse);
    }

    record Fixture(String tag, UUID userId, UUID branchId, UUID orderId, UUID productId, UUID warehouseId) {}
}

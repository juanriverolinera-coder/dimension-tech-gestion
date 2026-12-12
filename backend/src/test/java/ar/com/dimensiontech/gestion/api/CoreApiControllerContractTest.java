package ar.com.dimensiontech.gestion.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.budgets.BudgetService;
import ar.com.dimensiontech.gestion.cash.CashService;
import ar.com.dimensiontech.gestion.customers.CustomerService;
import ar.com.dimensiontech.gestion.customers.CustomerAccountService;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import ar.com.dimensiontech.gestion.interventions.InterventionService;
import ar.com.dimensiontech.gestion.inventory.InventoryService;
import ar.com.dimensiontech.gestion.inventory.InventoryLocationService;
import ar.com.dimensiontech.gestion.orders.OrderService;
import ar.com.dimensiontech.gestion.orders.ReceptionEvidenceService;
import ar.com.dimensiontech.gestion.purchases.PurchaseService;
import ar.com.dimensiontech.gestion.quality.QualityService;
import ar.com.dimensiontech.gestion.sales.SalesService;
import ar.com.dimensiontech.gestion.sales.SalesReturnsService;
import ar.com.dimensiontech.gestion.suppliers.SupplierService;
import ar.com.dimensiontech.gestion.treasury.BankReconciliationService;
import ar.com.dimensiontech.gestion.treasury.TreasuryService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(controllers = {
        ar.com.dimensiontech.gestion.customers.CustomerController.class,
        ar.com.dimensiontech.gestion.customers.CustomerAccountController.class,
        ar.com.dimensiontech.gestion.equipment.EquipmentController.class,
        ar.com.dimensiontech.gestion.orders.OrderController.class,
        ar.com.dimensiontech.gestion.interventions.InterventionController.class,
        ar.com.dimensiontech.gestion.quality.QualityController.class,
        ar.com.dimensiontech.gestion.orders.ReceptionEvidenceController.class,
        ar.com.dimensiontech.gestion.inventory.InventoryController.class,
        ar.com.dimensiontech.gestion.purchases.PurchaseController.class,
        ar.com.dimensiontech.gestion.cash.CashController.class,
        ar.com.dimensiontech.gestion.sales.SalesController.class,
        ar.com.dimensiontech.gestion.budgets.BudgetController.class,
        ar.com.dimensiontech.gestion.budgets.TariffController.class,
        ar.com.dimensiontech.gestion.treasury.TreasuryController.class,
        ar.com.dimensiontech.gestion.suppliers.SupplierController.class
})
class CoreApiControllerContractTest {

    @Autowired private MockMvc mvc;

    @MockBean private AuthService auth;
    @MockBean private CustomerService customers;
    @MockBean private CustomerAccountService customerAccounts;
    @MockBean private EquipmentService equipment;
    @MockBean private OrderService orders;
    @MockBean private ReceptionEvidenceService receptionEvidence;
    @MockBean private InventoryService inventory;
    @MockBean private InventoryLocationService inventoryLocations;
    @MockBean private PurchaseService purchases;
    @MockBean private CashService cash;
    @MockBean private SalesService sales;
    @MockBean private ar.com.dimensiontech.gestion.sales.SalesReturnsService salesReturns;
    @MockBean private ar.com.dimensiontech.gestion.sales.SalesExchangeService salesExchanges;

    // Additional services are mocked defensively if the MVC slice imports shared configuration.
    @MockBean private BudgetService budgets;
    @MockBean private ar.com.dimensiontech.gestion.budgets.TariffService tariffs;
    @MockBean private InterventionService interventions;
    @MockBean private QualityService quality;
    @MockBean private SupplierService suppliers;
    @MockBean private TreasuryService treasury;
    @MockBean private BankReconciliationService reconciliations;

    private final AuthService.SessionUser actor = new AuthService.SessionUser(
            UUID.fromString("10000000-0000-4000-8000-000000000001"),
            UUID.fromString("10000000-0000-4000-8000-000000000002"),
            "api-test@example.invalid", false);

    @BeforeEach
    void authenticateOnlyTheSyntheticBearerToken() {
        when(auth.authenticate(anyString())).thenReturn(actor);
        when(auth.authenticate(isNull())).thenThrow(
                new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Token requerido"));
    }

    @Test
    void budgetCreationSelectsCurrentTariffByModalityNotByClientSuppliedVersion() throws Exception {
        UUID orderId = UUID.fromString("80000000-0000-4000-8000-000000000001");
        UUID tariffId = UUID.fromString("80000000-0000-4000-8000-000000000002");
        mvc.perform(post("/api/v1/orders/" + orderId + "/budgets/versions/current")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"tariffId":"80000000-0000-4000-8000-000000000002",
                         "lines":[{"type":"MANO_OBRA",
                                   "tariffDetailId":"80000000-0000-4000-8000-000000000003",
                                   "quantity":1.0000}],
                         "conditions":"Cotización de prueba"}
                        """))
                .andExpect(status().isCreated());

        verify(budgets).createVersionForCurrentTariff(eq(actor), eq(orderId), eq(tariffId),
                anyList(), isNull(), eq("Cotización de prueba"));
    }

    @Test
    void tariffVersionEndpointAcceptsOnlyDirectPriceEntries() throws Exception {
        UUID tariffId = UUID.fromString("81000000-0000-4000-8000-000000000001");
        mvc.perform(post("/api/v1/tariffs/" + tariffId + "/versions")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currency":"ARS","formulaType":"IMPORTE_DIRECTO",
                         "reason":"Actualización de tarifa",
                         "details":[{"workCode":"CAMBIO_MODULO","description":"Cambio de módulo",
                                     "amount":50000.00}]}
                        """))
                .andExpect(status().isCreated());

        verify(tariffs).createVersion(eq(actor), eq(tariffId),
                any(ar.com.dimensiontech.gestion.budgets.TariffService.CreateTariffVersion.class));
    }

    @Test
    void tariffVersionEndpointRejectsUnimplementedFormulaTypes() throws Exception {
        mvc.perform(post("/api/v1/tariffs/81000000-0000-4000-8000-000000000001/versions")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"currency":"ARS","formulaType":"PORCENTAJE",
                         "details":[{"workCode":"FRP","description":"Liberación FRP","amount":1000.00}]}
                        """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(tariffs);
    }

    @Test
    void customerCreateMapsAndValidatesThePublicRequest() throws Exception {
        mvc.perform(post("/api/v1/customers")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"firstName":"Ana","lastName":"Prueba","documentType":"OTRO",
                         "documentNumber":"CI-001","documentCountry":"AR",
                         "email":"ana@example.invalid","phone":"1100000000"}
                        """))
                .andExpect(status().isCreated());

        verify(customers).create(eq(actor), any(CustomerService.CreateCustomer.class));
    }

    @Test
    void equipmentCreateMapsTheCatalogIdentifiers() throws Exception {
        mvc.perform(post("/api/v1/equipment")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"typeId":"20000000-0000-4000-8000-000000000001",
                         "brandId":"20000000-0000-4000-8000-000000000002",
                         "modelId":"20000000-0000-4000-8000-000000000003"}
                        """))
                .andExpect(status().isCreated());

        verify(equipment).create(eq(actor), any(EquipmentService.CreateEquipment.class));
    }

    @Test
    void equipmentListExposesTheSearchableCatalogUsedByReception() throws Exception {
        mvc.perform(get("/api/v1/equipment")
                .header("Authorization", "Bearer api-test-token")
                .param("search", "Samsung")
                .param("limit", "25"))
                .andExpect(status().isOk());

        verify(equipment).list(eq(actor), eq("Samsung"), eq(25));
    }

    @Test
    void equipmentUpdateMapsCatalogIdentifiersAndRequiresAnAuthenticatedRequest() throws Exception {
        UUID equipmentId = UUID.fromString("20000000-0000-4000-8000-000000000004");
        mvc.perform(put("/api/v1/equipment/" + equipmentId)
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"typeId":"20000000-0000-4000-8000-000000000001",
                         "brandId":"20000000-0000-4000-8000-000000000002",
                         "modelId":"20000000-0000-4000-8000-000000000003",
                         "color":"Negro","serialNumber":"TEST-IMEI"}
                        """))
                .andExpect(status().isOk());

        verify(equipment).update(eq(actor), eq(equipmentId),
                any(EquipmentService.CreateEquipment.class));
    }

    @Test
    void orderCreateRequiresReceptionConsentsAndMapsTheRequest() throws Exception {
        mvc.perform(post("/api/v1/orders")
                .header("Authorization", "Bearer api-test-token")
                .header("Idempotency-Key", "reception-contract-001")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"branchId":"30000000-0000-4000-8000-000000000001",
                         "customerId":"30000000-0000-4000-8000-000000000002",
                         "equipmentId":"30000000-0000-4000-8000-000000000003",
                         "initialStatusId":"30000000-0000-4000-8000-000000000004",
                         "priority":"NORMAL","intakeChannel":"MOSTRADOR",
                         "declaredFault":"No enciende","declaredHistory":"Falla intermitente",
                         "accessories":"Funda","lockPatternDeclared":false,
                         "diagnosticConsent":true,"dataConsent":true,
                         "conditionsVersion":"v1","generalNotes":"Fixture API"}
                        """))
                .andExpect(status().isCreated());

        verify(orders).create(eq(actor), any(OrderService.CreateOrder.class), eq("reception-contract-001"));
    }

    @Test
    void receptionDetailRequiresBearerAndMapsTheOrderId() throws Exception {
        UUID orderId = UUID.fromString("30000000-0000-4000-8000-000000000005");
        mvc.perform(get("/api/v1/orders/" + orderId + "/reception")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(receptionEvidence).detail(eq(actor), eq(orderId));
    }

    @Test
    void receptionReceivedItemsAreValidatedAndMapped() throws Exception {
        UUID orderId = UUID.fromString("30000000-0000-4000-8000-000000000005");
        mvc.perform(post("/api/v1/orders/" + orderId + "/received-items")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"type":"ACCESORIO","description":"Funda negra","quantity":1,
                         "condition":"BUENO","notes":"Sin daños visibles"}
                        """))
                .andExpect(status().isCreated());
        verify(receptionEvidence).addReceivedItem(eq(actor), eq(orderId),
                any(ReceptionEvidenceService.ReceivedItemCommand.class));
    }

    @Test
    void receptionPhysicalConditionRejectsMissingZone() throws Exception {
        UUID orderId = UUID.fromString("30000000-0000-4000-8000-000000000005");
        mvc.perform(post("/api/v1/orders/" + orderId + "/physical-conditions")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"zone":"","condition":"RAYADO","detail":"Esquina inferior"}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(receptionEvidence);
    }

    @Test
    void orderCatalogEndpointMapsAuthorizedCatalogRequest() throws Exception {
        mvc.perform(get("/api/v1/orders/catalog")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(orders).catalog(eq(actor));
    }

    @Test
    void interventionListEndpointRequiresAuthenticatedOrderScope() throws Exception {
        UUID orderId = UUID.fromString("60000000-0000-4000-8000-000000000001");
        mvc.perform(get("/api/v1/orders/" + orderId + "/interventions")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(interventions).list(eq(actor), eq(orderId));
    }

    @Test
    void workshopQueueEndpointUsesInterventionPermissionAndBranchScope() throws Exception {
        UUID branchId = UUID.fromString("60000000-0000-4000-8000-000000000004");
        mvc.perform(get("/api/v1/branches/" + branchId + "/workshop/orders")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(interventions).ordersForWorkshop(eq(actor), eq(branchId));
    }

    @Test
    void interventionEmployeeCatalogEndpointMapsBranchScope() throws Exception {
        UUID branchId = UUID.fromString("60000000-0000-4000-8000-000000000002");
        mvc.perform(get("/api/v1/branches/" + branchId + "/interventions/catalog")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(interventions).listAssignableEmployees(eq(actor), eq(branchId));
    }

    @Test
    void qualityListEndpointRequiresAuthenticatedOrderScope() throws Exception {
        UUID orderId = UUID.fromString("60000000-0000-4000-8000-000000000003");
        mvc.perform(get("/api/v1/orders/" + orderId + "/quality-controls")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(quality).list(eq(actor), eq(orderId));
    }

    @Test
    void inventoryReservationMapsOrderQuantityAndIdempotency() throws Exception {
        mvc.perform(post("/api/v1/inventory/reservations")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"productId":"40000000-0000-4000-8000-000000000001",
                         "warehouseId":"40000000-0000-4000-8000-000000000002",
                         "orderId":"40000000-0000-4000-8000-000000000003",
                         "interventionId":"40000000-0000-4000-8000-000000000004",
                         "quantity":1.0000,"idempotencyKey":"api-reserve-001"}
                        """))
                .andExpect(status().isConflict());

        verifyNoInteractions(inventory);
    }

    @Test
    void supplierReturnableReceiptLinesAreAvailableThroughTheSupplierApi() throws Exception {
        UUID supplierId = UUID.fromString("51000000-0000-4000-8000-000000000001");
        when(suppliers.returnableReceiptLines(eq(actor), eq(supplierId))).thenReturn(List.of());
        mvc.perform(get("/api/v1/suppliers/" + supplierId + "/returnable-receipt-lines")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(suppliers).returnableReceiptLines(eq(actor), eq(supplierId));
    }

    @Test
    void supplierQuarantineCandidatesAreListedForTheSelectedSupplier() throws Exception {
        UUID supplierId = UUID.fromString("51000000-0000-4000-8000-000000000001");
        when(suppliers.supplierQuarantineCandidates(eq(actor), eq(supplierId))).thenReturn(List.of());
        mvc.perform(get("/api/v1/suppliers/" + supplierId + "/quarantine-candidates")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(suppliers).supplierQuarantineCandidates(eq(actor), eq(supplierId));
    }

    @Test
    void supplierReturnCreationMapsRejectedReceiptLines() throws Exception {
        UUID supplierId = UUID.fromString("51000000-0000-4000-8000-000000000001");
        UUID receiptId = UUID.fromString("51000000-0000-4000-8000-000000000002");
        UUID detailId = UUID.fromString("51000000-0000-4000-8000-000000000003");
        when(suppliers.createSupplierReturn(eq(actor), eq(supplierId), any()))
                .thenReturn(new SupplierService.SupplierReturn(
                        UUID.fromString("51000000-0000-4000-8000-000000000004"), supplierId,
                        UUID.fromString("51000000-0000-4000-8000-000000000005"), receiptId,
                        "DP-TEST0001", "PREPARADA", "Producto defectuoso", null, null,
                        java.time.Instant.parse("2026-11-22T12:00:00Z"), "a".repeat(64), List.of()));
        mvc.perform(post("/api/v1/suppliers/" + supplierId + "/returns")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"receiptId":"51000000-0000-4000-8000-000000000002",
                         "reason":"Producto recibido con daño físico",
                         "idempotencyKey":"supplier-return-001",
                         "lines":[{"receiptDetailId":"51000000-0000-4000-8000-000000000003",
                                   "quantity":1.0000,"reason":"Pantalla quebrada"}]}
                        """))
                .andExpect(status().isCreated());
        verify(suppliers).createSupplierReturn(eq(actor), eq(supplierId), any());
    }

    @Test
    void supplierReturnFromEvaluatedQuarantineRequiresReceiptAndItems() throws Exception {
        UUID supplierId = UUID.fromString("51000000-0000-4000-8000-000000000001");
        UUID receiptId = UUID.fromString("51000000-0000-4000-8000-000000000002");
        UUID quarantineId = UUID.fromString("51000000-0000-4000-8000-000000000007");
        when(suppliers.createSupplierReturnFromQuarantine(eq(actor), eq(supplierId), any()))
                .thenReturn(new SupplierService.SupplierReturn(
                        UUID.fromString("51000000-0000-4000-8000-000000000008"), supplierId,
                        UUID.fromString("51000000-0000-4000-8000-000000000005"), receiptId,
                        "DP-TEST0003", "PREPARADA", "Falla posterior", null, null,
                        java.time.Instant.parse("2026-11-22T12:00:00Z"), "c".repeat(64), List.of()));
        mvc.perform(post("/api/v1/suppliers/" + supplierId + "/returns/quarantine")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"receiptId":"51000000-0000-4000-8000-000000000002",
                         "reason":"Falla detectada luego de la recepción",
                         "idempotencyKey":"supplier-quarantine-return-001",
                         "inventoryReturnIds":["51000000-0000-4000-8000-000000000007"]}
                        """))
                .andExpect(status().isCreated());
        verify(suppliers).createSupplierReturnFromQuarantine(eq(actor), eq(supplierId), any());
    }

    @Test
    void supplierCreditNoteCreationMapsReturnInvoiceAndIdempotency() throws Exception {
        UUID supplierId = UUID.fromString("51000000-0000-4000-8000-000000000001");
        UUID returnId = UUID.fromString("51000000-0000-4000-8000-000000000009");
        UUID invoiceId = UUID.fromString("51000000-0000-4000-8000-000000000010");
        when(suppliers.createSupplierCreditNote(eq(actor), eq(supplierId), eq(returnId), any()))
                .thenReturn(new SupplierService.SupplierCreditNote(
                        UUID.fromString("51000000-0000-4000-8000-000000000011"), supplierId, returnId,
                        invoiceId, "NOTA_CREDITO", 1, "0001-00001234",
                        java.time.LocalDate.parse("2026-11-22"), "ARS",
                        new java.math.BigDecimal("12500.00"), "PENDIENTE", null, null, "d".repeat(64)));
        mvc.perform(post("/api/v1/suppliers/" + supplierId + "/returns/" + returnId + "/credit-notes")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"invoiceId":"51000000-0000-4000-8000-000000000010",
                         "issueDate":"2026-11-22","pointOfSale":1,"number":"0001-00001234",
                         "currency":"ARS","amount":12500.00,"fileId":null,
                         "idempotencyKey":"supplier-credit-note-001"}
                        """))
                .andExpect(status().isCreated());
        verify(suppliers).createSupplierCreditNote(eq(actor), eq(supplierId), eq(returnId), any());
    }

    @Test
    void supplierCreditNoteValidationUsesTheCreditNoteId() throws Exception {
        UUID creditNoteId = UUID.fromString("51000000-0000-4000-8000-000000000011");
        when(suppliers.validateSupplierCreditNote(eq(actor), eq(creditNoteId)))
                .thenReturn(new SupplierService.SupplierCreditNote(
                        creditNoteId, UUID.fromString("51000000-0000-4000-8000-000000000001"),
                        UUID.fromString("51000000-0000-4000-8000-000000000009"),
                        UUID.fromString("51000000-0000-4000-8000-000000000010"),
                        "NOTA_CREDITO", 1, "0001-00001234",
                        java.time.LocalDate.parse("2026-11-22"), "ARS",
                        new java.math.BigDecimal("12500.00"), "VALIDADA",
                        UUID.fromString("51000000-0000-4000-8000-000000000012"), null, "d".repeat(64)));
        mvc.perform(post("/api/v1/suppliers/credit-notes/" + creditNoteId + "/validate")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());
        verify(suppliers).validateSupplierCreditNote(eq(actor), eq(creditNoteId));
    }

    @Test
    void supplierCreditNoteReversalRequiresIdempotencyKeyAndMapsCreditNoteId() throws Exception {
        UUID creditNoteId = UUID.fromString("51000000-0000-4000-8000-000000000011");
        when(suppliers.reverseSupplierCreditNote(eq(actor), eq(creditNoteId), eq("reverse-credit-note-001")))
                .thenReturn(new SupplierService.SupplierCreditNote(
                        creditNoteId, UUID.fromString("51000000-0000-4000-8000-000000000001"),
                        UUID.fromString("51000000-0000-4000-8000-000000000009"),
                        UUID.fromString("51000000-0000-4000-8000-000000000010"),
                        "NOTA_CREDITO", 1, "0001-00001234",
                        java.time.LocalDate.parse("2026-11-22"), "ARS",
                        new java.math.BigDecimal("12500.00"), "REVERSADA",
                        UUID.fromString("51000000-0000-4000-8000-000000000012"),
                        UUID.fromString("51000000-0000-4000-8000-000000000013"), "d".repeat(64)));
        mvc.perform(post("/api/v1/suppliers/credit-notes/" + creditNoteId + "/reverse")
                .header("Authorization", "Bearer api-test-token")
                .header("Idempotency-Key", "reverse-credit-note-001"))
                .andExpect(status().isOk());
        verify(suppliers).reverseSupplierCreditNote(eq(actor), eq(creditNoteId), eq("reverse-credit-note-001"));
    }

    @Test
    void supplierReturnFromQuarantineRejectsAnEmptyUnitList() throws Exception {
        mvc.perform(post("/api/v1/suppliers/51000000-0000-4000-8000-000000000001/returns/quarantine")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"receiptId":"51000000-0000-4000-8000-000000000002",
                         "reason":"Falla posterior","idempotencyKey":"supplier-quarantine-return-empty",
                         "inventoryReturnIds":[]}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(suppliers);
    }

    @Test
    void supplierReturnCreationRejectsMissingLines() throws Exception {
        mvc.perform(post("/api/v1/suppliers/51000000-0000-4000-8000-000000000001/returns")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"receiptId":"51000000-0000-4000-8000-000000000002",
                         "reason":"Producto defectuoso","idempotencyKey":"supplier-return-002","lines":[]}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(suppliers);
    }

    @Test
    void supplierReturnDispatchAndConfirmationRequireTheirEvidence() throws Exception {
        UUID returnId = UUID.fromString("51000000-0000-4000-8000-000000000006");
        UUID supplierId = UUID.fromString("51000000-0000-4000-8000-000000000001");
        UUID receiptId = UUID.fromString("51000000-0000-4000-8000-000000000002");
        SupplierService.SupplierReturn response = new SupplierService.SupplierReturn(
                returnId, supplierId, UUID.fromString("51000000-0000-4000-8000-000000000005"),
                receiptId, "DP-TEST0002", "ENVIADA", "Producto defectuoso", "REM-DEV-01",
                null, java.time.Instant.parse("2026-11-22T12:00:00Z"), "b".repeat(64), List.of());
        when(suppliers.markSupplierReturnSent(eq(actor), eq(returnId), eq("REM-DEV-01"))).thenReturn(response);
        when(suppliers.confirmSupplierReturn(eq(actor), eq(returnId), eq("CONSTANCIA-01")))
                .thenReturn(new SupplierService.SupplierReturn(
                        returnId, supplierId, response.purchaseOrderId(), receiptId,
                        "DP-TEST0002", "CONFIRMADA", "Producto defectuoso", "REM-DEV-01",
                        "CONSTANCIA-01", response.createdAt(), "b".repeat(64), List.of()));
        mvc.perform(post("/api/v1/suppliers/returns/" + returnId + "/dispatch")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"dispatchNote":"REM-DEV-01"}
                        """)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/suppliers/returns/" + returnId + "/confirm")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"supplierReference":"CONSTANCIA-01"}
                        """)).andExpect(status().isOk());
        verify(suppliers).markSupplierReturnSent(eq(actor), eq(returnId), eq("REM-DEV-01"));
        verify(suppliers).confirmSupplierReturn(eq(actor), eq(returnId), eq("CONSTANCIA-01"));
    }

    @Test
    void purchaseCreationMapsLinesAndBranch() throws Exception {
        mvc.perform(post("/api/v1/purchases")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"supplierId":"50000000-0000-4000-8000-000000000001",
                         "branchId":"50000000-0000-4000-8000-000000000002",
                         "currency":"ARS","shipping":0.00,
                         "lines":[{"productId":"50000000-0000-4000-8000-000000000003",
                                   "quantity":1.0000,"unitCost":100.00}]}
                        """))
                .andExpect(status().isCreated());

        verify(purchases).create(eq(actor), any(PurchaseService.CreatePurchase.class));
    }

    @Test
    void purchaseReceiptMapsAcceptedRejectedAndReceivedQuantities() throws Exception {
        mvc.perform(post("/api/v1/purchases/60000000-0000-4000-8000-000000000001/receipts")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"warehouseId":"60000000-0000-4000-8000-000000000002",
                         "supplierDeliveryNote":"REM-TEST-001","idempotencyKey":"api-receipt-001",
                         "lines":[{"purchaseLineId":"60000000-0000-4000-8000-000000000003",
                                   "receivedQuantity":2.0000,"acceptedQuantity":1.0000,
                                   "rejectedQuantity":1.0000,"notes":"Fixture sintético"}]}
                        """))
                .andExpect(status().isCreated());

        verify(purchases).receivePartial(eq(actor), eq(UUID.fromString(
                "60000000-0000-4000-8000-000000000001")),
                any(PurchaseService.ReceiveCommand.class));
    }

    @Test
    void cashSessionOpenMapsBoxPosAndInitialFund() throws Exception {
        mvc.perform(post("/api/v1/cash/sessions")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"boxId":"70000000-0000-4000-8000-000000000001",
                         "posId":"70000000-0000-4000-8000-000000000002",
                         "initialFund":1000.00}
                        """))
                .andExpect(status().isCreated());

        verify(cash).openSession(eq(actor), any(CashService.OpenSession.class));
    }

    @Test
    void cashMovementMapsReasonDirectionAndIdempotency() throws Exception {
        mvc.perform(post("/api/v1/cash/sessions/80000000-0000-4000-8000-000000000001/movements")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount":250.00,"direction":"entrada",
                         "reason":"Ajuste sintético","idempotencyKey":"api-cash-001"}
                        """))
                .andExpect(status().isCreated());

        verify(cash).createManualMovement(eq(actor), eq(UUID.fromString(
                "80000000-0000-4000-8000-000000000001")),
                any(CashService.ManualMovement.class));
    }

    @Test
    void cashSaleMapsSessionPaymentAndLines() throws Exception {
        mvc.perform(post("/api/v1/sales")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cashSessionId":"90000000-0000-4000-8000-000000000001",
                         "warehouseId":"90000000-0000-4000-8000-000000000002",
                         "customerId":"90000000-0000-4000-8000-000000000003",
                         "idempotencyKey":"api-sale-001",
                         "payments":[
                           {"paymentMethodId":"90000000-0000-4000-8000-000000000004","amount":60.00},
                           {"paymentMethodId":"90000000-0000-4000-8000-000000000006","amount":40.00}],
                         "lines":[{"productId":"90000000-0000-4000-8000-000000000005",
                                   "quantity":1.0000}]}
                        """))
                .andExpect(status().isCreated());

        verify(sales).createCashSale(eq(actor), any(SalesService.CreateSale.class));
    }

    @Test
    void productExchangeMapsReturnedAndReplacementProductsAndSplitDifferencePayment() throws Exception {
        mvc.perform(post("/api/v1/sales/90000000-0000-4000-8000-000000000010/exchanges")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cashSessionId":"90000000-0000-4000-8000-000000000001",
                         "warehouseId":"90000000-0000-4000-8000-000000000002",
                         "reason":"Cambio por decisión del cliente",
                         "idempotencyKey":"api-exchange-001",
                         "returnLines":[{"saleDetailId":"90000000-0000-4000-8000-000000000011",
                                         "quantity":1.0000,"productCondition":"BUENO"}],
                         "replacementLines":[{"productId":"90000000-0000-4000-8000-000000000012",
                                              "quantity":1.0000}],
                         "payments":[{"paymentMethodId":"90000000-0000-4000-8000-000000000013",
                                      "amount":250.00}]}
                        """))
                .andExpect(status().isCreated());

        verify(salesExchanges).exchange(eq(actor), eq(UUID.fromString(
                "90000000-0000-4000-8000-000000000010")),
                any(ar.com.dimensiontech.gestion.sales.SalesExchangeService.ExchangeCommand.class));
    }

    @Test
    void inventoryQuarantineWriteOffRequiresAnAuditedReason() throws Exception {
        UUID returnId = UUID.fromString("90000000-0000-4000-8000-000000000036");
        UUID productId = UUID.fromString("90000000-0000-4000-8000-000000000037");
        UUID warehouseId = UUID.fromString("90000000-0000-4000-8000-000000000038");
        UUID movementId = UUID.fromString("90000000-0000-4000-8000-000000000039");
        when(inventory.writeOffQuarantine(eq(actor), eq(returnId), any()))
                .thenReturn(new InventoryService.QuarantineWriteOffResult(returnId, productId,
                        warehouseId, new java.math.BigDecimal("1.0000"), movementId,
                        java.time.Instant.parse("2026-11-22T12:00:00Z")));
        mvc.perform(post("/api/v1/inventory/quarantine/" + returnId + "/write-off")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"Placa irrecuperable; se autoriza su baja definitiva."}
                        """))
                .andExpect(status().isOk());
        verify(inventory).writeOffQuarantine(eq(actor), eq(returnId), any());
    }

    @Test
    void inventoryQuarantineWriteOffRejectsBlankReason() throws Exception {
        mvc.perform(post("/api/v1/inventory/quarantine/90000000-0000-4000-8000-000000000036/write-off")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"  "}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(inventory);
    }

    @Test
    void inventoryQuarantineEvaluationRequiresTechnicalObservations() throws Exception {
        UUID returnId = UUID.fromString("90000000-0000-4000-8000-000000000035");
        when(inventory.evaluateQuarantine(eq(actor), eq(returnId), any()))
                .thenReturn(new InventoryService.QuarantineEvaluationResult(returnId, "evaluacion",
                        java.time.Instant.parse("2026-11-22T12:00:00Z")));
        mvc.perform(post("/api/v1/inventory/quarantine/" + returnId + "/evaluate")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"observations":"Se probó encendido, carga y funcionamiento; resultado correcto."}
                        """))
                .andExpect(status().isOk());
        verify(inventory).evaluateQuarantine(eq(actor), eq(returnId), any());
    }

    @Test
    void inventoryQuarantineEvaluationRejectsBlankObservations() throws Exception {
        mvc.perform(post("/api/v1/inventory/quarantine/90000000-0000-4000-8000-000000000035/evaluate")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"observations":"   "}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(inventory);
    }

    @Test
    void supplierReceiptOriginLookupIsScopedToTheRequestedBranch() throws Exception {
        UUID branchId = UUID.fromString("90000000-0000-4000-8000-000000000044");
        when(inventory.supplierReceiptOrigins(eq(actor), eq(branchId))).thenReturn(List.of());
        mvc.perform(get("/api/v1/inventory/supplier-receipt-origins")
                .header("Authorization", "Bearer api-test-token")
                .param("branchId", branchId.toString()))
                .andExpect(status().isOk());
        verify(inventory).supplierReceiptOrigins(eq(actor), eq(branchId));
    }

    @Test
    void supplierStockQuarantineRequiresProductWarehouseReceiptAndReason() throws Exception {
        UUID productId = UUID.fromString("90000000-0000-4000-8000-000000000041");
        UUID warehouseId = UUID.fromString("90000000-0000-4000-8000-000000000042");
        UUID receiptDetailId = UUID.fromString("90000000-0000-4000-8000-000000000043");
        mvc.perform(post("/api/v1/inventory/quarantine/supplier-stock")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"productId":"90000000-0000-4000-8000-000000000041",
                         "warehouseId":"90000000-0000-4000-8000-000000000042",
                         "receiptDetailId":"90000000-0000-4000-8000-000000000043",
                         "quantity":1.0000,"reason":"Falla detectada luego de la recepción",
                         "idempotencyKey":"supplier-quarantine-contract-1"}
                        """))
                .andExpect(status().isOk());
        verify(inventory).quarantineSupplierStock(eq(actor), any());
    }

    @Test
    void supplierStockQuarantineRejectsMissingReceiptOrigin() throws Exception {
        mvc.perform(post("/api/v1/inventory/quarantine/supplier-stock")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"productId":"90000000-0000-4000-8000-000000000041",
                         "warehouseId":"90000000-0000-4000-8000-000000000042",
                         "quantity":1.0000,"reason":"Falla detectada luego de la recepción",
                         "idempotencyKey":"supplier-quarantine-contract-2"}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(inventory);
    }

    @Test
    void inventoryQuarantineListIsScopedToTheRequestedBranch() throws Exception {
        UUID branchId = UUID.fromString("90000000-0000-4000-8000-000000000030");
        when(inventory.quarantine(eq(actor), eq(branchId))).thenReturn(java.util.List.of());
        mvc.perform(get("/api/v1/inventory/quarantine")
                .header("Authorization", "Bearer api-test-token")
                .param("branchId", branchId.toString()))
                .andExpect(status().isOk());
        verify(inventory).quarantine(eq(actor), eq(branchId));
    }

    @Test
    void inventoryQuarantineReleaseRequiresDestinationAndReason() throws Exception {
        UUID returnId = UUID.fromString("90000000-0000-4000-8000-000000000031");
        UUID productId = UUID.fromString("90000000-0000-4000-8000-000000000032");
        UUID quarantineId = UUID.fromString("90000000-0000-4000-8000-000000000033");
        UUID destinationId = UUID.fromString("90000000-0000-4000-8000-000000000034");
        when(inventory.releaseQuarantine(eq(actor), eq(returnId), any()))
                .thenReturn(new InventoryService.QuarantineReleaseResult(returnId, productId,
                        quarantineId, destinationId, new java.math.BigDecimal("1.0000"),
                        "reparacion", java.time.Instant.parse("2026-11-22T12:00:00Z")));
        mvc.perform(post("/api/v1/inventory/quarantine/" + returnId + "/release")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"destinationWarehouseId":"90000000-0000-4000-8000-000000000034",
                         "reason":"Reparación comprobada y aprobada"}
                        """))
                .andExpect(status().isOk());
        verify(inventory).releaseQuarantine(eq(actor), eq(returnId), any());
    }

    @Test
    void inventoryQuarantineReleaseRejectsMissingDestination() throws Exception {
        mvc.perform(post("/api/v1/inventory/quarantine/90000000-0000-4000-8000-000000000031/release")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"reason":"Sin depósito de destino"}
                        """))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(inventory);
    }

    @Test
    void saleCancellationRequiresAndMapsTheConditionOfEveryReturnedProduct() throws Exception {
        UUID saleId = UUID.fromString("90000000-0000-4000-8000-000000000020");
        UUID detailId = UUID.fromString("90000000-0000-4000-8000-000000000021");
        mvc.perform(post("/api/v1/sales/" + saleId + "/cancel")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"refundType":"SALDO_FAVOR",
                         "reason":"Anulación con producto defectuoso",
                         "idempotencyKey":"api-cancel-001",
                         "lines":[{"saleDetailId":"90000000-0000-4000-8000-000000000021",
                                   "productCondition":"DEFECTUOSO"}]}
                        """))
                .andExpect(status().isOk());

        verify(salesReturns).cancel(eq(actor), eq(saleId),
                org.mockito.ArgumentMatchers.argThat(command -> command.lines().size() == 1
                        && command.lines().get(0).saleDetailId().equals(detailId)
                        && command.lines().get(0).productCondition().equals("DEFECTUOSO")));
    }

    @Test
    void saleCancellationRejectsMissingProductConditionsAtTheApiBoundary() throws Exception {
        mvc.perform(post("/api/v1/sales/90000000-0000-4000-8000-000000000020/cancel")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"refundType":"SALDO_FAVOR",
                         "reason":"Anulación sin condición",
                         "idempotencyKey":"api-cancel-missing-condition"}
                        """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(salesReturns);
    }

    @Test
    void saleAcceptsMissingCustomerAtTheApiBoundary() throws Exception {
        mvc.perform(post("/api/v1/sales")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cashSessionId":"90000000-0000-4000-8000-000000000001",
                         "warehouseId":"90000000-0000-4000-8000-000000000002",
                         "paymentMethodId":"90000000-0000-4000-8000-000000000004",
                         "idempotencyKey":"api-sale-missing-customer",
                         "lines":[{"productId":"90000000-0000-4000-8000-000000000005",
                                   "quantity":1.0000}]}
                        """))
                .andExpect(status().isCreated());

        verify(sales).createCashSale(eq(actor), argThat(command -> command.customerId() == null));
    }

    @Test
    void missingBearerTokenIsRejectedBeforeCallingBusinessService() throws Exception {
        mvc.perform(post("/api/v1/customers")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"firstName":"Ana","lastName":"Prueba","documentType":"OTRO",
                         "documentNumber":"CI-002","documentCountry":"AR"}
                        """))
                .andExpect(status().isUnauthorized());

        verify(customers, never()).create(any(), any());
    }

    @Test
    void invalidCustomerRequestIsRejectedByBeanValidation() throws Exception {
        mvc.perform(post("/api/v1/customers")
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"lastName":"Prueba","documentType":"OTRO",
                         "documentNumber":"CI-003","documentCountry":"AR"}
                        """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(customers);
    }

    @Test
    void customerUpdateMapsTheCustomerIdAndValidatedRequest() throws Exception {
        UUID customerId = UUID.fromString("10000000-0000-4000-8000-000000000010");
        mvc.perform(put("/api/v1/customers/" + customerId)
                .header("Authorization", "Bearer api-test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"firstName":"Ana","lastName":"Actualizada","documentType":"DNI",
                         "documentNumber":"12345678","documentCountry":"AR",
                         "email":"ana@example.invalid","phone":"1199999999"}
                        """))
                .andExpect(status().isOk());

        verify(customers).update(eq(actor), eq(customerId), any(CustomerService.CreateCustomer.class));
    }

    @Test
    void cashCatalogRequiresAuthenticatedBranchScopedRequest() throws Exception {
        UUID branchId = UUID.fromString("70000000-0000-4000-8000-000000000010");
        mvc.perform(get("/api/v1/cash/catalog")
                .header("Authorization", "Bearer api-test-token")
                .param("branchId", branchId.toString()))
                .andExpect(status().isOk());

        verify(cash).catalog(eq(actor), eq(branchId));
    }



    @Test
    void reconciliationCandidateLookupMapsBothResourceIdentifiers() throws Exception {
        UUID reconciliationId = UUID.fromString("71000000-0000-4000-8000-000000000010");
        UUID detailId = UUID.fromString("71000000-0000-4000-8000-000000000011");
        mvc.perform(get("/api/v1/treasury/reconciliations/" + reconciliationId
                + "/details/" + detailId + "/candidates")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk());

        verify(reconciliations).candidates(eq(actor), eq(reconciliationId), eq(detailId));
    }


    @Test
    void saleCancellationLinesReturnOnlyUnreturnedQuantities() throws Exception {
        UUID saleId = UUID.fromString("73000000-0000-4000-8000-000000000010");
        UUID detailId = UUID.fromString("73000000-0000-4000-8000-000000000011");
        when(salesReturns.cancellationLines(eq(actor), eq(saleId))).thenReturn(List.of(
                new SalesReturnsService.SaleCancellationLine(detailId, "SKU-CI",
                        "Módulo sintético", new BigDecimal("1.5000"))));

        mvc.perform(get("/api/v1/sales/" + saleId + "/cancellation-lines")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].saleDetailId").value(detailId.toString()))
                .andExpect(jsonPath("$[0].remainingQuantity").value(1.5));

        verify(salesReturns).cancellationLines(eq(actor), eq(saleId));
    }

    @Test
    void customerAccountEndpointReturnsCurrencyScopedBalances() throws Exception {
        UUID customerId = UUID.fromString("72000000-0000-4000-8000-000000000010");
        var account = new CustomerAccountService.CustomerAccount(customerId, List.of(),
                List.of(new CustomerAccountService.CustomerAccountCurrencyBalance(
                        "ARS", new BigDecimal("1250.00"), new BigDecimal("250.00"),
                        new BigDecimal("1000.00"))), true);
        when(customerAccounts.statement(eq(actor), eq(customerId))).thenReturn(account);

        mvc.perform(get("/api/v1/customers/" + customerId + "/account")
                .header("Authorization", "Bearer api-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balances[0].currency").value("ARS"))
                .andExpect(jsonPath("$.balances[0].receivableOutstanding").value(1250.0))
                .andExpect(jsonPath("$.balances[0].availableCredit").value(250.0))
                .andExpect(jsonPath("$.complete").value(true));

        verify(customerAccounts).statement(eq(actor), eq(customerId));
    }

    @Test
    void customerAccountEndpointRejectsMissingAuthentication() throws Exception {
        mvc.perform(get("/api/v1/customers/72000000-0000-4000-8000-000000000010/account"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(customerAccounts);
    }

}

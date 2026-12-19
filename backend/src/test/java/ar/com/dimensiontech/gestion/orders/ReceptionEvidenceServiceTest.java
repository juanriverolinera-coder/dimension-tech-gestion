package ar.com.dimensiontech.gestion.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class ReceptionEvidenceServiceTest {
    @TempDir Path storage;
    @Mock JdbcTemplate jdbc;
    @Mock AuthService auth;

    private final UUID orderId = UUID.fromString("50000000-0000-4000-8000-000000000001");
    private final UUID branchId = UUID.fromString("50000000-0000-4000-8000-000000000002");
    private final AuthService.SessionUser actor = new AuthService.SessionUser(
            UUID.fromString("50000000-0000-4000-8000-000000000003"),
            UUID.fromString("50000000-0000-4000-8000-000000000004"),
            "reception-evidence@example.invalid", false);
    private ReceptionEvidenceService service;

    @BeforeEach
    @SuppressWarnings({"rawtypes", "unchecked"})
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        service = new ReceptionEvidenceService(jdbc, auth, storage.toString(), new com.fasterxml.jackson.databind.ObjectMapper(), null);
        doAnswer(invocation -> {
            RowMapper mapper = invocation.getArgument(1);
            ResultSet rs = org.mockito.Mockito.mock(ResultSet.class);
            org.mockito.Mockito.when(rs.getObject("sucursal_id", UUID.class)).thenReturn(branchId);
            return List.of(mapper.mapRow(rs, 0));
        }).when(jdbc).query(anyString(), any(RowMapper.class), any(Object[].class));
    }

    @Test
    void acceptsTheNewGradesAndKeepsPreviousResultsReadable() throws Exception {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var inspection = json.readValue("""
                {"checks":{"CAMARA_FRONTAL":"BIEN","PANEL_TACTIL":"REGULAR","ACELEROMETRO":"MALO"},
                 "additionalInfo":"Pantalla intermitente"}
                """, ReceptionInspection.class);
        assertEquals(ReceptionInspection.Result.REGULAR,
                inspection.checks().get(ReceptionInspection.Component.PANEL_TACTIL));
        assertEquals("Pantalla intermitente", inspection.additionalInfo());
        var previous = json.readValue("""
                {"checks":{"PANTALLA":"NO_TESTEABLE"}}
                """, ReceptionInspection.class);
        assertEquals(ReceptionInspection.Result.NO_TESTEABLE,
                previous.checks().get(ReceptionInspection.Component.PANTALLA));
        var summary = new ReceptionInspection.Summary(previous.checks(), null, null, null, null);
        org.junit.jupiter.api.Assertions.assertFalse(json.valueToTree(summary).has("additionalInfo"));
    }

    @Test
    void workshopPhotoRequiresBranchWorkPermissionAndCannotAttachDocuments() {
        var jpeg = new MockMultipartFile("file", "ot.jpg", "image/jpeg", new byte[]{-1, -40, -1, 1});
        var saved = service.workshopPhoto(actor, orderId, jpeg);
        assertEquals("FOTO", saved.category());
        assertEquals(false, saved.initial());
        verify(auth).requirePermission(actor, "intervenciones.ver", branchId);
        verify(auth).requirePermission(actor, "intervenciones.trabajar", branchId);
        verify(auth, never()).requirePermission(actor, "ordenes.crear", branchId);
        var pdf = new MockMultipartFile("file", "x.jpg", "image/jpeg", "%PDF-".getBytes());
        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, assertThrows(ResponseStatusException.class,
                () -> service.workshopPhoto(actor, orderId, pdf)).getStatusCode());
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(auth)
                .requirePermission(actor, "intervenciones.trabajar", branchId);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> service.workshopPhoto(actor, orderId, jpeg)).getStatusCode());
    }

    @Test
    void photoUploadWritesPrivateFileAndPersistsMetadata() throws Exception {
        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 13, 10, 26, 10, 0, 1};
        var upload = new MockMultipartFile("file", "../frente.png", "application/octet-stream", png);

        var saved = service.upload(actor, orderId, upload, "FOTO", "Vista frontal");

        assertEquals("frente.png", saved.name());
        assertEquals("image/png", saved.mimeType());
        assertEquals("FOTO", saved.category());
        try (var files = Files.walk(storage)) {
            assertEquals(1, files.filter(Files::isRegularFile).count());
        }
        verify(auth).requirePermission(actor, "ordenes.crear", branchId);
        verify(jdbc, org.mockito.Mockito.times(3)).update(anyString(), any(Object[].class));
    }

    @Test
    void photoUploadRejectsPdfBeforeWritingAnyMetadata() {
        byte[] pdf = "%PDF-1.7".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        var upload = new MockMultipartFile("file", "documento.pdf", "application/pdf", pdf);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.upload(actor, orderId, upload, "FOTO", null));

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, error.getStatusCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void photoUploadRequiresReceptionPermissionBeforePersisting() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Sin permiso"))
                .when(auth).requirePermission(actor, "ordenes.crear", branchId);
        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4e, 0x47, 13, 10, 26, 10};
        var upload = new MockMultipartFile("file", "frente.png", "image/png", png);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.upload(actor, orderId, upload, "FOTO", null));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertTrue(Files.notExists(storage.resolve("reception")));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}

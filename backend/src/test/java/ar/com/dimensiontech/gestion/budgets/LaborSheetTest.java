package ar.com.dimensiontech.gestion.budgets;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import ar.com.dimensiontech.gestion.auth.AuthService;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class LaborSheetTest {
    private static final String HEADER = "Tipo de Servicio,Tipo de Equipo,Particular,Taller/Local,Comisión,Gremio";

    @Test
    void excelWithShiftedHeadersAndMixedCellTypes() throws Exception {
        try (var book = new XSSFWorkbook(); var buffer = new ByteArrayOutputStream()) {
            var sheet = book.createSheet();
            sheet.createRow(0).createCell(0).setCellValue("Dimensión Tech");
            sheet.createRow(1).createCell(0).setCellValue("Fecha de vigencia");
            var headers = sheet.createRow(4);
            int column = 1;
            for (String title : HEADER.split(",")) headers.createCell(column++).setCellValue(title);
            var data = sheet.createRow(5);
            data.createCell(1).setCellValue("Cambio de módulo");
            data.createCell(2).setCellValue("Celular");
            data.createCell(3).setCellValue("$24.500,00");
            data.createCell(4).setCellValue("$54.486,60");
            data.createCell(5).setCellValue(1234.56);
            data.createCell(6).setCellValue(987);
            sheet.createRow(9).createCell(1).setCellValue("Nota aclaratoria");
            book.write(buffer);
            var result = LaborSheet.read("ejemplo.xlsx", buffer.toByteArray());
            assertEquals(3, result.omitted());
            assertEquals(1, result.lines().size());
            assertEquals("[24500.00, 54486.60, 1234.56, 987.00]", result.lines().getFirst().prices().toString());
        }
    }

    @Test
    void csvQuotedAmountsAndInvalidPrice() {
        String csv = "Título\n" + HEADER + "\nLimpieza,PC,\"$24.500,00\",\"$54.486,60\",300,200\nNota";
        var result = LaborSheet.read("lista.csv", csv.getBytes(StandardCharsets.UTF_8));
        assertEquals(new BigDecimal("54486.60"), result.lines().getFirst().prices().get(1));
        assertThrows(ResponseStatusException.class, () -> LaborSheet.read("lista.csv",
                csv.replace("300", "error").getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void onlyAdminCanPreviewOrConfirm() {
        var auth = mock(AuthService.class);
        var actor = mock(AuthService.SessionUser.class);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(auth).requireAdministrator(actor);
        var importer = new LaborImportService(auth, null, null, null);
        assertThrows(ResponseStatusException.class, () -> importer.process(actor, null, null));
        assertThrows(ResponseStatusException.class, () -> importer.process(actor, null, "revision"));
    }
}

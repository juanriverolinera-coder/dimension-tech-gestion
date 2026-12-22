package ar.com.dimensiontech.gestion.budgets;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import org.apache.commons.csv.CSVFormat;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class LaborSheet {
    static final List<String> CODES = List.of("PARTICULAR", "TALLER_LOCAL", "COMISION", "GREMIO");
    private static final List<String> HEADERS = List.of("tipo de servicio", "tipo de equipo",
            "particular", "taller/local", "comision", "gremio");
    private static final int LIMIT = 5000;
    record Line(int number, String service, String equipment, List<BigDecimal> prices) {}
    record Data(List<Line> lines, int omitted) {}

    static String clean(String text) {
        return text.replace("\uFEFF", "").replaceAll("(?U)\\s+", " ").trim();
    }

    static String normalize(String text) {
        return Normalizer.normalize(clean(text), Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).replaceAll(" */ *", "/");
    }

    static Data read(String filename, byte[] bytes) {
        try {
            if (filename.toLowerCase(Locale.ROOT).endsWith(".xlsx")) return excel(bytes);
            if (filename.toLowerCase(Locale.ROOT).endsWith(".csv")) return csv(bytes);
            throw error("Seleccioná una planilla .xlsx o .csv.");
        } catch (ResponseStatusException e) {
            throw e;
        } catch (IOException | RuntimeException e) {
            throw error("No se pudo leer la planilla. Revisá el formato y los encabezados.");
        }
    }

    private static Data excel(byte[] bytes) throws IOException {
        // Bound expanded input before POI materializes the workbook in memory.
        try (var zip = new java.util.zip.ZipInputStream(new ByteArrayInputStream(bytes))) {
            byte[] buffer = new byte[8192];
            int expanded = 0;
            while (zip.getNextEntry() != null) {
                int read;
                while ((read = zip.read(buffer)) != -1) {
                    expanded += read;
                    if (expanded > 32 * 1024 * 1024) throw error("El Excel descomprimido supera 32 MB.");
                }
            }
        }
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (Sheet sheet : workbook) {
                var reader = new LaborSheet();
                for (Row row : sheet) {
                    if (row.getRowNum() >= LIMIT || row.getLastCellNum() > 128) throw limit();
                    List<String> cells = new ArrayList<>();
                    for (int i = 0; i < row.getLastCellNum(); i++) {
                        Cell c = row.getCell(i);
                        if (c == null) { cells.add(""); continue; }
                        if (c instanceof org.apache.poi.xssf.usermodel.XSSFCell x
                                && c.getCellType() == CellType.FORMULA && x.getRawValue() == null) {
                            cells.add("#ERROR");
                            continue;
                        }
                        var type = c.getCellType() == CellType.FORMULA ? c.getCachedFormulaResultType() : c.getCellType();
                        cells.add(switch (type) {
                            case NUMERIC -> BigDecimal.valueOf(c.getNumericCellValue())
                                    .setScale(2, RoundingMode.HALF_UP).toPlainString();
                            case STRING -> c.getStringCellValue();
                            case BLANK -> "";
                            default -> "#ERROR";
                        });
                    }
                    reader.accept(row.getRowNum() + 1, cells);
                }
                if (reader.columns != null) return reader.finish();
            }
            throw missing();
        }
    }

    private static Data csv(byte[] bytes) throws IOException {
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            text = new String(bytes, Charset.forName("windows-1252"));
        }
        String header = text.lines().filter(line -> normalize(line).contains("tipo de servicio")
                && normalize(line).contains("particular")).findFirst().orElseThrow(LaborSheet::missing);
        char separator = header.contains(";") ? ';' : header.contains("\t") ? '\t' : ',';
        var format = CSVFormat.DEFAULT.builder().setDelimiter(separator).setIgnoreEmptyLines(false)
                .setIgnoreSurroundingSpaces(true).get();
        var reader = new LaborSheet();
        try (var parser = format.parse(new java.io.StringReader(text.replaceFirst("^\\uFEFF", "")))) {
            for (var record : parser) {
                if (record.getRecordNumber() > LIMIT || record.size() > 128) throw limit();
                reader.accept((int) record.getRecordNumber(), record.toList());
            }
        }
        return reader.finish();
    }

    private List<Integer> columns;
    private final List<Line> lines = new ArrayList<>();
    private int omitted;

    private void accept(int number, List<String> cells) {
        if (cells.stream().allMatch(v -> clean(v).isEmpty())) return;
        if (columns == null) {
            var names = cells.stream().map(LaborSheet::normalize).toList();
            if (names.containsAll(HEADERS)) columns = HEADERS.stream().map(names::indexOf).toList();
            else omitted++;
            return;
        }
        var fields = columns.stream().map(i -> i < cells.size() ? clean(cells.get(i)) : "").toList();
        String service = fields.get(0), equipment = fields.get(1);
        if (fields.subList(2, 6).stream().allMatch(String::isEmpty) && (service.isEmpty() || equipment.isEmpty()
                || normalize(service).matches("^(nota|aclaracion|observacion|\\*).*"))) {
            omitted++;
            return;
        }
        if (service.isEmpty() || service.length() > 160 || equipment.length() > 80)
            throw error("Fila " + number + " · Revisá el servicio y el tipo de equipo.");
        List<BigDecimal> prices = new ArrayList<>();
        for (int i = 2; i < 6; i++) {
            String value = fields.get(i).replace(" ", "").replaceFirst("^(?i:ARS)?\\$?", "");
            if (value.matches("(?:[0-9]{1,3}(?:\\.[0-9]{3})+|[0-9]+)(?:,[0-9]{1,2})?"))
                value = value.replace(".", "").replace(',', '.');
            if (!value.matches("[0-9]{1,16}(?:\\.[0-9]{1,2})?"))
                throw error("Fila " + number + " · Importe inválido en " + HEADERS.get(i) + ".");
            prices.add(new BigDecimal(value).setScale(2));
        }
        lines.add(new Line(number, service, equipment, prices));
    }

    private Data finish() {
        if (columns == null) throw missing();
        if (lines.isEmpty()) throw error("No hay servicios para importar.");
        return new Data(lines, omitted);
    }

    private static ResponseStatusException missing() {
        return error("No se encontraron los encabezados de servicio, equipo y las cuatro listas.");
    }
    private static ResponseStatusException limit() {
        return error("La planilla supera las 5.000 filas o 128 columnas.");
    }
    static ResponseStatusException error(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}

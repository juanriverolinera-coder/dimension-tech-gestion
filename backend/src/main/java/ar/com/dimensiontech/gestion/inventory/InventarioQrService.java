package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventarioQrService {
    private static final String PREFIJO = "DT-INV|SUC:";
    private static final Pattern QR = Pattern.compile("^DT-INV\\|SUC:([0-9a-fA-F-]{36})\\|SKU:([^|]+)$");
    private static final int PIXELES_QR = 256;
    private static final List<FormatoImpresion> FORMATOS = List.of(
            new FormatoImpresion("TERMICA_50X25", 50, 25, 50, 25, 1, 1, 0),
            new FormatoImpresion("A4", 50, 25, 210, 297, 4, 11, 5));
    private final InventarioB2Consultas consultas;

    public InventarioQrService(InventarioB2Consultas consultas) {
        this.consultas = consultas;
    }

    public Etiqueta etiqueta(SessionUser actor, UUID sucursalId, UUID depositoId, UUID itemId) {
        var item = consultas.porId(actor, sucursalId, depositoId, itemId);
        String payload = payload(item);
        return new Etiqueta(item.itemId(), item.nombre(), item.sku(), item.tipoItem(), sucursalId,
                item.sucursalNombre(), item.ubicacionGaveta(), item.precioVentaArs(), item.precioVentaUsd(),
                payload, Base64.getEncoder().encodeToString(png(payload)), PIXELES_QR, FORMATOS);
    }

    public byte[] imagen(SessionUser actor, UUID sucursalId, UUID depositoId, UUID itemId) {
        return png(payload(consultas.porId(actor, sucursalId, depositoId, itemId)));
    }

    public InventarioB2Consultas.Item escanear(SessionUser actor, UUID sucursalId, UUID depositoId, String codigo) {
        consultas.verificarSucursal(actor, sucursalId);
        if (codigo == null || codigo.isBlank() || codigo.length() > 640) throw codigoInvalido();
        String value = codigo.trim();
        if (!value.startsWith("DT-INV|")) {
            if (value.length() > 100) throw codigoInvalido();
            return consultas.porCodigo(actor, sucursalId, depositoId, value, false);
        }
        var match = QR.matcher(value);
        if (!match.matches()) throw codigoInvalido();
        UUID branch;
        String sku;
        try {
            branch = UUID.fromString(match.group(1));
            sku = URLDecoder.decode(match.group(2), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException error) {
            throw codigoInvalido();
        }
        if (!branch.toString().equalsIgnoreCase(match.group(1)) || sku.isBlank() || sku.length() > 48) {
            throw codigoInvalido();
        }
        if (!branch.equals(sucursalId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El código QR corresponde a otra sucursal");
        }
        return consultas.porCodigo(actor, sucursalId, depositoId, sku, true);
    }

    private String payload(InventarioB2Consultas.Item item) {
        return PREFIJO + item.sucursalId() + "|SKU:"
                + URLEncoder.encode(item.sku(), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private byte[] png(String payload) {
        try {
            var matrix = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, PIXELES_QR, PIXELES_QR,
                    Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M, EncodeHintType.MARGIN, 4));
            var stream = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", stream);
            return stream.toByteArray();
        } catch (WriterException | IOException error) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo generar la etiqueta QR", error);
        }
    }

    private ResponseStatusException codigoInvalido() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "El código de inventario escaneado no es válido");
    }

    public record Etiqueta(UUID itemId, String nombre, String sku, TipoItemInventario tipoItem, UUID sucursalId,
                           String sucursalNombre, String ubicacionGaveta, BigDecimal precioVentaArs,
                           BigDecimal precioVentaUsd, String qrPayload, String qrImageBase64, int qrPixeles,
                           List<FormatoImpresion> formatosImpresion) {}
    public record FormatoImpresion(String formato, int anchoEtiquetaMm, int altoEtiquetaMm, int anchoPapelMm,
                                   int altoPapelMm, int columnas, int filas, int margenMm) {}
}

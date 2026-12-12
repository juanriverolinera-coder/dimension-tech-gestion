package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.cash.CashController;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointPosController;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = {SalesController.class, CashController.class, PointPosController.class, SaleInvoiceController.class})
public class CounterOperationErrors {
    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> status(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders())
                .body(Map.of("message", error.getReason() == null ? "No se pudo completar la operación" : error.getReason()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalidForm(MethodArgumentNotValidException error) {
        var field = error.getBindingResult().getFieldError();
        String message = field == null ? "Revisá los datos de la operación." : switch (field.getField()) {
            case "cashSessionId" -> "Seleccioná una sesión de caja abierta.";
            case "warehouseId" -> "Seleccioná un depósito.";
            case "boxId", "posId" -> "Seleccioná una caja y su puesto POS.";
            case "initialFund", "countedCash" -> "Ingresá un importe de caja válido y no negativo.";
            default -> "Revisá los importes, cantidades y datos obligatorios de la operación.";
        };
        return ResponseEntity.badRequest().body(Map.of("message", message));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidRequest() {
        return Map.of("message", "Revisá los datos ingresados. La solicitud de cobro o caja no tiene un formato válido.");
    }
}

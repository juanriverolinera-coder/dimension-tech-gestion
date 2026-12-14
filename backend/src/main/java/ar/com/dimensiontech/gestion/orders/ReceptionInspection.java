package ar.com.dimensiontech.gestion.orders;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public record ReceptionInspection(
        @NotNull Map<Component, @NotNull Result> checks,
        @JsonInclude(JsonInclude.Include.NON_NULL) @Size(max = 500) String additionalInfo,
        @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal estimate,
        @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal deposit,
        boolean unlockConsent,
        @Valid @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) Unlock unlock) {

    public boolean validAmounts() {
        return estimate == null || deposit == null || estimate.compareTo(deposit) >= 0;
    }

    public enum Component {
        CAMARA_FRONTAL, CAMARA_TRASERA, MICROFONO, AURICULAR, ALTAVOZ, PANTALLA,
        BOTONERA, CARGA, BATERIA, BIOMETRIA, CONECTIVIDAD, SIM,
        ANTENA, BOTONERIA_TACTICA, PANEL_TACTIL, JACK, MOTOR_HAPTICO, ESCANER_DACTILAR, DISPLAY,
        BOCINAS, MEMBRANA_TECLADO, TAPA_SERVICIO, SENSOR_PROXIMIDAD, SENSOR_LUZ, LED_INDICADOR,
        FLASH_LED, FLEX, VIBRADOR, LECTOR_MEMORIA, PROCESADOR, MEMORIA_RAM, GIROSCOPIO, ACELEROMETRO
    }

    public enum Result { FUNCIONA, FALLA, NO_TESTEABLE, BIEN, REGULAR, MALO }
    public enum UnlockType { PATRON, CODIGO }

    public record Unlock(@NotNull UnlockType type,
                         @Size(max = 9) List<@NotNull @Min(1) @Max(9) Integer> pattern,
                         @Size(max = 128) String code) {
        public boolean valid() {
            return switch (type) {
                case PATRON -> code == null && pattern != null && pattern.size() >= 4
                        && new HashSet<>(pattern).size() == pattern.size();
                case CODIGO -> pattern == null && code != null && !code.isBlank();
            };
        }

        @Override
        public String toString() {
            return "Unlock[" + type + "]";
        }
    }

    public record Summary(Map<Component, Result> checks,
                          @JsonInclude(JsonInclude.Include.NON_NULL) String additionalInfo,
                          BigDecimal estimate, BigDecimal deposit, UnlockType unlockType) {}
}

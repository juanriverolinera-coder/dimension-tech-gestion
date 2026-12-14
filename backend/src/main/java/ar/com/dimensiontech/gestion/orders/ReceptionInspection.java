package ar.com.dimensiontech.gestion.orders;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public record ReceptionInspection(
        @NotNull Map<Component, @NotNull Result> checks,
        @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal estimate,
        @DecimalMin("0") @Digits(integer = 12, fraction = 2) BigDecimal deposit,
        boolean unlockConsent,
        @Valid @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) Unlock unlock) {

    public boolean validAmounts() {
        return estimate == null || deposit == null || estimate.compareTo(deposit) >= 0;
    }

    public enum Component {
        CAMARA_FRONTAL, CAMARA_TRASERA, MICROFONO, AURICULAR, ALTAVOZ, PANTALLA,
        BOTONERA, CARGA, BATERIA, BIOMETRIA, CONECTIVIDAD, SIM
    }

    public enum Result { FUNCIONA, FALLA, NO_TESTEABLE }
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

    public record Summary(Map<Component, Result> checks, BigDecimal estimate, BigDecimal deposit, UnlockType unlockType) {}
}

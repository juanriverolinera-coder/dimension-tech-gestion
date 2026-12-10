package ar.com.dimensiontech.gestion.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "inventario_existencias")
public class InventarioExistencia {
    @Id private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "producto_id") private InventarioItem item;
    @Column(name = "deposito_id") private UUID depositoId;
    @Column(name = "cantidad_fisica") private BigDecimal cantidadFisica;
    @Column(name = "cantidad_reservada") private BigDecimal cantidadReservada;
    @Column(name = "cantidad_bloqueada") private BigDecimal cantidadBloqueada;
    @Column(name = "cantidad_disponible") private BigDecimal stockDisponible;
    @Column(name = "stock_cuarentena") private int stockCuarentena;
    @Column(name = "actualizado_en") private Instant actualizadoEn;
    @Version private long version;

    protected InventarioExistencia() {}

    public UUID getDepositoId() { return depositoId; }
    public BigDecimal getStockDisponible() { return stockDisponible; }
    public int getStockCuarentena() { return stockCuarentena; }

    @PrePersist
    @PreUpdate
    private void validate() {
        if (item == null || depositoId == null || cantidadFisica == null || cantidadReservada == null
                || cantidadBloqueada == null || stockDisponible == null || stockCuarentena < 0
                || cantidadBloqueada.compareTo(BigDecimal.valueOf(stockCuarentena)) < 0
                || cantidadReservada.signum() < 0 || stockDisponible.signum() < 0
                || cantidadFisica.subtract(cantidadReservada).subtract(cantidadBloqueada).compareTo(stockDisponible) != 0) {
            throw new IllegalStateException("Los saldos de inventario no son coherentes");
        }
        if (id == null) id = UUID.randomUUID();
        actualizadoEn = Instant.now();
    }
}

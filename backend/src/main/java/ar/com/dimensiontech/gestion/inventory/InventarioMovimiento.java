package ar.com.dimensiontech.gestion.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "inventario_movimientos")
public class InventarioMovimiento {
    @Id private UUID id;
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "producto_id") private InventarioItem item;
    @Column(name = "deposito_id") private UUID depositoId;
    @Column(name = "sucursal_id") private UUID sucursalId;
    @Column(name = "confirmado_por") private UUID usuarioId;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_movimiento_b2") private TipoMovimientoInventario tipoMovimiento;
    @Column(name = "tipo_movimiento") private String tipoHistorico;
    private String sentido;
    private BigDecimal cantidad;
    @Column(name = "motivo_ajuste") private String motivo;
    @Column(name = "referencia_externa") private String referenciaExterna;
    @Column(name = "confirmado_en") private Instant creadoEn;

    protected InventarioMovimiento() {}

    public UUID getId() { return id; }
    public UUID getSucursalId() { return sucursalId; }
    public UUID getUsuarioId() { return usuarioId; }
    public TipoMovimientoInventario getTipoMovimiento() { return tipoMovimiento; }
    public BigDecimal getCantidad() { return cantidad; }
    public String getMotivo() { return motivo; }
    public String getReferenciaExterna() { return referenciaExterna; }
    public Instant getCreadoEn() { return creadoEn; }

    @PrePersist
    private void validate() {
        if (item == null || sucursalId == null || depositoId == null || tipoMovimiento == null
                || cantidad == null || cantidad.signum() <= 0 || cantidad.stripTrailingZeros().scale() > 0
                || motivo == null || motivo.isBlank()) {
            throw new IllegalStateException("El movimiento requiere ítem, sucursal, depósito, tipo, cantidad entera y motivo");
        }
        if (id == null) id = UUID.randomUUID();
        tipoHistorico = tipoMovimiento.tipoHistorico;
        sentido = tipoMovimiento.sentido;
        creadoEn = Instant.now();
    }

    @PreUpdate
    private void rejectUpdate() {
        throw new IllegalStateException("Los movimientos confirmados no se pueden modificar");
    }
}

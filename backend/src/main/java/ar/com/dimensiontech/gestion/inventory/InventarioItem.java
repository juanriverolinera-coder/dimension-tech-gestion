package ar.com.dimensiontech.gestion.inventory;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "productos")
public class InventarioItem {
    @Id private UUID id;
    @Column(name = "sucursal_id") private UUID sucursalId;
    private String sku;
    private String nombre;
    @Column(name = "categoria_id") private UUID categoriaId;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_item") private TipoItemInventario tipoItem;
    @Column(name = "tipo_producto") private String tipoProducto;
    @Column(name = "unidad_medida") private String unidadMedida;
    @Column(name = "controla_stock") private boolean controlaStock;
    @Column(name = "permite_stock_negativo") private boolean permiteStockNegativo;
    @Column(name = "requiere_numero_serie") private boolean requiereNumeroSerie;
    @Column(name = "stock_minimo") private BigDecimal stockMinimo;
    private String estado;
    @Column(name = "creado_en") private Instant creadoEn;
    @Column(name = "actualizado_en") private Instant actualizadoEn;
    @Column(name = "marca_dispositivo") private String marcaDispositivo;
    @Column(name = "modelo_compatible") private String modeloCompatible;
    @Column(name = "calidad_repuesto") private String calidadRepuesto;
    @Column(name = "ubicacion_gaveta") private String ubicacionGaveta;
    @Column(name = "marca_producto_id") private UUID marcaProductoId;
    @Column(name = "modelo_producto") private String modeloProducto;
    @Column(name = "color_producto") private String colorProducto;
    @Column(name = "categoria_comercial") private String categoriaComercial;
    @Column(name = "codigo_barras_fabricante") private String codigoBarrasFabricante;

    protected InventarioItem() {}

    public UUID getId() { return id; }
    public UUID getSucursalId() { return sucursalId; }
    public String getSku() { return sku; }
    public String getNombre() { return nombre; }
    public TipoItemInventario getTipoItem() { return tipoItem; }
    public String getMarcaDispositivo() { return marcaDispositivo; }
    public String getModeloCompatible() { return modeloCompatible; }
    public String getCalidadRepuesto() { return calidadRepuesto; }
    public String getUbicacionGaveta() { return ubicacionGaveta; }
    public String getCategoriaComercial() { return categoriaComercial; }
    public String getCodigoBarrasFabricante() { return codigoBarrasFabricante; }

    @PrePersist
    private void initialize() {
        if (id == null) id = UUID.randomUUID();
        creadoEn = Instant.now();
        if (tipoItem == null) tipoItem = TipoItemInventario.PRODUCTO;
        if (tipoProducto == null) tipoProducto = tipoItem == TipoItemInventario.REPUESTO ? "repuesto" : "accesorio";
        if (unidadMedida == null) unidadMedida = "unidad";
        if (stockMinimo == null) stockMinimo = BigDecimal.ZERO;
        if (estado == null) estado = "activo";
        validate();
    }

    @PreUpdate
    private void validate() {
        if (sku == null || sku.isBlank() || nombre == null || nombre.isBlank() || categoriaId == null
                || tipoItem == null || (tipoItem == TipoItemInventario.REPUESTO) != "repuesto".equalsIgnoreCase(tipoProducto)) {
            throw new IllegalStateException("El ítem requiere SKU, nombre, categoría y clasificación coherente");
        }
        actualizadoEn = Instant.now();
    }
}

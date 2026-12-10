package ar.com.dimensiontech.gestion.inventory;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface InventarioItemRepository extends Repository<InventarioItem, UUID> {
    @Query("""
            select item from InventarioItem item
             where (item.sucursalId is null or item.sucursalId = :sucursalId)
               and item.tipoItem = :tipoItem and upper(item.estado) = 'ACTIVO'
             order by item.nombre, item.sku
            """)
    List<InventarioItem> findBySucursalIdAndTipoItem(@Param("sucursalId") UUID sucursalId,
                                                    @Param("tipoItem") TipoItemInventario tipoItem);

    @Query(value = """
            SELECT p.* FROM dimension_tech.productos p
             WHERE EXISTS (
                SELECT 1 FROM dimension_tech.inventario_existencias e
                  JOIN dimension_tech.depositos d ON d.id = e.deposito_id
                 WHERE e.producto_id = p.id AND d.sucursal_id = :sucursalId AND e.stock_cuarentena > 0
             )
             ORDER BY p.nombre, p.sku
            """, nativeQuery = true)
    List<InventarioItem> findConStockCuarentena(@Param("sucursalId") UUID sucursalId);
}

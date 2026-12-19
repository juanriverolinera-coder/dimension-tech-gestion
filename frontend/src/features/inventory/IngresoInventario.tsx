import { InventarioDialog } from "./InventarioDialog";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState, type FormEvent } from "react";
import { ApiError } from "../../api/client";
import { crearProducto, crearRepuesto, crearRubro, listarCategorias, type Alta, type Categoria, type TipoItem } from "./inventarioB2Api";
import type { Warehouse } from "./inventoryApi";

export function mensajeInventario(error: unknown, fallback: string) {
  return error instanceof ApiError ? error.message : fallback;
}

export function IngresoInventario({ tipo, sucursalId, depositos, esAdministrador, quick = false, currency, onCreated }: {
  tipo: TipoItem;
  sucursalId: string;
  depositos: Warehouse[];
  esAdministrador: boolean;
  quick?: boolean;
  currency?: string;
  onCreated(item: { itemId: string; sku: string; depositoId: string }): void;
}) {
  const client = useQueryClient();
  const [rubroId, setRubroId] = useState("");
  const [nuevoRubro, setNuevoRubro] = useState(false);
  const [nombreRubro, setNombreRubro] = useState("");
  const [elegido, setElegido] = useState("");
  const depositoId = depositos.some(deposito => deposito.id === elegido)
    ? elegido : (depositos.find(deposito => deposito.type.toUpperCase() === "PRINCIPAL") ?? depositos[0])?.id ?? "";
  const repuesto = tipo === "REPUESTO";
  const categoriasKey = ["inventario-b2-categorias", sucursalId, tipo];
  const categorias = useQuery({
    queryKey: categoriasKey,
    queryFn: () => listarCategorias(sucursalId, tipo),
    enabled: esAdministrador
  });
  const rubro = useMutation({
    mutationFn: () => crearRubro(sucursalId, nombreRubro.trim(), repuesto),
    onSuccess: async creado => {
      await client.cancelQueries({ queryKey: categoriasKey });
      client.setQueryData<Categoria[]>(categoriasKey, items => [
        ...(items ?? []).filter(item => item.id !== creado.id), creado,
      ].sort((a, b) => a.nombre.localeCompare(b.nombre, "es")));
      setRubroId(creado.id);
      setNuevoRubro(false);
      setNombreRubro("");
    },
  });

  const alta = useMutation({
    mutationFn: (data: FormData) => {
      function text(key: string) {
        const value = data.get(key);
        return typeof value === "string" ? value.trim() || undefined : undefined;
      }
      function number(key: string) {
        const value = text(key);
        return value === undefined ? undefined : Number(value);
      }
      const costoUnitario = esAdministrador ? number("costoUnitario") : undefined;
      const common: Alta = {
        sucursalId, depositoId, categoriaId: text("categoriaId"),
        nombre: text("nombre") ?? "", descripcion: text("descripcion"), sku: text("sku"),
        codigoBarrasFabricante: text("codigoBarrasFabricante"),
        stockInicial: Number(text("stockInicial")), stockMinimo: number("stockMinimo"),
        costoUnitario, monedaCosto: costoUnitario === undefined ? undefined : text("monedaCosto"),
        precioVentaArs: number("precioVentaArs"), precioVentaUsd: number("precioVentaUsd")
      };
      const foto = data.get("foto");
      return repuesto
        ? crearRepuesto({ ...common, marcaDispositivo: text("marcaDispositivo"), modeloCompatible: text("modeloCompatible"),
          calidadRepuesto: text("calidadRepuesto"), ubicacionGaveta: text("ubicacionGaveta") })
        : crearProducto({ ...common, rubroId, marca: text("marca"), modelo: text("modelo"), color: text("color") }, foto instanceof File ? foto : undefined);
    },
    onSuccess: onCreated
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (esAdministrador && depositoId && (repuesto ? categorias.data?.length : rubroId) && !nuevoRubro && !alta.isPending) alta.mutate(new FormData(event.currentTarget));
  }

  const addCategory = <>
                {!nuevoRubro && <button type="button" className="button-secondary" onClick={() => {
                  rubro.reset();
                  setNuevoRubro(true);
                }}>+ Agregar nuevo</button>}
                {nuevoRubro && <InventarioDialog title={repuesto ? "Nueva categoría" : "Nuevo rubro"} busy={rubro.isPending} onClose={() => setNuevoRubro(false)}><div className="b2-actions">
                  <label>{repuesto ? "Nombre de la categoría" : "Nombre del rubro"}<input maxLength={100} value={nombreRubro} disabled={rubro.isPending}
                    onChange={event => setNombreRubro(event.target.value)} onKeyDown={event => {
                      if (event.key === "Enter") {
                        event.preventDefault();
                        if (nombreRubro.trim() && !rubro.isPending) rubro.mutate();
                      }
                    }} /></label>
                  <button type="button" disabled={!nombreRubro.trim() || rubro.isPending}
                    onClick={() => rubro.mutate()}>Guardar rubro</button>
                  <button type="button" className="button-secondary" disabled={rubro.isPending}
                    onClick={() => { setNuevoRubro(false); setNombreRubro(""); }}>Cancelar rubro</button>
                  {rubro.isError && <p role="alert">{mensajeInventario(rubro.error, "No se pudo crear el rubro.")}</p>}
                </div></InventarioDialog>}
  </>;
  const titulo = repuesto ? "Ingresar repuesto (Taller)" : "Ingresar producto / accesorio (Mostrador)";
  return <section className="b2-ingreso" aria-label={titulo}>
    <h3>{titulo}</h3>
    {!esAdministrador ? <p>El alta de inventario está reservada a Administración.</p> :
      <form className="customer-form" onSubmit={submit}>
        <fieldset disabled={alta.isPending}>
          <div className="form-grid">
            <label>{repuesto ? "Nombre del repuesto" : "Nombre del producto"}<input name="nombre" required maxLength={180} /></label>
            <label>Descripción<input name="descripcion" maxLength={2000} /></label>
            {repuesto && <div><label>Categoría de repuesto<select name="categoriaId" required value={rubroId} onChange={e => setRubroId(e.target.value)}>
              <option value="">Seleccionar</option>
              {categorias.data?.map((item) => <option key={item.id} value={item.id}>{item.nombre}</option>)}
            </select></label>{addCategory}</div>}
            {depositos.length === 1 ? <p>Depósito: <strong>{depositos[0].name}</strong></p> : <label>Depósito<select name="depositoId" required value={depositoId} onChange={event => setElegido(event.target.value)} disabled={!depositos.length}>
              <option value="">Seleccionar</option>
              {depositos.map((item) => <option key={item.id} value={item.id}>{item.name}</option>)}
            </select></label>}
            {repuesto ? <>
              <label>Marca del dispositivo<input name="marcaDispositivo" maxLength={100} /></label>
              <label>Modelo compatible<input name="modeloCompatible" maxLength={150} /></label>
              <label>Calidad<input name="calidadRepuesto" maxLength={80} placeholder="Original, OLED, Incell o Genérico" /></label>
              <label>Ubicación en gaveta<input name="ubicacionGaveta" maxLength={80} /></label>
            </> : <>
              <div>
                <label>Rubro / Categoría comercial<select name="rubroId" required value={rubroId} onChange={event => setRubroId(event.target.value)}>
                  <option value="">Seleccionar</option>
                  {categorias.data?.map(item => <option key={item.id} value={item.id}>{item.nombre}</option>)}
                </select></label>
                {addCategory}
              </div>
              <label>Marca<input name="marca" maxLength={100} /></label>
              <label>Modelo<input name="modelo" maxLength={150} /></label>
              <label>Color<input name="color" maxLength={80} /></label>
            </>}
            <label>Código de barras fabricante<input name="codigoBarrasFabricante" maxLength={100}
                onKeyDown={(e) => { if (e.key === "Enter") e.preventDefault(); }} /></label>
            <label>Código comercial (opcional)<input name="sku" maxLength={48} placeholder={repuesto ? "Ej. REP-001" : "Ej. AUR-001"} /></label>
            <label>Stock inicial<input name="stockInicial" type="number" min={quick ? 0 : 1} max={2147483647} step={1} defaultValue={quick ? 0 : 1} required /></label>
            {quick && <small>Ingresá solo unidades ya recibidas. Para pedir sin existencias, dejá 0.</small>}
            <label>Stock mínimo<input name="stockMinimo" type="number" min={0} step="0.0001" defaultValue={0} /></label>
            <label>Costo unitario<input name="costoUnitario" type="number" min={0} step="0.01" /></label>
            <label>Moneda del costo<select name="monedaCosto"><option>ARS</option><option>USD</option></select></label>
            <label>{repuesto ? "Precio de referencia ARS" : "Precio de venta ARS"}<input name="precioVentaArs" disabled={currency === "USD"} required={currency === "ARS"} type="number" min={0} step="0.01" /></label>
            <label>{repuesto ? "Precio de referencia USD" : "Precio de venta USD"}<input name="precioVentaUsd" required={currency === "USD"} type="number" min={0} step="0.01" /></label>
          </div>
          {categorias.isPending && <p role="status">Cargando categorías…</p>}
          {categorias.isError && <p role="alert" className="form-error">{mensajeInventario(categorias.error, "No se pudieron cargar las categorías.")}</p>}
          {categorias.data?.length === 0 && <p className="field-hint">La sucursal no tiene categorías activas disponibles.</p>}
          {depositos.length === 0 && <p role="alert" className="form-error">Esta sucursal no tiene un depósito operativo activo. Solicitá a Administración que revise su configuración.</p>}
          {!repuesto && <label>Foto del producto (JPG, PNG o WebP, hasta 5 MB)
            <input name="foto" type="file" accept="image/jpeg,image/png,image/webp" />
          </label>}
          {alta.isError && <p role="alert" className="form-error">{mensajeInventario(alta.error, "No se pudo registrar el ítem.")}</p>}
          <button type="submit" disabled={!(repuesto ? categorias.data?.length : rubroId) || nuevoRubro || !depositos.length}>{alta.isPending ? "Guardando…" : repuesto ? "Guardar repuesto" : "Guardar producto"}</button>
        </fieldset>
      </form>}
  </section>;
}

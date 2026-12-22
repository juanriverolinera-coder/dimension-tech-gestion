import { LaborImport } from "./LaborImport";
import { useState, type FormEvent } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { apiRequest } from "../../api/client";
import { publicText } from "../../lib/publicText";
import { createBudget, tariffsForBranch, type Tariff, type TariffDetail } from "./workshopApi";
import "./labor.css";

const catalogPath = "/tariffs/catalog";
const name = (list: Tariff) => list.code === "TALLER_LOCAL" ? "Taller / Local" : list.name;
const currency = (list: Tariff) => list.currentVersion?.currency ?? "ARS";
const key = (item: TariffDetail) => [item.workCode, item.equipmentTypeId, item.brandId, item.modelId].join("|");
const normalize = (text: string) => text.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().trim();
const matches = (item: TariffDetail, text: string) =>
  normalize([item.workCode, item.description, item.scope].join(" ")).includes(normalize(text));
const money = (list: Tariff, amount: number) => currency(list) + " " + amount.toLocaleString("es-AR", {minimumFractionDigits: 2, maximumFractionDigits: 2});

function price(list: Tariff, amount: string, active: boolean, workCode: string, description: string, detailId?: string) {
  return { tariffId: list.id, versionId: list.currentVersion?.id ?? null, detailId, workCode, description, amount, active };
}

function useSave(onSaved?: (lists: Tariff[]) => void) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (changes: ReturnType<typeof price>[]) => apiRequest<Tariff[]>(catalogPath + "/prices",
      { method: "PUT", body: JSON.stringify(changes) }),
    onSuccess(lists) {
      client.setQueryData(["admin-tariffs"], lists);
      void client.invalidateQueries({ queryKey: ["tariffs"] });
      onSaved?.(lists);
    }
  });
}

function NewService({ lists, onCreated }: { lists: Tariff[]; onCreated?: (list: Tariff, item: TariffDetail) => void }) {
  const [adding, setAdding] = useState(false);
  const [code, setCode] = useState("");
  const [error, setError] = useState("");
  const save = useSave(updated => {
    setAdding(false);
    for (const target of lists) {
      const list = updated.find(t => t.id === target.id);
      if (!list) continue;
      const item = list.currentVersion?.details.find(d => d.workCode === code.trim().toUpperCase() && !d.equipmentTypeId);
      if (item && onCreated && !target.currentVersion?.details.some(d => key(d) === key(item))) { onCreated(list, item); break; }
    }
  });
  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const data = new FormData(event.currentTarget);
    const changes = lists.flatMap(list => {
      const amount = String(data.get(list.id) ?? "");
      return amount ? [price(list, amount, true, code, String(data.get("description")))] : [];
    });
    if (!changes.length) return setError("Ingresá al menos un precio.");
    setError("");
    save.mutate(changes);
  }
  if (!adding) return <button type="button" className="button-secondary" onClick={() => {
    setAdding(true); setCode(""); setError(""); save.reset();
  }}>+ Agregar nuevo</button>;
  return <form className="customer-form labor-new" onSubmit={submit}>
    <strong>Nuevo servicio de mano de obra</strong>
    <div className="form-grid">
      <label>Código corto<input required maxLength={48} value={code} onChange={e => setCode(e.target.value)} /></label>
      <label>Descripción<input name="description" required maxLength={160} /></label>
      {lists.map(list => <label key={list.id}>{name(list)} ({currency(list)})
        <input name={list.id} type="number" min="0" step="0.01" placeholder="Sin precio" /></label>)}
    </div>
    <p className="muted">Dejá en blanco las listas donde no se ofrece el servicio.</p>
    {(error || save.error) && <p role="alert">{error || save.error?.message}</p>}
    <button disabled={save.isPending}>Guardar servicio</button>
    <button type="button" disabled={save.isPending} className="button-secondary" onClick={() => setAdding(false)}>Cancelar</button>
  </form>;
}

function RateCell({ list, sample, item }: { list: Tariff; sample: TariffDetail; item?: TariffDetail }) {
  const save = useSave();
  const [amount, setAmount] = useState(item?.amount?.toString() ?? "");
  const [active, setActive] = useState(item?.active ?? true);
  if (list.currentVersion && list.currentVersion.formulaType && list.currentVersion.formulaType !== "IMPORTE_DIRECTO") return <td>Fórmula sin importe directo</td>;
  if (!item && sample.equipmentTypeId) return <td>—</td>;
  const label = [name(list), item?.description ?? sample.description, sample.scope].filter(Boolean).join(" · ");
  return <td><form onSubmit={event => {
    event.preventDefault();
    save.mutate([price(list, amount, active, sample.workCode, sample.description, item?.id)]);
  }}>
    {item && item.description !== sample.description && <small>{publicText(item.description)}</small>}
    <input aria-label={label} type="number" min="0" step="0.01" required placeholder="Sin precio"
      value={amount} onChange={e => setAmount(e.target.value)} />
    {(item || amount) && <label><input type="checkbox" aria-label={"Activo " + label} checked={active}
      onChange={e => setActive(e.target.checked)} /> {active ? "Activo" : "Inactivo"}</label>}
    <button aria-label={"Guardar " + label} disabled={!amount || save.isPending ||
      (item && item.amount === Number(amount) && active === item.active)}>Guardar</button>
    {save.error && <p role="alert">{save.error.message}</p>}
  </form></td>;
}

function Initialize() {
  const client = useQueryClient();
  const init = useMutation({mutationFn: () => apiRequest<Tariff[]>(catalogPath + "/initialize", {method: "POST"}),
    onSuccess(data) {
      client.setQueryData(["admin-tariffs"], data);
      void client.invalidateQueries({queryKey: ["tariffs"]});
    }});
  return <><button type="button" disabled={init.isPending} onClick={() => init.mutate()}>Inicializar las cuatro listas</button>
    {init.error && <p role="alert">{init.error.message}</p>}</>;
}

export function LaborRates() {
  const [search, setSearch] = useState("");
  const catalog = useQuery({queryKey: ["admin-tariffs"], queryFn: () => apiRequest<Tariff[]>(catalogPath)});
  const lists = catalog.data ?? [];
  const columns = lists.map(list => new Map(list.currentVersion?.details.map(item => [key(item), item])));
  const rows = new Map(columns.flatMap(column => [...column]));
  return <section className="workspace-page labor">
    <div className="data-panel-heading"><h2>Lista de precios de mano de obra</h2>
      <button disabled={catalog.isFetching} onClick={() => void catalog.refetch()}>Actualizar listas</button>
    </div>
    {catalog.isPending ? <p>Cargando listas…</p> : catalog.error ? <p role="alert">{catalog.error.message}</p> : <>
      <LaborImport />
      {["PARTICULAR", "TALLER_LOCAL", "GREMIO", "COMISION"].some(code => !lists.some(t => t.code === code)) && <Initialize />}
      {!!lists.length && <div className="data-panel">
        <NewService lists={lists} />
        <div className="form-grid"><label>Buscar servicio<input value={search} onChange={e => setSearch(e.target.value)} /></label></div>
        <div className="table-scroll"><table className="data-table"><thead><tr><th>Servicio</th>
          {lists.map(list => <th key={list.id}>{name(list)} ({currency(list)})</th>)}</tr></thead>
          <tbody>{[...rows].filter(([, row]) => matches(row, search)).map(([id, row]) => <tr key={id}>
            <td><strong>{publicText(row.description)}</strong>{publicText(row.workCode)}<small>{publicText(row.scope)}</small></td>
            {lists.map((list, i) => <RateCell key={[list.id, columns[i].get(id)?.amount, columns[i].get(id)?.active].join(":")} list={list} sample={row} item={columns[i].get(id)} />)}
          </tr>)}</tbody></table></div>
        {rows.size > 0 && ![...rows.values()].some(row => matches(row, search)) && <p>Sin coincidencias.</p>}
        {!rows.size && <p>Agregá el primer servicio para empezar a presupuestar.</p>}
      </div>}
    </>}
  </section>;
}

export function LaborBudget({ branch, order, admin }: { branch: string; order: string; admin: boolean }) {
  const client = useQueryClient();
  const tariffs = useQuery({queryKey: ["tariffs", branch], queryFn: () => tariffsForBranch(branch)});
  const lists = tariffs.data ?? [];
  const [listId, setListId] = useState("");
  const [search, setSearch] = useState("");
  const [selected, setSelected] = useState("");
  const [quantity, setQuantity] = useState("1");
  const [conditions, setConditions] = useState("");
  const list = lists.find(t => t.id === listId) ?? lists.find(t => t.defaultTariff && t.currentVersion)
    ?? lists.find(t => t.currentVersion) ?? lists[0];
  const items = list?.currentVersion?.details.filter(item => item.active && item.amount != null) ?? [];
  const work = items.find(item => key(item) === selected);
  const results = search.trim() && !work ? items.filter(item => matches(item, search)) : [];
  const budget = useMutation({
    mutationFn: () => createBudget(order, list.id, work!.id, Number(quantity), conditions),
    onSuccess() {
      void client.invalidateQueries({queryKey: ["budget", order]});
      void client.invalidateQueries({queryKey: ["order-payment-summary", order]});
      setSelected(""); setSearch(""); setQuantity("1"); setConditions("");
    }
  });
  function choose(target: Tariff, item: TariffDetail) {
    setListId(target.id); setSelected(key(item)); setSearch(item.description);
  }
  return <section className="customer-create labor no-print">
    <strong>Presupuesto de mano de obra</strong>
    {tariffs.isPending ? <p>Cargando tarifas vigentes…</p> : tariffs.isError ? <p role="alert">No se pudo consultar el tarifario.</p>
      : !list ? <><p>No hay listas configuradas.</p>{admin && <Initialize />}</> : <>
        <div className="form-grid">
          <label>Tarifa del cliente<select value={list.id} onChange={e => setListId(e.target.value)}>
            {lists.map(t => <option key={t.id} value={t.id}>{name(t)}</option>)}
          </select></label>
          <label>Buscar mano de obra<input type="search" value={search} placeholder="Código o descripción"
            onFocus={e => e.target.select()} onChange={e => { setSearch(e.target.value); setSelected(""); }} /></label>
        </div>
        {!work && search.trim() && <div className="labor-results">
          {results.map(item => <button type="button" key={item.id} onClick={() => choose(list, item)}>
            {publicText(item.workCode)} · {publicText(item.description)} {publicText(item.scope)} · {money(list, item.amount)}
          </button>)}
          {!results.length && <p>Sin coincidencias activas en esta lista.</p>}
        </div>}
        {!items.length && <p>Esta lista todavía no tiene servicios activos.</p>}
        {admin && <NewService lists={[list, ...lists.filter(t => t !== list)]} onCreated={choose} />}
        <form className="customer-form" onSubmit={e => { e.preventDefault(); if (work && !budget.isPending) budget.mutate(); }}>
          <div className="form-grid">
            <label>Descripción del trabajo<input readOnly value={work?.description ?? ""} /></label>
            <label>Precio unitario<input readOnly value={work ? money(list, work.amount) : ""} /></label>
            <label>Cantidad<input required type="number" min="0.0001" step="0.0001" value={quantity} onChange={e => setQuantity(e.target.value)} /></label>
            <label>Condiciones<textarea value={conditions} onChange={e => setConditions(e.target.value)} /></label>
          </div>
          {work && <strong>Total de mano de obra · {money(list, work.amount * Number(quantity))}</strong>}
          <p className="muted">La nueva versión reemplaza el presupuesto vigente con este trabajo.</p>
          <button disabled={!work || !(Number(quantity) > 0) || budget.isPending}>Crear versión de presupuesto</button>
          {budget.error && <p role="alert">{budget.error.message}</p>}
          {budget.data && <p role="status">Presupuesto {budget.data.number} · versión {budget.data.version} guardada.</p>}
        </form>
      </>}
  </section>;
}

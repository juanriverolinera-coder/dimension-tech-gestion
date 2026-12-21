import { useId, useMemo, useState } from "react";
import { publicText } from "../lib/publicText";
import "./ProductSearch.css";

export type SearchProduct = {
  id: string; sku: string; name: string;
  brand?: string; model?: string; category?: string;
  salePrice?: number | null; currency?: string | null;
  cost?: number | null; costCurrency?: string | null;
  availableByWarehouse?: Record<string, number>;
};

function normalize(text: string) {
  return text.normalize("NFD").replace(/\p{M}/gu, "").toLowerCase().trim();
}

function title(item: SearchProduct) {
  return publicText([item.sku, item.name].filter(Boolean).join(" · "));
}

function details(item: SearchProduct, warehouse: string, preferCost: boolean) {
  const cost = item.cost != null && (preferCost || item.salePrice == null);
  const amount = cost ? item.cost : item.salePrice;
  const currency = (cost ? item.costCurrency : item.currency) || "ARS";
  const price = amount == null ? "Sin precio" :
    `${cost ? "Costo" : "Precio"} ${currency} ${Number(amount).toLocaleString("es-AR", { minimumFractionDigits: 2 })}`;
  const balances = item.availableByWarehouse;
  const available = !balances ? "—" : warehouse ? balances[warehouse] ?? 0 :
    Object.values(balances).reduce((sum, value) => sum + value, 0);
  return `${price} · Disponible${warehouse ? "" : " en sucursal"}: ${available.toLocaleString("es-AR")}`;
}

type Props = {
  label: string; products?: SearchProduct[]; warehouse: string;
  value: string; onSelect: (id: string) => void; disabled?: boolean; preferCost?: boolean;
};

const pageSize = 40;

export function ProductSearch({ label, products, warehouse, value, onSelect, disabled, preferCost = false }: Props) {
  const id = useId();
  const list = id + "-results";
  const [query, setQuery] = useState("");
  const [open, setOpen] = useState(false);
  const [limit, setLimit] = useState(pageSize);
  const [cursor, setCursor] = useState(-1);
  const selected = products?.find(item => item.id === value);
  const index = useMemo(() => products?.map(item => ({
    item, text: normalize([title(item), item.brand, item.model, item.category].join(" "))
  })) ?? [], [products]);
  const terms = normalize(query).split(/\s+/);
  const expanded = open && !disabled && !value && Boolean(terms[0]);
  const matches = expanded ? index.filter(row => terms.every(term => row.text.includes(term))) : [];
  const active = cursor < matches.length ? cursor : -1;

  function choose(item: SearchProduct) {
    setQuery("");
    setOpen(false);
    onSelect(item.id);
  }

  return <div className="product-search">
    <label htmlFor={id}>{label}</label>
    <input id={id} role="combobox" autoComplete="off" aria-autocomplete="list"
      aria-expanded={expanded} aria-controls={expanded ? list : undefined}
      aria-activedescendant={active >= 0 ? list + active : undefined}
      disabled={disabled} placeholder="Nombre, código, marca, modelo o categoría"
      value={selected ? title(selected) : value ? "" : query}
      onFocus={event => { event.target.select(); setOpen(true); }}
      onBlur={() => setOpen(false)}
      onChange={event => {
        setQuery(event.target.value);
        setCursor(-1);
        setLimit(pageSize);
        setOpen(true);
        if (value) onSelect("");
      }}
      onKeyDown={event => {
        if (event.nativeEvent.isComposing) return;
        if (event.key === "Escape") setOpen(false);
        if (event.key === "Enter" && !value) {
          event.preventDefault();
          const result = matches[Math.max(0, active)];
          if (result) choose(result.item);
        }
        if (event.key === "ArrowDown" || event.key === "ArrowUp") {
          event.preventDefault();
          setOpen(true);
          if (!matches.length) return;
          const next = event.key === "ArrowDown" ? (active + 1) % matches.length :
            active <= 0 ? matches.length - 1 : active - 1;
          setCursor(next);
          if (next >= limit) setLimit(next + pageSize);
        }
      }} />
    {expanded && <div className="product-results" role="listbox" key={query} id={list} aria-label={`Resultados de ${label}`}
      onScroll={event => {
        const box = event.currentTarget;
        if (box.scrollHeight - box.scrollTop - box.clientHeight < 90 && limit < matches.length) {
          setLimit(limit + pageSize);
        }
      }}>
      {!matches.length && <div role="status">{products ? "Sin coincidencias" : "Cargando catálogo…"}</div>}
      {matches.slice(0, limit).map(({ item }, i) => <div key={item.id} id={list + i} role="option" aria-selected={active === i}
        ref={node => { if (active === i) node?.scrollIntoView?.({ block: "nearest" }); }}
        onMouseDown={event => event.preventDefault()} onClick={() => choose(item)}>
        <strong>{title(item)}</strong>
        <small>{publicText([item.brand, item.model, item.category].filter(Boolean).join(" · "))}</small>
        <span>{details(item, warehouse, preferCost)}</span>
      </div>)}
    </div>}
  </div>;
}

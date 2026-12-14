import { useRef, useState, type PointerEvent } from "react";
import { ApiError } from "../../api/client";
import { getReceptionUnlock, type CheckResult, type InspectionDraft, type InspectionSummary, type Unlock, type WorkshopInspection } from "./orderApi";

const components = {
  CAMARA_FRONTAL: "Cámara frontal", CAMARA_TRASERA: "Cámara trasera", MICROFONO: "Micrófono",
  AURICULAR: "Auricular", ALTAVOZ: "Altavoz", PANTALLA: "Pantalla / táctil",
  BOTONERA: "Botonera física", CARGA: "Puerto de carga", BATERIA: "Batería",
  BIOMETRIA: "Huella / Face ID", CONECTIVIDAD: "Señal / Wi-Fi", SIM: "Bandeja SIM",
};
const results: Record<CheckResult, string> = {
  FUNCIONA: "Funciona", FALLA: "Con falla", NO_TESTEABLE: "No testeable",
};
const money = new Intl.NumberFormat("es-AR", { style: "currency", currency: "ARS" });
export const emptyInspection: InspectionDraft = { checks: {}, estimate: null, deposit: null, unlock: null, unlockConsent: false };

const nodes = Array.from({ length: 9 }, (_, i) => [20 + i % 3 * 40, 20 + Math.floor(i / 3) * 40]);
function Pattern({ points, change }: { points: number[]; change?: (value: number[]) => void }) {
  const drag = useRef<number | null>(null);
  const sequence = useRef(points);
  function add(point: number) {
    if (!change || sequence.current.includes(point)) return;
    const last = sequence.current.at(-1);
    const path = [...sequence.current];
    if (last) {
      const [x1, y1] = nodes[last - 1];
      const [x2, y2] = nodes[point - 1];
      const middle = nodes.findIndex(([x, y]) => x === (x1 + x2) / 2 && y === (y1 + y2) / 2) + 1;
      if (middle && !path.includes(middle)) path.push(middle);
    }
    sequence.current = [...path, point];
    change(sequence.current);
  }
  function track(event: PointerEvent<HTMLDivElement>) {
    const hit = document.elementFromPoint(event.clientX, event.clientY)?.closest<HTMLElement>("button[data-pattern-point]");
    if (hit && event.currentTarget.contains(hit)) add(Number(hit.dataset.patternPoint));
  }
  return <div className="workshop-pattern" aria-label="Patrón de desbloqueo"
    onPointerDown={change && (event => {
      if (event.button !== 0 || drag.current !== null) return;
      sequence.current = points;
      drag.current = event.pointerId;
      event.currentTarget.setPointerCapture(event.pointerId);
      track(event);
    })}
    onPointerMove={change && (event => { if (drag.current === event.pointerId) track(event); })}
    onLostPointerCapture={() => { drag.current = null; }}>
    <svg viewBox="0 0 120 120" aria-hidden="true">
      <polyline points={points.map(point => nodes[point - 1].join(",")).join(" ")} />
      {nodes.map(([x, y], i) => <circle key={i} cx={x} cy={y} r="6" className={points.includes(i + 1) ? "selected" : ""} />)}
    </svg>
    {change && <div className="pattern-controls">{nodes.map((_, i) => <button key={i} type="button"
      data-pattern-point={i + 1} aria-label={`Punto ${i + 1}`} aria-pressed={points.includes(i + 1)}
      onClick={event => { if (event.detail === 0) { sequence.current = points; add(i + 1); } }} />)}</div>}
  </div>;
}

function Amounts({ inspection }: { inspection: WorkshopInspection }) {
  const estimate = inspection.estimate === null || inspection.estimate === "" ? null : Number(inspection.estimate);
  const deposit = Number(inspection.deposit ?? 0);
  // Ambos importes tienen hasta dos decimales. Restar centavos evita errores de coma flotante.
  const balance = estimate === null ? null : (Math.round(estimate * 100) - Math.round(deposit * 100)) / 100;
  return <dl className="workshop-amounts">
    <div><dt>Presupuesto estimado</dt><dd>{estimate === null ? "A definir" : money.format(estimate)}</dd></div>
    <div><dt>Anticipo / seña declarada</dt><dd>{money.format(deposit)}</dd></div>
    <div><dt>Saldo estimado</dt><dd>{balance === null ? "A definir" : money.format(balance)}</dd></div>
  </dl>;
}

export function WorkshopInspectionForm({ value, onChange }: {
  value: InspectionDraft; onChange(next: InspectionDraft): void;
}) {
  const unlock = value.unlock;
  return <>
    <fieldset><legend>Desbloqueo del equipo</legend>
      <label>Dato de desbloqueo<select value={unlock?.type ?? ""} onChange={event => {
        const type = event.target.value;
        onChange({ ...value, unlockConsent: false, unlock: type === "PATRON" ? { type, pattern: [] } : type === "CODIGO" ? { type, code: "" } : null });
      }}><option value="">Sin registrar</option><option value="PATRON">Patrón</option><option value="CODIGO">PIN / contraseña</option></select></label>
      {unlock?.type === "PATRON" && <>
        <p className="field-hint">Deslizá el dedo o seleccioná al menos cuatro puntos.</p>
        <Pattern points={unlock.pattern} change={pattern => onChange({ ...value, unlock: { type: "PATRON", pattern } })} />
        <button type="button" className="button-secondary" onClick={() => onChange({ ...value, unlock: { type: "PATRON", pattern: [] } })}>Borrar patrón</button>
      </>}
      {unlock?.type === "CODIGO" && <label>PIN o contraseña<input type="password" autoComplete="off" maxLength={128}
        value={unlock.code} onChange={event => onChange({ ...value, unlock: { type: "CODIGO", code: event.target.value } })} /></label>}
      {unlock && <label className="check-label"><input type="checkbox" required checked={value.unlockConsent}
        onChange={event => onChange({ ...value, unlockConsent: event.target.checked })} />
        El cliente autoriza registrar el desbloqueo para el diagnóstico
      </label>}
    </fieldset>
    <fieldset><legend>Chequeo funcional</legend>
      <div className="workshop-checks">{Object.entries(components).map(([key, name]) => <label key={key}>{name}
        <select value={value.checks[key] ?? ""} data-result={value.checks[key]} onChange={event => {
          const checks = { ...value.checks };
          if (event.target.value) checks[key] = event.target.value as CheckResult;
          else delete checks[key];
          onChange({ ...value, checks });
        }}><option value="">Sin revisar</option>{Object.entries(results).map(([status, text]) =>
          <option key={status} value={status}>{text}</option>)}</select></label>)}</div>
    </fieldset>
    <fieldset><legend>Presupuesto inicial</legend>
      <div className="form-grid">
        <label>Presupuesto estimado (ARS)<input type="number" min={0} max="999999999999.99" step="0.01"
          value={value.estimate ?? ""} onChange={event => onChange({ ...value, estimate: event.target.value })} /></label>
        <label>Anticipo / seña declarada (ARS)<input type="number" min={0} max={value.estimate || "999999999999.99"} step="0.01"
          value={value.deposit ?? ""} onChange={event => onChange({ ...value, deposit: event.target.value })} /></label>
      </div>
      <Amounts inspection={value} />
    </fieldset>
  </>;
}

export function WorkshopInspectionReceipt({ inspection, orderId, canReveal }: {
  inspection: InspectionSummary; orderId: string; canReveal: boolean;
}) {
  const [unlock, setUnlock] = useState<Unlock | null>(null);
  const [include, setInclude] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function reveal() {
    setBusy(true);
    setError("");
    try { setUnlock(await getReceptionUnlock(orderId)); }
    catch (err) { setError(err instanceof ApiError ? err.message : "No se pudo consultar el desbloqueo."); }
    finally { setBusy(false); }
  }
  return <>
    {inspection.unlockType && <section>
      <h3>Desbloqueo del equipo</h3>
      <p>Se registró {inspection.unlockType === "PATRON" ? "un patrón" : "un PIN o contraseña"}.</p>
      {canReveal && <div className="no-print">
        {unlock ? <button type="button" className="button-secondary" onClick={() => { setInclude(false); setUnlock(null); }}>Ocultar desbloqueo</button>
          : <button type="button" className="button-secondary" disabled={busy} onClick={() => void reveal()}>Mostrar desbloqueo</button>}
        {error && <p role="alert">{error}</p>}
        {unlock?.type === "CODIGO" && <p>{unlock.code}</p>}
        {unlock?.type === "PATRON" && <label className="check-label"><input type="checkbox" checked={include}
          onChange={event => setInclude(event.target.checked)} /> Incluir el patrón en esta impresión</label>}
      </div>}
      {unlock?.type === "PATRON" && <div className={include ? "" : "no-print"}><Pattern points={unlock.pattern} /></div>}
    </section>}
    <h3>Chequeo funcional</h3>
    <div className="workshop-checks">{Object.entries(components).map(([key, name]) => <div key={key}>
      <strong>{name}</strong><span data-result={inspection.checks[key]}>{results[inspection.checks[key]] ?? "Sin revisar"}</span>
    </div>)}</div>
    <h3>Presupuesto inicial</h3><Amounts inspection={inspection} />
  </>;
}

import { DiagnosticSheet } from "./DiagnosticSheet";
import { useEffect, useState, type ChangeEvent } from "react";
import { emptyInspection, WorkshopInspectionForm } from "./WorkshopInspection";
import { damages, EquipmentDrawing, views } from "./EquipmentDrawing";
import { downloadReceptionAttachment, type Damage, type IntakeEvidence, type IntakeItem, type ReceptionAttachment } from "./orderApi";

const emptyItem: IntakeItem = { type: "ACCESORIO", description: "", quantity: 1, condition: "BUENO", notes: "" };

export const emptyEvidence: IntakeEvidence = { diagram: "MOVIL", items: [], marks: [], photos: [], inspection: emptyInspection };

export function IntakeEvidenceForm({ evidence, onChange, disabled }: {
  evidence: IntakeEvidence; onChange(value: IntakeEvidence): void; disabled: boolean;
}) {
  const [damage, setDamage] = useState<Damage>("ROTO");
  const [photoError, setPhotoError] = useState("");
  const { diagram, items, marks, photos } = evidence;
  const updateItem = (index: number, patch: Partial<IntakeItem>) =>
    onChange({ ...evidence, items: items.map((item, i) => i === index ? { ...item, ...patch } : item) });
  function addPhotos(event: ChangeEvent<HTMLInputElement>) {
    const chosen = Array.from(event.target.files ?? []);
    event.target.value = "";
    if (photos.length + chosen.length > 6 || chosen.some(file => !file.size || file.size > 10 * 1024 * 1024)) {
      setPhotoError("Seleccioná hasta 6 fotos de 10 MB como máximo por archivo.");
      return;
    }
    if (chosen.some(file => !["image/jpeg", "image/png", "image/webp"].includes(file.type))) {
      setPhotoError("Usá fotos en formato JPG, PNG o WebP.");
      return;
    }
    setPhotoError("");
    onChange({ ...evidence, photos: [...photos, ...chosen] });
  }
  return <div className="reception-evidence">
    <fieldset className="workshop-inspection" disabled={disabled}>
      <WorkshopInspectionForm value={evidence.inspection} onChange={inspection => onChange({ ...evidence, inspection })} />
    </fieldset>
    <fieldset disabled={disabled}>
      <legend>Elementos y accesorios recibidos</legend>
      {items.length === 0 && <p className="field-hint">Todavía no se agregaron elementos.</p>}
      {items.map((item, i) => <div className="form-grid" key={i}>
        <label>Tipo de elemento {i + 1}<select value={item.type} onChange={e => updateItem(i, { type: e.target.value })}>
          <option>ACCESORIO</option><option>SIM</option><option>MEMORIA</option><option>OTRO</option>
        </select></label>
        <label>Descripción del elemento {i + 1}<input required maxLength={180} value={item.description}
          onChange={e => updateItem(i, { description: e.target.value })} /></label>
        <label>Cantidad del elemento {i + 1}<input type="number" required min="0.01" max="99999999.99" step="0.01"
          value={item.quantity || ""} onChange={e => updateItem(i, { quantity: Number(e.target.value) })} /></label>
        <label>Estado del elemento {i + 1}<select value={item.condition} onChange={e => updateItem(i, { condition: e.target.value })}>
          <option>BUENO</option><option>USADO</option><option>DAÑADO</option><option value="NO_VERIFICADO">No verificado</option>
        </select></label>
        <label>Nota del elemento {i + 1}<input maxLength={2000} value={item.notes ?? ""} onChange={e => updateItem(i, { notes: e.target.value })} /></label>
        <button type="button" className="button-secondary" onClick={() => onChange({ ...evidence, items: items.filter((_, j) => j !== i) })}>Quitar elemento {i + 1}</button>
      </div>)}
      <button type="button" className="button-secondary" disabled={items.length >= 30}
        onClick={() => onChange({ ...evidence, items: [...items, { ...emptyItem }] })}>+ Agregar elemento recibido</button>
    </fieldset>
    <fieldset disabled={disabled} className="odr-sheet">
      <legend>Condición física del equipo</legend>
      <div className="odr-halves">
        <DiagnosticSheet value={evidence.inspection}
          change={patch => onChange({ ...evidence, inspection: { ...evidence.inspection, ...patch } })} />
        <div className="odr-damage">
          <div className="form-grid">
            <label>Silueta<select value={diagram} disabled={marks.length > 0}
              onChange={e => onChange({ ...evidence, diagram: e.target.value as IntakeEvidence["diagram"] })}>
              <option value="MOVIL">Smartphone / tablet</option><option value="NOTEBOOK">Notebook / equipo</option>
            </select></label>
            <label>Tipo de daño<select value={damage} onChange={e => setDamage(e.target.value as Damage)}>
              {Object.entries(damages).map(([code, label]) => <option key={code} value={code}>{label}</option>)}
            </select></label>
          </div>
          <p className="field-hint">Tocá o hacé clic sobre la vista para marcar el daño. Con el teclado, la marca queda en el centro.</p>
          {marks.length >= 60 && <p role="status">Se alcanzó el límite de 60 marcas.</p>}
          <EquipmentDrawing diagram={diagram} marks={marks} onMark={(view, x, y) => {
            if (marks.length < 60) onChange({ ...evidence, marks: [...marks, { view, x, y, damage, note: "" }] });
          }} />
          {marks.length > 0 && <ol className="reception-mark-list">{marks.map((mark, i) => <li key={i}>
            <strong>{views[mark.view]} · {damages[mark.damage]}</strong>
            <label>Nota de marca {i + 1}<input value={mark.note} maxLength={240} onChange={e => {
              const note = e.target.value;
              onChange({ ...evidence, marks: marks.map((row, j) => j === i ? { ...row, note } : row) });
            }} /></label>
            <button type="button" className="button-secondary compact"
              onClick={() => onChange({ ...evidence, marks: marks.filter((_, j) => j !== i) })}>Quitar marca {i + 1}</button>
          </li>)}</ol>}
        </div>
      </div>
    </fieldset>
    <fieldset disabled={disabled}>
      <legend>Fotografías iniciales</legend>
      <div className="form-grid">
        <label>Tomar foto con la cámara<input type="file" accept="image/*" capture="environment" onChange={addPhotos} /></label>
        <label>Agregar fotos (hasta 6, 10 MB por foto)<input type="file" accept="image/jpeg,image/png,image/webp"
          multiple onChange={addPhotos} /></label>
      </div>
      {photoError && <p role="alert" className="form-error">{photoError}</p>}
      <ul>{photos.map((file, i) => <li key={i}>{file.name}{" "}
        <button type="button" className="button-secondary compact"
          onClick={() => onChange({ ...evidence, photos: photos.filter((_, j) => j !== i) })}>Quitar foto {i + 1}</button>
      </li>)}</ul>
    </fieldset>
  </div>;
}

function ReceiptPhoto({ orderId, photo }: { orderId: string; photo: ReceptionAttachment }) {
  const [src, setSrc] = useState("");
  const [failed, setFailed] = useState(false);
  useEffect(() => {
    const controller = new AbortController();
    let url = "";
    downloadReceptionAttachment(orderId, photo.id, controller.signal).then(blob => {
      if (controller.signal.aborted) return;
      url = URL.createObjectURL(blob);
      setSrc(url);
    }).catch(() => { if (!controller.signal.aborted) setFailed(true); });
    return () => {
      controller.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [orderId, photo.id]);
  return <figure data-reception-photo={failed || src ? "ready" : "loading"}>
    {src && !failed && <img src={src} alt={photo.name} onError={() => setFailed(true)} />}
    {failed && <p>Vista previa no disponible.</p>}
    <figcaption>{photo.name}</figcaption>
  </figure>;
}

export function ReceiptPhotos({ orderId, photos }: { orderId: string; photos: ReceptionAttachment[] }) {
  return photos.length > 0 && <>
    <h3>Fotografías iniciales</h3>
    <div className="reception-photos">{photos.map(photo => <ReceiptPhoto key={photo.id} orderId={orderId} photo={photo} />)}</div>
  </>;
}

import type { MouseEvent } from "react";
import type { DamageMark, DeviceView, EquipmentDiagram } from "./orderApi";
import "./receptionEvidence.css";

export const views: Record<DeviceView, string> = {
  FRENTE: "Frente", DORSO: "Dorso (Atrás)", IZQUIERDO: "Lateral izquierdo",
  DERECHO: "Lateral derecho", SUPERIOR: "Superior (Arriba)", INFERIOR: "Inferior (Abajo)",
};

export const damages = {
  ROTO: "Roto / Rajado", RAYADO: "Rayado", GOLPEADO: "Golpeado / Abollado",
  FALTANTE: "Faltante / Suelto", HUMEDAD: "Humedad",
};

function Silhouette({ diagram, view }: { diagram: EquipmentDiagram; view: DeviceView }) {
  const face = view === "FRENTE" || view === "DORSO";
  const side = view === "IZQUIERDO" || view === "DERECHO";
  if (diagram === "NOTEBOOK") {
    return face ? <>
      <rect x="9" y="10" width="102" height="52" rx="5" />
      <path d="M9 62h102l8 9v4H1v-4z" />
      {view === "FRENTE" && <rect x="15" y="16" width="90" height="40" rx="2" />}
    </> : <><rect x="5" y="33" width="110" height="15" rx="3" />
      <path d={side ? "M16 40h10m7 0h10m54 0h8" : "M45 40h30"} /></>;
  }
  return face ? <>
    <rect x="34" y="5" width="52" height="70" rx="8" />
    {view === "FRENTE" ? <>
      <rect x="37" y="8" width="46" height="64" rx="6" fill="#e9f1f9" />
      <path d="M46 62h28M51 10h18" strokeWidth=".8" />
      <circle cx="60" cy="14" r="1.6" fill="#293d56" />
    </> :
      <>
        <rect x="38" y="9" width="44" height="62" rx="5" fill="#e9f1f9" />
        <rect x="41" y="12" width="21" height="21" rx="4" />
        <circle cx="47" cy="18" r="3" fill="#293d56" />
        <circle cx="55" cy="25" r="3" fill="#293d56" />
        <circle cx="47" cy="27" r="2.3" fill="#293d56" />
        <circle cx="56" cy="17" r="1.2" />
      </>}
  </> : side ? <><rect x="53" y="5" width="14" height="70" rx="5" /><path d={view === "IZQUIERDO" ? "M57 20v15m0 4v8" : "M63 25v12m-6 17v10"} />
    <path d="M53 14h14m-14 52h14" strokeWidth=".7" /></> :
    <><rect x="28" y="33" width="64" height="14" rx="5" />{view === "INFERIOR" ? <>
      <rect x="54" y="38" width="12" height="4" rx="2" />
      <path d="M37 40h2m3 0h2m3 0h2m22 0h2m3 0h2m3 0h2" strokeLinecap="round" />
    </> : <><path d="M43 37h12m22 0h5" /><circle cx="68" cy="40" r="1" /></>}</>;
}

export function EquipmentDrawing({ diagram, marks, onMark }: {
  diagram: EquipmentDiagram; marks: DamageMark[];
  onMark?: (view: DeviceView, x: number, y: number) => void;
}) {
  function place(event: MouseEvent<HTMLButtonElement>, view: DeviceView) {
    const bounds = event.currentTarget.getBoundingClientRect();
    // La activación por teclado coloca el punto en el centro.
    const relative = (value: number, start: number, size: number) =>
      event.detail === 0 || size === 0 ? 500 : Math.max(0, Math.min(1000, Math.round((value - start) * 1000 / size)));
    onMark?.(view, relative(event.clientX, bounds.left, bounds.width), relative(event.clientY, bounds.top, bounds.height));
  }

  return <div className="reception-diagram" aria-label="Diagrama de seis vistas">
    {(Object.keys(views) as DeviceView[]).map(view => {
      const drawing = <svg viewBox="0 0 120 80" preserveAspectRatio="none" aria-hidden="true">
        <g className="reception-silhouette"><Silhouette diagram={diagram} view={view} /></g>
        {marks.map((mark, index) => mark.view === view && <g className="reception-marker" key={index}
          transform={`translate(${mark.x * .12} ${mark.y * .08})`}>
          <circle r="5" /><text dy=".33em" textAnchor="middle">{index + 1}</text>
        </g>)}
      </svg>;
      return <div className="reception-view" key={view}>
        <strong>{views[view]}</strong>
        {onMark ? <button type="button" className="reception-drawing" aria-label={`Marcar daño en ${views[view]}`}
          onClick={event => place(event, view)}>{drawing}</button> :
          <div className="reception-drawing">{drawing}</div>}
      </div>;
    })}
  </div>;
}

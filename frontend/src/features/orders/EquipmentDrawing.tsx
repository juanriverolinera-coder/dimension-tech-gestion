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
    {view === "FRENTE" ? <rect x="38" y="11" width="44" height="57" rx="4" /> :
      <><rect x="40" y="11" width="13" height="16" rx="3" /><circle cx="46.5" cy="17" r="2.5" /></>}
  </> : side ? <><rect x="53" y="5" width="14" height="70" rx="5" /><path d="M60 23v12m0 5v10" /></> :
    <><rect x="28" y="33" width="64" height="14" rx="5" /><path d="M55 40h10" /></>;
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

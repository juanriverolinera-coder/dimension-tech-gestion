export function PuestosAdicionales({ puestos, principal, seleccion, onChange }: {
  puestos: { id: string; name: string }[];
  principal: string;
  seleccion: string[];
  onChange(ids: string[]): void;
}) {
  const opciones = puestos.filter(puesto => puesto.id !== principal);
  return <fieldset className="rrhh-puestos-adicionales">
    <legend>Puestos adicionales</legend>
    {opciones.length === 0 && <p className="field-hint">No hay otros puestos activos.</p>}
    {opciones.map(puesto => <label key={puesto.id} className="check-label">
      <input type="checkbox" checked={seleccion.includes(puesto.id)} onChange={event =>
        onChange(event.target.checked ? [...seleccion, puesto.id] : seleccion.filter(id => id !== puesto.id))} />
      {puesto.name}
    </label>)}
  </fieldset>;
}

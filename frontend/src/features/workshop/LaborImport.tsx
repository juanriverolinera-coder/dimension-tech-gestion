import { useRef, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { apiRequest } from "../../api/client";
import { publicText } from "../../lib/publicText";

type Summary = {
  created: number; updated: number; unchanged: number; omitted: number; repeated: number;
  newTypes: string[]; revision: string;
};

function upload(file: File, revision?: string) {
  const body = new FormData();
  body.append("file", file);
  if (revision) body.append("revision", revision);
  return apiRequest<Summary>("/tariffs/catalog/import/" + (revision ? "confirm" : "preview"), { method: "POST", body });
}

export function LaborImport() {
  const input = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File>();
  const client = useQueryClient();
  const preview = useMutation({ mutationFn: (source: File) => upload(source) });
  const confirm = useMutation({
    mutationFn: ({source, revision}: {source: File; revision: string}) => upload(source, revision),
    onSuccess: async () => {
      setFile(undefined);
      preview.reset();
      await Promise.all(["admin-tariffs", "tariffs"].map(key => client.invalidateQueries({queryKey: [key]})));
    }
  });
  const pending = preview.isPending || confirm.isPending;
  const summary = preview.data;
  const error = preview.error ?? confirm.error;
  return <div className="labor-import">
    <input hidden ref={input} aria-label="Planilla de mano de obra" type="file" accept=".xlsx,.csv"
      disabled={pending} onChange={event => {
        const source = event.target.files?.[0];
        if (!source) return;
        event.target.value = "";
        setFile(source);
        confirm.reset();
        preview.mutate(source);
      }} />
    <button type="button" disabled={pending} onClick={() => input.current?.click()}>Importar planilla (.xlsx / .csv)</button>
    {pending && <p role="status">{preview.isPending ? "Leyendo planilla…" : "Guardando precios…"}</p>}
    {error && <p role="alert">{error.message}</p>}
    {file && summary && <section className="data-panel" aria-label="Vista previa de importación">
      <h3>Vista previa · {publicText(file.name)}</h3>
      <dl>
        <div><dt>Servicios nuevos</dt><dd>{summary.created}</dd></div>
        <div><dt>Servicios a actualizar</dt><dd>{summary.updated}</dd></div>
        <div><dt>Sin cambios</dt><dd>{summary.unchanged}</dd></div>
        <div><dt>Títulos y notas omitidos</dt><dd>{summary.omitted}</dd></div>
        <div><dt>Filas repetidas</dt><dd>{summary.repeated}</dd></div>
      </dl>
      <p>Listas en ARS · Particular, Taller / Local, Comisión y Gremio.</p>
      {summary.newTypes.length > 0 && <p>Se crearán estos tipos de equipo sin exigir IMEI: {publicText(summary.newTypes.join(", "))}.</p>}
      {summary.created + summary.updated > 0 ?
        <button type="button" disabled={pending || confirm.isError}
          onClick={() => confirm.mutate({source: file, revision: summary.revision})}>Confirmar importación</button>
        : <p role="status">Los precios ya están al día. No se crearán versiones nuevas.</p>}
      <button type="button" className="button-secondary" disabled={pending}
        onClick={() => { setFile(undefined); preview.reset(); confirm.reset(); }}>Cerrar vista previa</button>
    </section>}
    {confirm.isSuccess && <p className="success-note" role="status">
      Importación completada · {confirm.data.created} servicios nuevos · {confirm.data.updated} actualizados.
    </p>}
  </div>;
}

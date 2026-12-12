import { useEffect, useState, type FormEvent } from "react";
import { useMutation } from "@tanstack/react-query";
import { InventarioDialog } from "./InventarioDialog";
import { actualizarFoto, obtenerFoto, type Item } from "./inventarioB2Api";
import { mensajeInventario } from "./IngresoInventario";

export function FotoProducto({ item, esAdministrador, onUpdated }: {
  item: Item; esAdministrador: boolean; onUpdated(): void;
}) {
  const [url, setUrl] = useState("");
  const [abierta, setAbierta] = useState(false);
  useEffect(() => {
    setUrl("");
    if (!item.fotoVersion) return;
    const controller = new AbortController();
    let objectUrl = "";
    obtenerFoto(item, controller.signal).then(blob => {
      if (controller.signal.aborted) return;
      objectUrl = URL.createObjectURL(blob);
      setUrl(objectUrl);
    }).catch(() => {});
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [item.itemId, item.sucursalId, item.fotoVersion]);

  const guardar = useMutation({
    mutationFn: async (foto: File) => actualizarFoto(item, foto),
    onSuccess: () => onUpdated()
  });

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const foto = new FormData(event.currentTarget).get("foto");
    if (foto instanceof File && foto.size) guardar.mutate(foto);
  }

  const miniatura = url ? <img className="b2-foto-miniatura" src={url} alt="" /> :
    <span className="b2-foto-placeholder">Sin foto</span>;
  return <>
    {url || esAdministrador ? <button type="button" className="button-secondary b2-foto-boton"
      aria-label={`${url ? "Ampliar foto de" : "Agregar foto a"} ${item.nombre}`} onClick={() => setAbierta(true)}>
      {miniatura}
    </button> : miniatura}
    {abierta && <InventarioDialog title={`Foto de ${item.nombre}`} onClose={() => setAbierta(false)}>
      {url && <img className="b2-foto-ampliada" src={url} alt={item.nombre} />}
      {esAdministrador && <form className="customer-form" onSubmit={submit}>
        <label>Foto del producto (JPG, PNG o WebP, hasta 5 MB)
          <input name="foto" type="file" accept="image/jpeg,image/png,image/webp" required />
        </label>
        <button disabled={guardar.isPending}>Guardar foto</button>
        {guardar.isSuccess && <p role="status">Foto guardada.</p>}
        {guardar.isError && <p role="alert">{mensajeInventario(guardar.error, "No se pudo guardar la foto.")}</p>}
      </form>}
    </InventarioDialog>}
  </>;
}

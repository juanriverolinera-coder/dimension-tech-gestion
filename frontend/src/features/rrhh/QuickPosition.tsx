import { useContext } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { apiRequest } from "../../api/client";
import { AdminCatalog, QuickAdd } from "../QuickAdd";
import { mensajeRrhh } from "./rrhhApi";

type Option = { id: string; name: string };
type Position = Option & { roleCode: string; roleName: string };
type Props = { select(position: Position): void };

function PositionForm({ select }: Props) {
  const client = useQueryClient();
  const areas = useQuery({ queryKey: ["position-areas"], queryFn: () => apiRequest<Option[]>("/admin/areas") });
  const roles = useQuery({ queryKey: ["position-roles"], queryFn: () =>
    apiRequest<(Option & { code: string })[]>("/admin/roles") });
  const create = useMutation({
    mutationFn: (form: FormData) => apiRequest<Position>("/admin/positions", {
      method: "POST", body: JSON.stringify(Object.fromEntries(form))
    }),
    onSuccess: async position => {
      await client.invalidateQueries({ queryKey: ["rrhh-puestos-edicion"] });
      select(position);
    }
  });
  if (areas.isError || roles.isError) return <p role="alert">No se pudieron cargar las áreas y perfiles.</p>;
  return <form className="customer-form" onSubmit={e => {
    e.preventDefault();
    create.mutate(new FormData(e.currentTarget));
  }}>
    <label>Nombre del puesto<input name="name" required maxLength={100} /></label>
    <label>Área<select name="areaId" required defaultValue="">
      <option value="">Seleccionar área</option>
      {areas.data?.map(a => <option key={a.id} value={a.id}>{a.name}</option>)}
    </select></label>
    <label>Perfil de permisos<select name="roleId" required defaultValue="">
      <option value="">Seleccionar perfil</option>
      {roles.data?.filter(r => !/^ADMIN/i.test(r.code)).map(r => <option key={r.id} value={r.id}>{r.name}</option>)}
    </select></label>
    {create.isError && <p role="alert">{mensajeRrhh(create.error)}</p>}
    <button disabled={create.isPending}>Crear puesto</button>
  </form>;
}

export function QuickPosition({ select }: Props) {
  const admin = useContext(AdminCatalog);
  return admin && <QuickAdd title="Nuevo puesto laboral">{close =>
    <PositionForm select={position => { select(position); close(); }} />
  }</QuickAdd>;
}

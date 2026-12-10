import { useEffect, useId, useRef, type ReactNode } from "react";

export function InventarioDialog({ title, onClose, busy = false, children }: {
  title: string; onClose(): void; busy?: boolean; children: ReactNode;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  useEffect(() => {
    const element = ref.current;
    if (!element) return;
    if (typeof element.showModal === "function") element.showModal();
    else element.setAttribute("open", "");
    return () => {
      if (typeof element.close === "function") element.close();
      else element.removeAttribute("open");
    };
  }, []);
  return <dialog ref={ref} className="b2-dialog" aria-labelledby={id} onCancel={(event) => {
    event.preventDefault();
    if (!busy) onClose();
  }}>
    <div className="b2-heading"><h2 id={id}>{title}</h2>
      <button type="button" className="button-secondary compact" onClick={onClose} disabled={busy}>Cerrar</button>
    </div>
    {children}
  </dialog>;
}

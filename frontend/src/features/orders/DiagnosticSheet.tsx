import type { WorkshopInspection } from "./orderApi";

const components = {
  CAMARA_FRONTAL: "Cámaras frontales", CAMARA_TRASERA: "Cámaras traseras", ANTENA: "Antena",
  MICROFONO: "Micrófono", AURICULAR: "Auricular", BOTONERA: "Botonería física",
  BOTONERIA_TACTICA: "Botonería táctica", PANEL_TACTIL: "Panel táctil", CARGA: "Puerto de carga",
  JACK: "Jack - conexión", MOTOR_HAPTICO: "Motor háptico", BATERIA: "Batería",
  ESCANER_DACTILAR: "Escáner dactilar", DISPLAY: "Display - pantalla", BOCINAS: "Bocinas",
  MEMBRANA_TECLADO: "Membrana de teclado", TAPA_SERVICIO: "Tapa de servicio",
  SENSOR_PROXIMIDAD: "Sensor de proximidad", SENSOR_LUZ: "Sensor de luz", LED_INDICADOR: "Led indicador",
  FLASH_LED: "Flash led", FLEX: "Flex", VIBRADOR: "Vibrador", SIM: "Bandeja SIM",
  LECTOR_MEMORIA: "Lector de memoria", PROCESADOR: "Procesador", ALTAVOZ: "Altavoz",
  MEMORIA_RAM: "Memoria RAM", GIROSCOPIO: "Giroscopio", ACELEROMETRO: "Acelerómetro",
};
const legacyNames: Record<string, string> = {
  ...components, CAMARA_FRONTAL: "Cámara frontal", CAMARA_TRASERA: "Cámara trasera",
  PANTALLA: "Pantalla / táctil", BIOMETRIA: "Huella / Face ID", CONECTIVIDAD: "Señal / Wi-Fi",
};
const legacy = { FUNCIONA: "Funciona", FALLA: "Con falla", NO_TESTEABLE: "No testeable" };
const options = [["BIEN", "Bien", "✓"], ["REGULAR", "Regular", "△"], ["MALO", "Malo", "✕"]] as const;
const rows = Object.entries(components);

export function DiagnosticSheet({ value, change }: {
  value: WorkshopInspection;
  change?: (patch: Partial<WorkshopInspection>) => void;
}) {
  const previous = Object.entries(value.checks).filter(([, result]) => Object.hasOwn(legacy, result));
  if (previous.length) return <ul>{previous.map(([key, result]) =>
    <li key={key}>{legacyNames[key]} · <span>{legacy[result as keyof typeof legacy]}</span></li>)}</ul>;

  return <div className="odr-checklist">
    <strong>Chequeo funcional</strong>
    <div className="odr-key">{options.map(([code, name, icon]) => <span key={code}>{icon} {name}</span>)}</div>
    <div className="odr-columns">{[0, 15].map(start => <div key={start}>
      <div className="odr-row"><strong>Componente</strong>{options.map(([code, name, icon]) =>
        <b key={code} title={name}>{icon}</b>)}</div>
      {rows.slice(start, start + 15).map(([key, label]) => <div className="odr-row" key={key}>
        <span>{label}</span>
        {options.map(([code, name]) => {
          const selected = value.checks[key] === code;
          const title = `${label} · ${name}`;
          return change ? <label key={code} title={title}>
            <input type="radio" name={key} aria-label={title} checked={selected} readOnly
              onClick={() => {
                const checks = { ...value.checks };
                if (selected) delete checks[key];
                else checks[key] = code;
                change({ checks });
              }} />
          </label> : <span key={code} aria-label={title}>{selected ? "◉" : "○"}</span>;
        })}
      </div>)}
    </div>)}</div>
    {change ? <label>Información adicional<textarea rows={2} maxLength={500} value={value.additionalInfo ?? ""}
      onChange={event => change({ additionalInfo: event.target.value })} /></label>
      : value.additionalInfo && <p className="reception-note"><strong>Información adicional</strong><br />{value.additionalInfo}</p>}
  </div>;
}

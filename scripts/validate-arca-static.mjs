import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const html = await readFile(
  new URL("../backend/src/main/resources/static/admin/arca/index.html", import.meta.url),
  "utf8",
);
const js = await readFile(
  new URL("../backend/src/main/resources/static/admin/arca/arca-setup.js", import.meta.url),
  "utf8",
);

assert.match(html, /<html lang="es">/, "La pantalla debe declarar idioma español.");
assert.match(html, /<script src="\.\/arca-setup\.js" defer><\/script>/,
  "La pantalla debe cargar el cliente JavaScript desde el mismo directorio.");
assert.equal((html.match(/data-panel=/g) ?? []).length, 4,
  "El asistente debe conservar sus cuatro paneles.");
assert.equal((html.match(/data-step=/g) ?? []).length, 4,
  "El asistente debe conservar sus cuatro pasos.");
assert.match(html, /id="sandbox"/, "Homologación debe estar identificada en la interfaz.");
assert.match(html, /id="production"|Producción/, "La interfaz debe informar el estado de producción.");
assert.match(html, /disabled[^>]*>[\s\S]*?Producción|Producción[\s\S]*?disabled/,
  "Producción debe permanecer deshabilitada en la interfaz.");

assert.match(js, /const api = ["']\/api\/v1["']/,
  "La API debe consumirse desde el mismo origen.");
assert.match(js, /credentials:\s*["']same-origin["']/,
  "Las solicitudes deben conservar la política same-origin.");
assert.match(js, /\/admin\/integrations\/arca\/verify/,
  "Debe existir el flujo de verificación remota.");
assert.match(js, /\/admin\/integrations\/arca\/credentials\/pending/,
  "Debe existir el descarte de una renovación pendiente.");
assert.match(js, /\/admin\/integrations\/arca\/credentials\/cleanup/,
  "Debe existir el reintento de limpieza segura.");
assert.match(js, /\/admin\/integrations\/arca\/issuance\/disable/,
  "Debe existir el bloqueo administrativo de emisión.");
assert.match(js, /\/admin\/integrations\/arca\/issuance\/enable/,
  "La habilitación de homologación debe requerir una acción administrativa.");
assert.doesNotMatch(js, /localStorage|sessionStorage/,
  "No se permite persistir tokens o credenciales en almacenamiento web persistente.");
assert.match(js, /let current = 0, accessToken = null/,
  "El token debe mantenerse únicamente en memoria de la página.");

console.log("ARCA static screen validation: OK");

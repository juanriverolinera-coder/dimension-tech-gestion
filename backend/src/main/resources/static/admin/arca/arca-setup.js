(() => {
  let current = 0, accessToken = null, currentConfig = null;
  const api = "/api/v1";
  const panels = [...document.querySelectorAll("[data-panel]")];
  const steps = [...document.querySelectorAll("[data-step]")];
  const back = document.getElementById("back");
  const next = document.getElementById("next");

  function status(message, kind = "info") {
    let node = document.getElementById("live-status");
    if (!node) {
      node = document.createElement("div");
      node.id = "live-status";
      node.className = "status";
      document.querySelector(".content").prepend(node);
    }
    node.textContent = message;
    node.dataset.kind = kind;
  }
  const authHeaders = () => ({ Authorization: "Bearer " + accessToken });
  async function request(path, options = {}) {
    const response = await fetch(api + path, {
      ...options,
      headers: { ...authHeaders(), ...(options.headers || {}) },
      credentials: "same-origin"
    });
    if (response.status === 204) return null;
    const raw = await response.text();
    let data = null;
    try { data = raw ? JSON.parse(raw) : null; } catch {}
    if (!response.ok) throw new Error(data?.message || data?.detail || ("Error del servidor (" + response.status + ")"));
    return data;
  }
  function show(n) {
    current = Math.max(0, Math.min(3, n));
    panels.forEach((p, i) => p.classList.toggle("active", i === current));
    steps.forEach((s, i) => {
      s.classList.toggle("active", i === current);
      s.classList.toggle("done", i < current);
      s.querySelector(".num").textContent = i < current ? "✓" : String(i + 1);
    });
    back.disabled = current === 0;
    next.textContent = current === 3 ? "Verificar con ARCA" : "Continuar →";
    next.disabled = false;
  }
  function fillForm(c) {
    currentConfig = c || null;
    document.getElementById("cuit").value = c?.cuitEmisor || "";
    document.getElementById("iva").value = c?.condicionIva || "";
    document.getElementById("legal").value = c?.razonSocial || "";
    document.getElementById("point").value = c?.puntoVenta ?? "";
    document.getElementById("address").value = c?.domicilioFiscal || "";
    const lines = [
      "Estado ARCA: " + (c?.estado || "INCOMPLETA"),
      "Certificado activo: " + (c?.certificadoNumeroSerie || "No configurado"),
      "Emisión: " + (c?.emisionHabilitada ? "HABILITADA EN HOMOLOGACIÓN" : "BLOQUEADA")
    ];
    if (c?.certificadoValidoHasta) lines.push("Vence: " + new Date(c.certificadoValidoHasta).toLocaleString("es-AR"));
    if (c?.renovacionPendiente) lines.push("Renovación pendiente: " + (c.certificadoPendienteNumeroSerie || "nuevo certificado"));
    status(lines.join(" · "));
  }
  function fiscalPayload() {
    const cuit = document.getElementById("cuit").value.replace(/\D/g, "");
    const point = Number(document.getElementById("point").value);
    const iva = document.getElementById("iva").value;
    const legal = document.getElementById("legal").value.trim();
    const address = document.getElementById("address").value.trim();
    if (!/^\d{11}$/.test(cuit) || !iva || !legal || !Number.isInteger(point) || point < 1 || point > 99998 || !address)
      throw new Error("Completá CUIT (11 dígitos), condición de IVA, razón social, punto de venta y domicilio fiscal.");
    return { cuitEmisor: cuit, razonSocial: legal, condicionIva: iva, puntoVenta: point, domicilioFiscal: address };
  }
  async function loadConfiguration() {
    const c = await request("/admin/integrations/arca/configuration");
    fillForm(c);
    return c;
  }
  async function saveFiscal() {
    const payload = fiscalPayload();
    const unchanged = currentConfig &&
      payload.cuitEmisor === currentConfig.cuitEmisor &&
      payload.razonSocial === currentConfig.razonSocial &&
      payload.condicionIva === currentConfig.condicionIva &&
      payload.puntoVenta === currentConfig.puntoVenta &&
      payload.domicilioFiscal === currentConfig.domicilioFiscal;
    if (unchanged) return;
    const c = await request("/admin/integrations/arca/configuration", {
      method: "PUT", headers: { "Content-Type": "application/json" }, body: JSON.stringify(payload)
    });
    fillForm(c);
    status("Datos fiscales guardados. Las verificaciones deben repetirse porque cambió la configuración.");
  }
  async function uploadCredentials() {
    const cert = document.getElementById("cert").files[0];
    const key = document.getElementById("key").files[0];
    if (!cert && !key) return;
    if (!cert || !key) throw new Error("Seleccioná el certificado y su clave privada para continuar.");
    const form = new FormData();
    form.append("certificate", cert);
    form.append("privateKey", key);
    await request("/admin/integrations/arca/credentials", { method: "POST", body: form });
    document.getElementById("cert").value = "";
    document.getElementById("key").value = "";
    document.getElementById("cert-name").textContent = "No se seleccionó ningún certificado";
    document.getElementById("key-name").textContent = "No se seleccionó ninguna clave";
    await loadConfiguration();
    status("Nuevo par validado localmente y guardado como renovación pendiente. El certificado activo anterior se conserva.");
  }
  async function verifyArca() {
    status("Verificando certificado, CUIT, WSAA y punto de venta contra ARCA homologación…");
    const result = await request("/admin/integrations/arca/verify", { method: "POST" });
    await loadConfiguration();
    status(result.message || "Verificación completada. La emisión continúa bloqueada.");
  }
  async function login(email, password) {
    const response = await fetch(api + "/auth/login", {
      method: "POST", headers: { "Content-Type": "application/json" },
      credentials: "same-origin", body: JSON.stringify({ email, password })
    });
    const raw = await response.text();
    let data = {};
    try { data = raw ? JSON.parse(raw) : {}; } catch {}
    if (!response.ok) throw new Error(data.message || data.detail || "No se pudo iniciar sesión.");
    accessToken = data.accessToken;
    if (!accessToken) throw new Error("El servidor no devolvió una sesión válida.");
    await loadConfiguration();
    document.getElementById("login-layer").remove();
    document.getElementById("session-status").textContent = "● Administrador autenticado";
  }
  function addLogin() {
    const layer = document.createElement("div");
    layer.id = "login-layer";
    layer.style.cssText = "position:fixed;inset:0;z-index:20;background:#050a12ef;display:grid;place-items:center;padding:18px";
    layer.innerHTML = '<form id="login-form" style="width:min(440px,100%);background:#101a2a;border:1px solid #314765;border-radius:18px;padding:26px;box-shadow:0 25px 80px #0009;color:#edf4ff"><div class="eyebrow">Acceso protegido</div><h2 style="margin:8px 0 6px">Ingresá como administrador</h2><p style="color:#91a3ba;font-size:13px;margin:0 0 20px">La sesión se mantiene solo en memoria mientras esta pantalla está abierta. No se guarda la contraseña ni el token en el navegador.</p><div class="field" style="margin-bottom:14px"><label for="login-email">Email</label><input id="login-email" type="email" autocomplete="username" required></div><div class="field"><label for="login-password">Contraseña</label><input id="login-password" type="password" autocomplete="current-password" required></div><div id="login-error" class="status" style="display:none"></div><button class="btn primary" style="width:100%;margin-top:20px" type="submit">Iniciar sesión</button></form>';
    document.body.appendChild(layer);
    layer.querySelector("form").addEventListener("submit", async e => {
      e.preventDefault();
      const button = e.currentTarget.querySelector("button");
      const error = layer.querySelector("#login-error");
      button.disabled = true; error.style.display = "none";
      try { await login(layer.querySelector("#login-email").value, layer.querySelector("#login-password").value); }
      catch (err) { error.textContent = err.message; error.style.display = "block"; button.disabled = false; }
    });
  }

  back.addEventListener("click", () => show(current - 1));
  next.addEventListener("click", async () => {
    next.disabled = true;
    try {
      if (current === 0) await saveFiscal();
      if (current === 1) await uploadCredentials();
      if (current < 3) show(current + 1);
      else await verifyArca();
    } catch (err) { status(err.message, "error"); }
    finally { next.disabled = false; }
  });
  steps.forEach(s => s.addEventListener("click", () => { const target = Number(s.dataset.step); if (target <= current) show(target); }));
  document.getElementById("cert").addEventListener("change", e => document.getElementById("cert-name").textContent = e.target.files[0]?.name || "No se seleccionó ningún certificado");
  document.getElementById("key").addEventListener("change", e => document.getElementById("key-name").textContent = e.target.files[0]?.name || "No se seleccionó ninguna clave");

  document.querySelector(".content").insertAdjacentHTML("beforeend",
    '<div class="actions" id="admin-actions" style="border-top:0;padding-top:0;flex-wrap:wrap"><button class="btn" id="discard-renewal" type="button">Descartar renovación pendiente</button><button class="btn" id="cleanup-secrets" type="button">Reintentar limpieza segura</button><button class="btn" id="disable-issuance" type="button">Bloquear emisión</button><button class="btn primary" id="enable-issuance" type="button">Habilitar emisión de prueba</button><button class="btn" id="logout" type="button">Cerrar sesión</button></div>');
  document.getElementById("discard-renewal").addEventListener("click", async () => {
    try { await request("/admin/integrations/arca/credentials/pending", { method: "DELETE" }); await loadConfiguration(); status("Renovación descartada. Las credenciales activas se conservaron."); }
    catch (e) { status(e.message, "error"); }
  });
  document.getElementById("cleanup-secrets").addEventListener("click", async () => {
    try { const n = await request("/admin/integrations/arca/credentials/cleanup", { method: "POST" }); status("Limpieza segura completada. Referencias retiradas: " + n); }
    catch (e) { status(e.message, "error"); }
  });
  document.getElementById("disable-issuance").addEventListener("click", async () => {
    try { await request("/admin/integrations/arca/issuance/disable", { method: "POST" }); await loadConfiguration(); status("Emisión fiscal bloqueada."); }
    catch (e) { status(e.message, "error"); }
  });
  document.getElementById("enable-issuance").addEventListener("click", async () => {
    if (!confirm("¿Habilitar la emisión de comprobantes de PRUEBA en homologación? Producción seguirá bloqueada.")) return;
    try { await request("/admin/integrations/arca/issuance/enable", { method: "POST" }); await loadConfiguration(); status("Emisión de prueba habilitada en homologación."); }
    catch (e) { status(e.message, "error"); }
  });
  document.getElementById("logout").addEventListener("click", async () => {
    try { await request("/auth/logout", { method: "POST" }); } catch {}
    accessToken = null; location.reload();
  });
  show(0);
  addLogin();
})();

package ar.com.dimensiontech.gestion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import ar.com.dimensiontech.gestion.branding.BrandHeader
import ar.com.dimensiontech.gestion.branding.BrandSurface
import ar.com.dimensiontech.gestion.branding.BrandingRemote
import ar.com.dimensiontech.gestion.branding.DimensionTheme
import ar.com.dimensiontech.gestion.branding.LoadedBranding
import ar.com.dimensiontech.gestion.branding.LocalBranding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import ar.com.dimensiontech.gestion.data.remote.WorkContextResponse
import ar.com.dimensiontech.gestion.data.remote.AuthApi
import ar.com.dimensiontech.gestion.data.remote.NetworkModule
import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import ar.com.dimensiontech.gestion.data.remote.FinanceApi
import ar.com.dimensiontech.gestion.ui.CustomerScreen
import ar.com.dimensiontech.gestion.ui.EquipmentScreen
import ar.com.dimensiontech.gestion.ui.OrderIntakeScreen
import ar.com.dimensiontech.gestion.ui.WorkshopScreen
import ar.com.dimensiontech.gestion.ui.InventoryScreen
import ar.com.dimensiontech.gestion.ui.FinanceScreen
import ar.com.dimensiontech.gestion.data.repository.AuthRepository
import ar.com.dimensiontech.gestion.data.session.TokenStore
import ar.com.dimensiontech.gestion.data.offline.OfflineMaintenanceScheduler
import ar.com.dimensiontech.gestion.ui.AuthUiState
import ar.com.dimensiontech.gestion.ui.AuthViewModel

class MainActivity : ComponentActivity() {
    private val tokenStore by lazy(LazyThreadSafetyMode.NONE) {
        TokenStore(applicationContext)
    }
    private val authViewModel: AuthViewModel by viewModels {
        AuthViewModelFactory(
            AuthRepository(NetworkModule.authApi(tokenStore), tokenStore, applicationContext)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfflineMaintenanceScheduler.schedule(applicationContext)
        setContent {
            var branding by remember { mutableStateOf(LoadedBranding()) }
            val scope = rememberCoroutineScope()
            LifecycleResumeEffect(Unit) {
                val job = scope.launch { branding = BrandingRemote.load() }
                onPauseOrDispose { job.cancel() }
            }
            CompositionLocalProvider(LocalBranding provides branding) {
                DimensionTheme {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        AuthApplication(authViewModel, NetworkModule.authApi(tokenStore), NetworkModule.operationsApi(tokenStore), NetworkModule.financeApi(tokenStore))
                    }
                }
            }
        }
    }
}

private class AuthViewModelFactory(
    private val repository: AuthRepository
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (!modelClass.isAssignableFrom(AuthViewModel::class.java)) {
            throw IllegalArgumentException("ViewModel no soportado: ${modelClass.name}")
        }
        @Suppress("UNCHECKED_CAST")
        return AuthViewModel(repository) as T
    }
}

@Composable
private fun AuthApplication(viewModel: AuthViewModel, authApi: AuthApi, operationsApi: OperationsApi, financeApi: FinanceApi) {
    val state by viewModel.state.collectAsState()
    var showDemo by rememberSaveable { mutableStateOf(false) }
    if (BuildConfig.DEBUG && showDemo) {
        DemoAndroidScreen(onExit = { showDemo = false })
        return
    }
    when (val current = state) {
        AuthUiState.Loading -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
            Text("Conectando con Dimensión Tech…", modifier = Modifier.padding(top = 16.dp))
        }
        AuthUiState.SignedOut, is AuthUiState.Error -> {
            var recognized by remember(current) { mutableStateOf<Boolean?>(null) }
            LaunchedEffect(current) {
                recognized = viewModel.isTerminalRecognized()
            }
            LoginScreen(error = (current as? AuthUiState.Error)?.message, recognized = recognized,
                onLogin = viewModel::login, onDemo = { showDemo = true })
        }
        is AuthUiState.MustChangePassword -> PasswordScreen(
            email = current.email,
            error = current.error,
            onSubmit = { old, next -> viewModel.changePassword(current.email, old, next) },
            onLogout = viewModel::logout
        )
        is AuthUiState.SignedIn -> Dashboard(current.email, current.permissions, current.workContext, authApi, operationsApi, financeApi, viewModel::logout)
    }
}

@Composable
internal fun LoginScreen(
    error: String? = null,
    recognized: Boolean?,
    onLogin: (String, String, String?) -> Unit,
    onDemo: () -> Unit = {}
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    var showPairing by rememberSaveable { mutableStateOf(false) }
    val showPairingField = recognized == false || showPairing
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        BrandHeader()
        LocalBranding.current.details.slogan?.takeIf(String::isNotBlank)?.let {
            Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
        }
        Text("Gestión del taller", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
        Text("Ingresá con las credenciales asignadas por el administrador.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        OutlinedTextField(email, { email = it }, label = { Text("Correo electrónico") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Contraseña") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        if (showPairingField) {
            OutlinedTextField(
                pairingCode,
                { pairingCode = it.uppercase() },
                label = { Text("Código de vinculación del equipo") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
            )
            Text(
                "Solicitá el código a Administración. Se utiliza una sola vez para habilitar la terminal en su sucursal.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp)
            )
        } else if (recognized == true) {
            TextButton(onClick = { showPairing = true }) { Text("Vincular otro dispositivo") }
        }
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { onLogin(email.trim(), password, pairingCode.trim().takeIf { showPairingField && it.isNotBlank() }) },
            enabled = recognized != null && email.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
            Text("Ingresar al sistema")
        }
        if (BuildConfig.DEBUG) OutlinedButton(onClick = onDemo, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Text("Ver demostración del sistema")
        }
    }
}

@Composable
private fun PasswordScreen(
    email: String,
    error: String?,
    onSubmit: (String, String) -> Unit,
    onLogout: () -> Unit
) {
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center) {
        Text("Actualizá tu contraseña", style = MaterialTheme.typography.headlineSmall)
        Text("La credencial provisional debe reemplazarse antes de operar.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        OutlinedTextField(current, { current = it }, label = { Text("Contraseña provisional") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(next, { next = it }, label = { Text("Nueva contraseña") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        if (error != null) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { onSubmit(current, next) }, modifier = Modifier.fillMaxWidth().padding(top = 18.dp)) { Text("Actualizar contraseña") }
        OutlinedButton(onClick = onLogout, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Cerrar sesión") }
    }
}

private data class Module(val title: String, val description: String, val permission: String)

private val modules = listOf(
    Module("Clientes", "Fichas e historial de atención", "clientes.ver"),
    Module("Equipos", "Catálogo y datos de dispositivos", "equipos.ver"),
    Module("Recepción y órdenes", "Ingreso y seguimiento de reparaciones", "ordenes.ver"),
    Module("Taller", "Diagnóstico, presupuestos y calidad", "intervenciones.ver"),
    Module("Inventario", "Repuestos y movimientos", "inventario.ver"),
    Module("Compras y proveedores", "Facturas y cuentas por pagar", "compras.ver"),
    Module("Ventas", "Ventas y devoluciones", "ventas.ver"),
    Module("Caja y cobros", "Operaciones y cierres de caja", "caja.ver"),
    Module("Tesorería", "Transferencias y conciliaciones", "*")
)

@Composable
private fun Dashboard(
    email: String,
    permissions: List<String>,
    workContext: WorkContextResponse,
    authApi: AuthApi,
    api: OperationsApi,
    financeApi: FinanceApi,
    onLogout: () -> Unit
) {
    var activeScreen by rememberSaveable { mutableStateOf<String?>(null) }
    val screenStateHolder = rememberSaveableStateHolder()
    val visible = modules.filter {
        if (it.title == "Tesorería") workContext.isAdministrator
        else it.permission in permissions || "*" in permissions
    }
    val workstationTitle = if (workContext.isAdministrator) {
        "Administración central"
    } else {
        workContext.positionName ?: workContext.workstationTitle ?: workContext.roleName ?: "Puesto no asignado"
    }
    // The backend already returns only the permissions of the employee's single assigned position and branch.
    // Do not impose a second hard-coded role map here: newly configured positions must follow their server profile.
    val workstationModules = if (workContext.isAdministrator) visible.filter { it.title == "Tesorería" } else visible

    when (activeScreen) {
        "Clientes" -> screenStateHolder.SaveableStateProvider("Clientes") {
            CustomerScreen(api, permissions, onBack = { activeScreen = null })
        }
        "Equipos" -> screenStateHolder.SaveableStateProvider("Equipos") {
            EquipmentScreen(api, permissions, onBack = { activeScreen = null })
        }
        "Recepción y órdenes" -> screenStateHolder.SaveableStateProvider("Recepción y órdenes") {
            OrderIntakeScreen(api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null })
        }
        "Taller" -> screenStateHolder.SaveableStateProvider("Taller") {
            WorkshopScreen(api, authApi, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null })
        }
        "Inventario" -> screenStateHolder.SaveableStateProvider("Inventario") {
            InventoryScreen(api, authApi, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null })
        }
        "Ventas" -> screenStateHolder.SaveableStateProvider("Ventas") {
            FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "SALES")
        }
        "Caja y cobros" -> screenStateHolder.SaveableStateProvider("Caja y cobros") {
            FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "CASH")
        }
        "Compras y proveedores" -> screenStateHolder.SaveableStateProvider("Compras y proveedores") {
            FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "PURCHASES")
        }
        "Tesorería" -> screenStateHolder.SaveableStateProvider("Tesorería") {
            FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "TREASURY", isAdministrator = workContext.isAdministrator)
        }
        else -> Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                BrandHeader()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(workContext.branchName ?: "Administración central", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        Text(workstationTitle, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(email, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = onLogout) { Text("Salir") }
                }
            }
            Surface(color = BrandSurface, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Text(
                        if (workContext.isAdministrator) "SUPERVISIÓN CENTRAL" else "PUESTO Y SUCURSAL ASIGNADOS",
                        color = Color(0xFFB9D5F5),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        if (workContext.isAdministrator)
                            "Podés supervisar los indicadores de todas las sucursales. La operatoria de cada local permanece aislada."
                        else
                            "Operás únicamente en ${workContext.branchName ?: "tu sucursal asignada"}. El puesto y los permisos son definidos por Administración y no se pueden cambiar desde este equipo.",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 5.dp)
                    )
                }
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 18.dp)) {
                Text("Accesos de trabajo", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (workstationModules.isEmpty()) {
                    Text(
                        if (workContext.isAdministrator)
                            "La supervisión consolidada y la administración de sucursales, empleados, puestos y dispositivos se realizan desde la Administración Web."
                        else
                            "La cuenta no tiene un puesto operativo habilitado. Contactá a Administración.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                        items(workstationModules) { module ->
                            Surface(color = BrandSurface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(module.title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                        Text(module.description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                                    }
                                    Button(onClick = { activeScreen = module.title }) { Text("Abrir") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun DemoAndroidScreen(onExit: () -> Unit) {
    var page by rememberSaveable { mutableStateOf("Resumen") }
    val navy = Color(0xFF10243F)
    val blue = Color(0xFF1769C2)
    val muted = Color(0xFF718096)
    Column(Modifier.fillMaxSize()) {
        Surface(color = navy) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        Text("DIMENSIÓN TECH", color = Color(0xFF8CC5FF), fontWeight = FontWeight.Bold)
                        Text("GESTIÓN MÓVIL · CASEROS", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = onExit, colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text("Salir demo") }
                }
                Text(page, color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
                Text("Vista de demostración · Datos ficticios", color = Color(0xFFB9D5F5), style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Resumen", "Órdenes", "Orden").forEach { item ->
                if (page == item) Button(onClick = { page = item }, modifier = Modifier.weight(1f)) { Text(item) }
                else OutlinedButton(onClick = { page = item }, modifier = Modifier.weight(1f)) { Text(item) }
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (page == "Resumen") {
                item {
                    Text("Panel de control", color = navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Actividad del taller · Viernes 27 de noviembre", color = muted, style = MaterialTheme.typography.bodySmall)
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        DemoMetric("Órdenes abiertas", "12", Modifier.weight(1f))
                        DemoMetric("En reparación", "8", Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        DemoMetric("Para entregar", "5", Modifier.weight(1f))
                        DemoMetric("Ingresos del mes", "$2,84 M", Modifier.weight(1f))
                    }
                }
                item { DemoOrderCard(onClick = { page = "Orden" }) }
                item { Text("Movimientos recientes", color = navy, fontWeight = FontWeight.Bold) }
                items(listOf("OT-2026-00427 · iPhone 12 · Lista para entregar", "OT-2026-00426 · Moto G84 · En diagnóstico")) { label ->
                    Surface(color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                        Text(label, Modifier.fillMaxWidth().padding(14.dp), color = navy, style = MaterialTheme.typography.bodySmall)
                    }
                }
            } else if (page == "Órdenes") {
                item { Text("Órdenes de reparación", color = navy, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                item { DemoOrderCard(onClick = { page = "Orden" }) }
                items(listOf("OT-2026-00427 · Lucas Benítez · iPhone 12", "OT-2026-00426 · Sofía Ramírez · Motorola G84")) { label ->
                    Surface(color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                        Text(label, Modifier.fillMaxWidth().padding(14.dp), color = navy)
                    }
                }
            } else {
                item {
                    Surface(color = Color.White, shape = MaterialTheme.shapes.large, shadowElevation = 2.dp) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                            Text("ORDEN DE REPARACIÓN", color = blue, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            Text("OT-2026-00428", color = navy, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text("27/11/2026 · 09:42 · Presupuesto aprobado", color = muted, style = MaterialTheme.typography.bodySmall)
                            DemoOrderField("CLIENTE", "María Fernández · 11 5555-0182")
                            DemoOrderField("EQUIPO", "Samsung Galaxy A54 5G · Grafito")
                            DemoOrderField("IMEI", "356789104523671")
                            DemoOrderField("FALLA INFORMADA", "No carga correctamente; el conector presenta falso contacto.")
                            DemoOrderField("DIAGNÓSTICO", "Centro de carga desgastado. Se recomienda reemplazo y limpieza interna.")
                            DemoOrderField("TRABAJO", "Reemplazo de placa secundaria, limpieza y prueba de carga.")
                            DemoOrderField("REPUESTO", "Placa de carga Samsung A54 · $24.500")
                            DemoOrderField("MANO DE OBRA", "$38.000")
                            DemoOrderField("TOTAL", "$62.500")
                            DemoOrderField("SEÑA", "$20.000")
                            DemoOrderField("SALDO", "$42.500")
                            Text("Datos ficticios para demostración. La orden real se imprime desde la versión web conectada.", color = muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item { Spacer(Modifier.padding(bottom = 10.dp)) }
        }
    }
}

@Composable
private fun DemoMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(modifier, color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
        Column(Modifier.padding(13.dp)) {
            Text(label, color = Color(0xFF718096), style = MaterialTheme.typography.labelSmall)
            Text(value, color = Color(0xFF10243F), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp))
        }
    }
}

@Composable
private fun DemoOrderCard(onClick: () -> Unit) {
    Surface(color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
        Column(Modifier.fillMaxWidth().padding(15.dp)) {
            Text("ÚLTIMA ORDEN · OT-2026-00428", color = Color(0xFF1769C2), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Text("María Fernández", color = Color(0xFF10243F), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 7.dp))
            Text("Samsung Galaxy A54 5G · Presupuesto aprobado", color = Color(0xFF718096), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Ver orden completa") }
        }
    }
}

@Composable
private fun DemoOrderField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, color = Color(0xFF718096), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        Text(value, color = Color(0xFF25354D), style = MaterialTheme.typography.bodyMedium)
    }
}

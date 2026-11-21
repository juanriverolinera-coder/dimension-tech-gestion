package ar.com.dimensiontech.gestion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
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
    private lateinit var authViewModel: AuthViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfflineMaintenanceScheduler.schedule(applicationContext)
        val tokenStore = TokenStore(applicationContext)
        authViewModel = AuthViewModel(AuthRepository(NetworkModule.authApi(tokenStore), tokenStore, applicationContext))
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1769C2),
                    secondary = Color(0xFF10243F),
                    background = Color(0xFFF4F7FB),
                    surface = Color.White,
                    onPrimary = Color.White,
                    onSurface = Color(0xFF17263D)
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFFF4F7FB)) {
                    AuthApplication(authViewModel, NetworkModule.authApi(tokenStore), NetworkModule.operationsApi(tokenStore), NetworkModule.financeApi(tokenStore))
                }
            }
        }
    }
}

@Composable
private fun AuthApplication(viewModel: AuthViewModel, authApi: AuthApi, operationsApi: OperationsApi, financeApi: FinanceApi) {
    val state by viewModel.state.collectAsState()
    when (val current = state) {
        AuthUiState.Loading -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
            CircularProgressIndicator()
            Text("Conectando con Dimensión Tech…", modifier = Modifier.padding(top = 16.dp))
        }
        AuthUiState.SignedOut -> LoginScreen(onLogin = viewModel::login)
        is AuthUiState.Error -> LoginScreen(current.message, viewModel::login)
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
private fun LoginScreen(error: String? = null, onLogin: (String, String, String?) -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pairingCode by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("DIMENSIÓN TECH", color = Color(0xFF1769C2), fontWeight = FontWeight.Bold)
        Text("Gestión del taller", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 12.dp))
        Text("Ingresá con las credenciales asignadas por el administrador.", color = Color(0xFF718096), modifier = Modifier.padding(top = 8.dp, bottom = 24.dp))
        OutlinedTextField(email, { email = it }, label = { Text("Correo electrónico") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(password, { password = it }, label = { Text("Contraseña") }, visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        OutlinedTextField(
            pairingCode,
            { pairingCode = it.uppercase() },
            label = { Text("Código de vinculación (primera vez)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        Text(
            "Solicitá el código a Administración. Se utiliza una sola vez para habilitar este equipo en su sucursal y puesto.",
            color = Color(0xFF718096),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp)
        )
        if (error != null) Text(error, color = Color(0xFFB42318), modifier = Modifier.padding(top = 12.dp))
        Button(onClick = { onLogin(email.trim(), password, pairingCode.trim().takeIf { it.isNotBlank() }) }, enabled = email.isNotBlank() && password.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
            Text("Ingresar al sistema")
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
        Text("La credencial provisional debe reemplazarse antes de operar.", color = Color(0xFF718096), modifier = Modifier.padding(vertical = 12.dp))
        OutlinedTextField(current, { current = it }, label = { Text("Contraseña provisional") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(next, { next = it }, label = { Text("Nueva contraseña") }, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        if (error != null) Text(error, color = Color(0xFFB42318), modifier = Modifier.padding(top = 12.dp))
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
    var activeScreen by remember { mutableStateOf<String?>(null) }
    val visible = modules.filter { it.permission in permissions || "*" in permissions }
    val roleModules = mapOf(
        "RECEPCION" to listOf("Clientes", "Equipos", "Recepción y órdenes"),
        "TALLER_TECNICO" to listOf("Taller", "Recepción y órdenes"),
        "TECNICO" to listOf("Taller", "Recepción y órdenes"),
        "TALLER" to listOf("Taller", "Recepción y órdenes"),
        "INVENTARIO_COMPRAS" to listOf("Inventario", "Compras y proveedores"),
        "INVENTARIO" to listOf("Inventario", "Compras y proveedores"),
        "COMPRAS" to listOf("Inventario", "Compras y proveedores"),
        "CAJA_VENTAS" to listOf("Ventas", "Caja y cobros"),
        "CAJA" to listOf("Ventas", "Caja y cobros"),
        "VENTAS" to listOf("Ventas", "Caja y cobros"),
        "TESORERIA" to listOf("Tesorería", "Compras y proveedores")
    )
    val workstationTitle = if (workContext.isAdministrator) {
        "Administración central"
    } else {
        workContext.positionName ?: workContext.workstationTitle ?: workContext.roleName ?: "Puesto no asignado"
    }
    val assignedTitles = if (workContext.isAdministrator) {
        emptyList()
    } else {
        roleModules[workContext.roleCode?.uppercase()] ?: emptyList()
    }
    val workstationModules = visible.filter { it.title in assignedTitles }.distinctBy { it.title }

    when (activeScreen) {
        "Clientes" -> CustomerScreen(api, permissions, onBack = { activeScreen = null })
        "Equipos" -> EquipmentScreen(api, permissions, onBack = { activeScreen = null })
        "Recepción y órdenes" -> OrderIntakeScreen(api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null })
        "Taller" -> WorkshopScreen(api, authApi, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null })
        "Inventario" -> InventoryScreen(api, authApi, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null })
        "Ventas" -> FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "SALES")
        "Caja y cobros" -> FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "CASH")
        "Compras y proveedores" -> FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "PURCHASES")
        "Tesorería" -> FinanceScreen(financeApi, api, permissions, workContext.branchId.orEmpty(), onBack = { activeScreen = null }, initialArea = "TREASURY")
        else -> Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text("DIMENSIÓN TECH", color = Color(0xFF1769C2), fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(workContext.branchName ?: "Administración central", color = Color(0xFF718096), style = MaterialTheme.typography.labelSmall)
                        Text(workstationTitle, color = Color(0xFF10243F), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(email, color = Color(0xFF718096), style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedButton(onClick = onLogout) { Text("Salir") }
                }
            }
            Surface(color = Color(0xFF10243F), modifier = Modifier.fillMaxWidth()) {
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
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 5.dp)
                    )
                }
            }
            Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 18.dp)) {
                Text("Accesos de trabajo", color = Color(0xFF25354D), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (workstationModules.isEmpty()) {
                    Text(
                        if (workContext.isAdministrator)
                            "La supervisión consolidada y la administración de sucursales, empleados, puestos y dispositivos se realizan desde la Administración Web."
                        else
                            "La cuenta no tiene un puesto operativo habilitado. Contactá a Administración.",
                        color = Color(0xFF718096),
                        modifier = Modifier.padding(top = 12.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 10.dp)) {
                        items(workstationModules) { module ->
                            Surface(color = Color.White, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp) {
                                Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(module.title, color = Color(0xFF10243F), fontWeight = FontWeight.SemiBold)
                                        Text(module.description, color = Color(0xFF718096), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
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

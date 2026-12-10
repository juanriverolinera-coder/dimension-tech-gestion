package ar.com.dimensiontech.gestion.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.com.dimensiontech.gestion.data.repository.AuthRepository
import ar.com.dimensiontech.gestion.data.remote.WorkContextResponse
import ar.com.dimensiontech.gestion.domain.PasswordPolicy
import ar.com.dimensiontech.gestion.domain.accessErrorMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data object Loading : AuthUiState
    data object SignedOut : AuthUiState
    data class Error(val message: String) : AuthUiState
    data class MustChangePassword(val email: String, val error: String? = null) : AuthUiState
    data class SignedIn(
        val email: String,
        val permissions: List<String>,
        val workContext: WorkContextResponse
    ) : AuthUiState
}

class AuthViewModel(private val repository: AuthRepository) : ViewModel() {
    private val mutableState = MutableStateFlow<AuthUiState>(AuthUiState.SignedOut)
    val state: StateFlow<AuthUiState> = mutableState.asStateFlow()

    init {
        restoreSession()
    }

    suspend fun isTerminalRecognized(): Boolean = try {
        repository.isTerminalRecognized()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        false
    }

    fun login(email: String, password: String, pairingCode: String? = null) {
        viewModelScope.launch {
            mutableState.value = AuthUiState.Loading
            try {
                val mustChange = repository.login(email, password, pairingCode)
                if (mustChange) {
                    mutableState.value = AuthUiState.MustChangePassword(email)
                } else {
                    val permissions = repository.permissions()
                    val workContext = repository.workContext()
                    mutableState.value = AuthUiState.SignedIn(email, permissions, workContext)
                }
            } catch (error: Exception) {
                repository.clearSession()
                mutableState.value = AuthUiState.Error(accessErrorMessage(error, "No se pudo iniciar sesión."))
            }
        }
    }

    fun changePassword(email: String, current: String, next: String) {
        if (!PasswordPolicy.isValid(next)) {
            mutableState.value = AuthUiState.MustChangePassword(
                email,
                "La nueva contraseña debe tener 12 caracteres, mayúscula, minúscula y número."
            )
            return
        }
        viewModelScope.launch {
            mutableState.value = AuthUiState.Loading
            try {
                repository.changePassword(current, next)
                val (permissions, workContext) = try {
                    repository.permissions() to repository.workContext()
                } catch (_: Exception) {
                    repository.clearSession()
                    mutableState.value = AuthUiState.Error(
                        "La contraseña se actualizó. Iniciá sesión con la nueva contraseña."
                    )
                    return@launch
                }
                mutableState.value = AuthUiState.SignedIn(email, permissions, workContext)
            } catch (error: Exception) {
                mutableState.value = AuthUiState.MustChangePassword(
                    email,
                    accessErrorMessage(error, "No se pudo actualizar la contraseña.")
                )
            }
        }
    }

    fun logout() {
        viewModelScope.launch {
            try {
                repository.logout()
            } catch (_: Exception) {
                repository.clearSession()
            } finally {
                mutableState.value = AuthUiState.SignedOut
            }
        }
    }

    private fun restoreSession() {
        if (!repository.hasSession()) return
        viewModelScope.launch {
            mutableState.value = AuthUiState.Loading
            try {
                val permissions = repository.permissions()
                val workContext = repository.workContext()
                mutableState.value = AuthUiState.SignedIn("Sesión activa", permissions, workContext)
            } catch (_: Exception) {
                repository.clearSession()
                mutableState.value = AuthUiState.SignedOut
            }
        }
    }
}

package com.memoria.mobile.ui.auth

import kotlinx.coroutines.flow.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.memoria.mobile.data.ApiResult
import com.memoria.mobile.data.MemoriaRepository
import com.memoria.mobile.util.BrazilianPhone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AuthUiState(
    val loading: Boolean = false,
    val error: String? = null,
    /** Backend address, editable right here — see [AuthViewModel.saveBaseUrl]. */
    val baseUrl: String = "",
    val checking: Boolean = false,
    val serverMessage: String? = null,
    val serverOk: Boolean? = null,
    /** CPF + password + name restored from the encrypted store, once read. */
    val savedCpf: String = "",
    val savedPassword: String = "",
    val savedName: String = "",
    val credentialsRestored: Boolean = false,
    val rememberMe: Boolean = true,
    /**
     * Cadastro em dois toques: o primeiro pede o código do WhatsApp e guarda aqui o
     * `id` da confirmação; o segundo manda o código e cria a conta.
     */
    val verificationId: String? = null,
    /** CPF, e-mail, telefone e nascimento usados no pedido do código. */
    val verificationFor: String = "",
    /** "(45) 99123-4567", para a tela dizer para onde o código foi. */
    val codeSentTo: String = "",
) {
    val waitingCode: Boolean get() = verificationId != null

    val hasSavedCredentials: Boolean
        get() = savedCpf.isNotBlank() && savedPassword.isNotBlank()
}

class AuthViewModel(private val repo: MemoriaRepository) : ViewModel() {

    private val _state = MutableStateFlow(AuthUiState(baseUrl = repo.currentBaseUrl()))
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun serverBaseUrl(): String = repo.currentBaseUrl()

    /**
     * Reads the remembered credentials so the login form can start filled in.
     * [AuthUiState.credentialsRestored] flips exactly once, which is what the
     * screen keys its one-shot prefill on — without it a recomposition would
     * overwrite whatever the user had started typing.
     */
    fun restoreCredentials() {
        viewModelScope.launch {
            val remember = repo.credentials.rememberEnabled()
            val saved = if (remember) repo.credentials.load() else null
            _state.update { it.copy(
                savedCpf = saved?.cpf.orEmpty(),
                savedPassword = saved?.password.orEmpty(),
                savedName = saved?.name.orEmpty(),
                credentialsRestored = true,
                rememberMe = remember,
            ) }
        }
    }

    fun setRememberMe(enabled: Boolean) {
        _state.update { it.copy(rememberMe = enabled) }
        // Turning it off wipes what is already stored, so the switch is also the
        // "forget my password" control on this screen.
        viewModelScope.launch { repo.credentials.setRememberEnabled(enabled) }
    }

    /** 1-click login for elderly users using Keystore-saved credentials. */
    fun loginWithSaved(onSuccess: () -> Unit) {
        val cpf = _state.value.savedCpf
        val password = _state.value.savedPassword
        if (cpf.isBlank() || password.isBlank()) {
            _state.update { it.copy(error = "Nenhuma senha salva encontrada. Digite sua senha.") }
            return
        }
        login(cpf, password, onSuccess)
    }

    fun login(cpf: String, password: String, onSuccess: () -> Unit) {
        val cleanCpf = cpf.filter { it.isDigit() }
        val savedCpfClean = _state.value.savedCpf.filter { it.isDigit() }
        // If password was empty but we have saved credentials for this CPF, auto-fill it!
        val effectivePassword = if (password.isBlank() && cleanCpf.isNotBlank() && cleanCpf == savedCpfClean) {
            _state.value.savedPassword
        } else {
            password
        }
        if (!validate(cpf, effectivePassword)) return
        _state.update { it.copy(loading = true, error = null, serverMessage = null) }
        viewModelScope.launch {
            when (val r = repo.login(cpf, effectivePassword)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(loading = false, error = null) }
                    onSuccess()
                }
                is ApiResult.Err ->
                    _state.update { it.copy(loading = false, error = r.message) }
            }
        }
    }

    fun register(
        cpf: String,
        name: String,
        password: String,
        confirmPassword: String,
        email: String,
        phone: String,
        lgpdConsent: Boolean,
        onSuccess: () -> Unit,
        susCard: String = "",
        gender: String = "not_informed",
        /** The 8 digits of the "DD/MM/AAAA" field. */
        birthDate: String = "",
        /** Os 6 números do WhatsApp; vazio no primeiro toque, que pede o código. */
        phoneCode: String = "",
    ) {
        val birthIso = RegistrationValidation.birthDigitsToIso(birthDate)
        val birthError = RegistrationValidation.birthDateError(birthIso)
        val mobile = BrazilianPhone.local(phone)?.takeIf { it.length == 11 }
        when {
            name.isBlank() -> {
                _state.update { it.copy(error = "Preencha todos os campos obrigatórios.") }
                return
            }
            name.trim().length < 3 -> {
                _state.update { it.copy(error = "O nome deve ter pelo menos 3 caracteres.") }
                return
            }
            !lgpdConsent -> {
                _state.update { it.copy(
                    error = "É necessário aceitar a Política de Privacidade e autorizar o tratamento dos dados.",
                ) }
                return
            }
            !validate(cpf, password, minPassword = REGISTER_MIN_PASSWORD) -> return
            birthError != null -> {
                _state.update { it.copy(error = birthError) }
                return
            }
            confirmPassword.isEmpty() -> {
                _state.update { it.copy(error = "Digite a senha novamente para confirmar.") }
                return
            }
            password != confirmPassword -> {
                _state.update { it.copy(error = "As duas senhas não são iguais.") }
                return
            }
            !RegistrationValidation.isEmail(email) -> {
                _state.update { it.copy(error = "Informe um e-mail válido. O e-mail é obrigatório.") }
                return
            }
            mobile == null -> {
                _state.update { it.copy(
                    error = BrazilianPhone.error(phone, "Celular")
                        ?: "O código do cadastro vai pelo WhatsApp: informe um celular com DDD + 9 + número.",
                ) }
                return
            }
        }
        val birth = birthIso ?: return
        val identity = listOf(cpf.filter { it.isDigit() }, email.trim().lowercase(), mobile, birth).joinToString("|")
        val current = _state.value
        val verificationId = current.verificationId
        if (verificationId == null || current.verificationFor != identity) {
            requestCode(cpf, email, mobile, birth, lgpdConsent, identity)
            return
        }
        val code = phoneCode.filter { it.isDigit() }
        if (code.length != 6) {
            _state.update { it.copy(error = "Digite o código de 6 números que chegou no WhatsApp.") }
            return
        }
        _state.update { it.copy(loading = true, error = null, serverMessage = null) }
        viewModelScope.launch {
            when (val r = repo.register(
                cpf, name, password, email, mobile, lgpdConsent, susCard, gender, birth, verificationId, code,
            )) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(loading = false, error = null, verificationId = null, verificationFor = "") }
                    onSuccess()
                }
                is ApiResult.Err -> _state.update {
                    // Código vencido, bloqueado ou dados trocados: o próximo toque pede outro.
                    val expired = r.message.contains("novo código", ignoreCase = true)
                    it.copy(
                        loading = false,
                        error = r.message,
                        verificationId = if (expired) null else it.verificationId,
                        verificationFor = if (expired) "" else it.verificationFor,
                    )
                }
            }
        }
    }

    private fun requestCode(cpf: String, email: String, mobile: String, birthIso: String, consent: Boolean, identity: String) {
        _state.update { it.copy(loading = true, error = null, serverMessage = null) }
        viewModelScope.launch {
            when (val r = repo.requestRegistrationCode(cpf, email, mobile, birthIso, consent)) {
                is ApiResult.Ok -> _state.update { it.copy(
                    loading = false,
                    verificationId = r.value,
                    verificationFor = identity,
                    codeSentTo = BrazilianPhone.format(mobile),
                ) }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
            }
        }
    }

    /** "Pedir um novo código" ou dados mudados: o próximo toque em Cadastrar pede outro código. */
    fun resetVerification() {
        if (_state.value.verificationId == null) return
        _state.update { it.copy(verificationId = null, verificationFor = "", codeSentTo = "") }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    // ---- Server address (reachable before login, on purpose) ----

    fun onBaseUrl(value: String) {
        _state.update { it.copy(baseUrl = value, serverOk = null, serverMessage = null) }
    }

    fun saveBaseUrl() {
        val url = _state.value.baseUrl.trim()
        if (url.isBlank()) {
            _state.update { it.copy(
                serverMessage = "Informe o endereço do servidor.",
                serverOk = false,
            ) }
            return
        }
        viewModelScope.launch {
            repo.setBaseUrl(url)
            _state.update { it.copy(
                baseUrl = repo.currentBaseUrl(),
                serverMessage = "Servidor salvo.",
                serverOk = null,
                error = null,
            ) }
        }
    }

    /** Escape hatch for a saved address that turned out to be wrong. */
    fun restoreDefaultBaseUrl() {
        viewModelScope.launch {
            repo.resetBaseUrlToDefault()
            _state.update { it.copy(
                baseUrl = repo.currentBaseUrl(),
                serverMessage = "Endereço padrão restaurado.",
                serverOk = null,
                error = null,
            ) }
        }
    }

    fun testConnection() {
        _state.update { it.copy(checking = true, serverOk = null, serverMessage = null) }
        viewModelScope.launch {
            when (val r = repo.checkServer()) {
                is ApiResult.Ok -> _state.update { it.copy(
                    checking = false,
                    serverOk = true,
                    serverMessage = "Servidor acessível.",
                ) }
                is ApiResult.Err -> _state.update { it.copy(
                    checking = false,
                    serverOk = false,
                    serverMessage = r.message,
                ) }
            }
        }
    }

    /**
     * [minPassword] differs by flow on purpose: the server demands 8 characters
     * to REGISTER, but login only requires a non-empty password. Validating
     * login against 8 would lock out anyone whose account predates that rule.
     */
    private fun validate(cpf: String, password: String, minPassword: Int = 1): Boolean {
        val digits = cpf.filter { it.isDigit() }
        if (digits.length != 11) {
            _state.update { it.copy(error = "CPF deve conter 11 dígitos.") }
            return false
        }
        if (password.length < minPassword) {
            _state.update { it.copy(
                error = if (minPassword > 1) {
                    "A senha deve ter pelo menos $minPassword caracteres."
                } else {
                    "Informe a sua senha."
                },
            ) }
            return false
        }
        return true
    }

    companion object {
        /** Mirrors the backend rule (`min: 8` on POST /api/auth/register). */
        const val REGISTER_MIN_PASSWORD = 8
    }
}

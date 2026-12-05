package com.memoria.mobile.ui.chart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.memoria.mobile.data.ApiResult
import com.memoria.mobile.data.MemoriaRepository
import com.memoria.mobile.data.remote.ChartAccessEntry
import com.memoria.mobile.data.remote.ChartCode
import com.memoria.mobile.data.remote.ChartProfessional
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

data class ChartAccessUiState(
    val loading: Boolean = true,
    val generating: Boolean = false,
    val consent: Boolean = false,
    val code: ChartCode? = null,
    val portalUrl: String = "",
    val professionals: List<ChartProfessional> = emptyList(),
    val recent: List<ChartAccessEntry> = emptyList(),
    val message: String? = null,
    val error: String? = null,
)

class ChartAccessViewModel(private val repo: MemoriaRepository) : ViewModel() {

    private val _state = MutableStateFlow(ChartAccessUiState(portalUrl = chartPortalUrl(repo.currentBaseUrl())))
    val state: StateFlow<ChartAccessUiState> = _state.asStateFlow()

    fun load() {
        viewModelScope.launch {
            when (val r = repo.chartAccess()) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(
                        loading = false,
                        professionals = r.value.professionals,
                        recent = r.value.recent,
                    ) }
                    shareOrStop()
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
            }
        }
    }

    fun onConsent(value: Boolean) { _state.update { it.copy(consent = value) } }
    fun consumeMessage() { _state.update { it.copy(message = null) } }
    fun clearError() { _state.update { it.copy(error = null) } }

    /** Sem a autorização marcada, nada é pedido ao servidor. */
    fun generate() {
        val s = _state.value
        if (!s.consent || s.generating) return
        _state.update { it.copy(generating = true) }
        viewModelScope.launch {
            when (val r = repo.newChartCode()) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(generating = false, code = r.value) }
                    shareOrStop()
                }
                is ApiResult.Err -> _state.update { it.copy(generating = false, error = r.message) }
            }
        }
    }

    /** Com alguém autorizado (ou um código à espera), os dados do celular sobem; senão, param. */
    private suspend fun shareOrStop() {
        val s = _state.value
        repo.setChartSharing(s.professionals.isNotEmpty() || s.code != null)
        repo.syncChartDataIfSharing()
    }

    fun revoke(professional: ChartProfessional) {
        viewModelScope.launch {
            when (val r = repo.revokeChartAccess(professional.id)) {
                is ApiResult.Ok -> {
                    _state.update { it.copy(
                        professionals = it.professionals.filterNot { item -> item.id == professional.id },
                        message = "✅ Acesso encerrado.",
                    ) }
                    shareOrStop()
                }
                is ApiResult.Err -> _state.update { it.copy(error = r.message) }
            }
        }
    }
}

private fun zoned(iso: String?, pattern: String): String = runCatching {
    Instant.parse(iso).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern))
}.getOrDefault("—")

internal fun chartDateTime(iso: String?): String = zoned(iso, "dd/MM/yyyy HH:mm")

internal fun chartTime(iso: String?): String = zoned(iso, "HH:mm")

/** O site do profissional vive na mesma origem do servidor. */
internal fun chartPortalUrl(baseUrl: String): String = baseUrl.trimEnd('/') + "/prontuario/"

internal fun chartCouncilLabel(professional: ChartProfessional): String {
    val (role, council) = when (professional.profession) {
        "medico" -> "Médico(a)" to "CRM"
        "enfermeiro" -> "Enfermeiro(a)" to "COREN"
        else -> return "Profissional de saúde"
    }
    return "$role · $council-${professional.councilState.orEmpty()} ${professional.councilNumber.orEmpty()}"
}

internal fun chartActionLabel(action: String): String = when (action) {
    "link" -> "recebeu o acesso"
    "prescription" -> "abriu uma receita"
    else -> "consultou o prontuário"
}

package com.memoria.mobile.ui.replenishment

import kotlinx.coroutines.flow.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.memoria.mobile.data.ApiResult
import com.memoria.mobile.data.MemoriaRepository
import com.memoria.mobile.data.local.MedicationExtras
import com.memoria.mobile.data.local.MedicationLook
import com.memoria.mobile.data.remote.Medication
import com.memoria.mobile.ui.common.Schedule
import com.memoria.mobile.ui.meds.treatmentEndDate
import com.memoria.mobile.util.BrazilianPhone
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.min

enum class Urgency(val label: String) {
    HIGH("Alta"),
    MEDIUM("Média"),
    LOW("Baixa"),
    NONE("Encerrado"),
}

/**
 * Forecast for one medication, mirroring `loadReplenishmentPage()` in `app.js`:
 * stock ÷ estimated daily consumption gives the days of coverage (capped by the
 * remaining treatment days), and the suggested purchase date is three days
 * before the stock runs out.
 */
data class ReplenishmentItem(
    val medication: Medication,
    val look: MedicationLook?,
    val stock: Int,
    val dailyDoses: Double,
    val daysRemaining: Double,
    val continuousUse: Boolean,
    val treatmentEnd: LocalDate?,
    val stockEndDate: LocalDate,
    val purchaseDate: LocalDate,
    val urgency: Urgency,
    /** Farmácia do medicamento: o fornecedor (Premium) ou a farmácia anotada no cadastro. */
    val pharmacyName: String = "",
    /** WhatsApp do fornecedor; vazio quando não há (aí o usuário escolhe o contato). */
    val pharmacyPhone: String = "",
) {
    /** O pedido à farmácia só faz sentido enquanto o remédio ainda é usado. */
    val canAskPharmacy: Boolean get() = urgency != Urgency.NONE

    /** `urgencyText`. */
    val purchaseText: String
        get() = when {
            urgency == Urgency.NONE -> "Tratamento encerrado"
            stock <= 0 || purchaseDate == LocalDate.now() -> "Comprar hoje"
            else -> "Comprar até ${com.memoria.mobile.ui.meds.formatDateBr(purchaseDate)}"
        }
}

data class ReplenishmentUiState(
    val loading: Boolean = true,
    val error: String? = null,
    val items: List<ReplenishmentItem> = emptyList(),
    val patientName: String = "",
    val patientPhone: String = "",
)

/**
 * Texto do pedido à farmácia, como foi pedido: o remédio "tal" do usuário
 * "fulano" com número tal está prestes a acabar, favor entrar em contato para reposição.
 */
fun pharmacyMessage(item: ReplenishmentItem, patientName: String, patientPhone: String): String {
    val med = listOf(item.medication.name.trim(), item.medication.dosage.trim())
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .ifEmpty { "Medicamento" }
    val who = patientName.trim().ifEmpty { "paciente" }
    val phone = BrazilianPhone.local(patientPhone)
        ?.let { ", com número ${BrazilianPhone.format(it)}," }
        .orEmpty()
    val greeting = item.pharmacyName.trim().takeIf { it.isNotEmpty() }?.let { "Olá, $it!\n\n" }.orEmpty()
    return greeting +
        "O remédio \"$med\" do usuário \"$who\"$phone está prestes a acabar. " +
        "Favor entrar em contato para reposição.\n\n" +
        "(Enviado pelo app MemorIA)"
}

class ReplenishmentViewModel(private val repo: MemoriaRepository) : ViewModel() {

    private val _state = MutableStateFlow(ReplenishmentUiState())
    val state: StateFlow<ReplenishmentUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            when (val r = repo.medications()) {
                is ApiResult.Ok -> {
                    val extras = repo.local.medicationExtras().associateBy { it.medicationId }
                    val looks = repo.local.medicationLooks().associateBy { it.medicationId }
                    // Nome e telefone vão no pedido à farmácia; sem eles a tela funciona igual.
                    val user = (repo.me() as? ApiResult.Ok)?.value
                    _state.value = ReplenishmentUiState(
                        loading = false,
                        patientName = user?.name.orEmpty(),
                        patientPhone = user?.phone.orEmpty(),
                        items = r.value.filter { it.active }
                            .map { m -> forecast(m, m.id?.let { extras[it] }, m.id?.let { looks[it] }) }
                            // The web lists continuous-use medications first (stable sort).
                            .sortedByDescending { it.continuousUse },
                    )
                }
                is ApiResult.Err -> _state.update { it.copy(loading = false, error = r.message) }
            }
        }
    }

    private fun forecast(med: Medication, extras: MedicationExtras?, look: MedicationLook?): ReplenishmentItem {
        val today = LocalDate.now()
        val stock = med.stock.coerceAtLeast(0)
        val daily = Schedule.estimatedDailyDoses(med)
        val daysRemaining = if (daily > 0) stock / daily else 0.0
        val continuous = extras?.continuousUse == true
        val treatmentEnd = if (continuous) null else treatmentEndDate(med, extras?.treatmentDurationDays)
        val remainingTreatmentDays = treatmentEnd?.let {
            (ChronoUnit.DAYS.between(today, it) + 1).coerceAtLeast(0)
        }
        val treatmentEnded = !continuous && remainingTreatmentDays == 0L
        val effective = remainingTreatmentDays?.let { min(daysRemaining, it.toDouble()) } ?: daysRemaining

        // Coverage is whole days already paid for: the last dose is taken on the
        // day the stock ends, so the ceiling is reduced by one.
        val coverageDays = if (daily > 0) (ceil(effective).toLong() - 1).coerceAtLeast(0) else 0L
        val stockEnd = today.plusDays(coverageDays)
        val purchase = stockEnd.minusDays(3).let { if (it.isBefore(today)) today else it }

        val urgency = when {
            treatmentEnded -> Urgency.NONE
            stock <= 0 || effective <= 3 -> Urgency.HIGH
            effective <= 7 -> Urgency.MEDIUM
            else -> Urgency.LOW
        }

        return ReplenishmentItem(
            medication = med,
            look = look,
            stock = stock,
            dailyDoses = daily,
            daysRemaining = effective,
            continuousUse = continuous,
            treatmentEnd = treatmentEnd,
            stockEndDate = stockEnd,
            purchaseDate = purchase,
            urgency = urgency,
            pharmacyName = med.supplier?.name?.trim()?.takeIf { it.isNotEmpty() }
                ?: extras?.dispensingPharmacy?.trim().orEmpty(),
            pharmacyPhone = med.supplier?.phone?.trim().orEmpty(),
        )
    }
}

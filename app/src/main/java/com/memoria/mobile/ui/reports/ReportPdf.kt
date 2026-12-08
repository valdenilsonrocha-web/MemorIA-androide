package com.memoria.mobile.ui.reports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.memoria.mobile.BuildConfig
import com.memoria.mobile.R
import com.memoria.mobile.data.local.CareContact
import com.memoria.mobile.data.local.EmergencyContactRecord
import com.memoria.mobile.data.local.MedicalConsultation
import com.memoria.mobile.data.local.MedicationExtras
import com.memoria.mobile.data.local.MedicationLook
import com.memoria.mobile.data.local.SafetyRecord
import com.memoria.mobile.data.local.VitalSignsRecord
import com.memoria.mobile.data.local.WellbeingRecord
import com.memoria.mobile.data.remote.Medication
import com.memoria.mobile.ui.common.Schedule
import com.memoria.mobile.ui.doctors.careContactTypeLabel
import com.memoria.mobile.ui.health.bloodPressureStatus
import com.memoria.mobile.ui.health.bmiStatus
import com.memoria.mobile.ui.health.glucoseStatus
import com.memoria.mobile.ui.health.hba1cStatus
import com.memoria.mobile.ui.health.heartRateStatus
import com.memoria.mobile.ui.health.instantOf
import com.memoria.mobile.ui.health.jsNumber
import com.memoria.mobile.ui.health.spo2Status
import com.memoria.mobile.ui.health.temperatureStatus
import com.memoria.mobile.ui.meds.frequencyLabel
import com.memoria.mobile.ui.meds.medFormDef
import com.memoria.mobile.ui.meds.medicationFormImage
import com.memoria.mobile.ui.meds.normalizeMedicationForm
import com.memoria.mobile.ui.meds.treatmentEndDate
import com.memoria.mobile.util.BrazilianPhone
import java.io.File
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * O que o relatório usa e só existe no celular (Saúde, Bem-estar, contatos...).
 * Nada disso vai para o servidor: o PDF é montado aqui e sai pelo app de e-mail.
 */
data class ReportLocalData(
    val extras: Map<String, MedicationExtras> = emptyMap(),
    val wellbeing: List<WellbeingRecord> = emptyList(),
    val safety: List<SafetyRecord> = emptyList(),
    val careContacts: List<CareContact> = emptyList(),
    val consultations: List<MedicalConsultation> = emptyList(),
    val emergencyContacts: List<EmergencyContactRecord> = emptyList(),
    val age: String? = null,
    val weight: String? = null,
    val height: String? = null,
    val gender: String? = null,
)

private const val PAGE_W = 595
private const val PAGE_H = 842
private const val LEFT = 40f
private const val RIGHT = 555f
private const val TOP = 40f
private const val BOTTOM = 790f

private const val BLUE = 0xFF0060F8.toInt()
private const val NAVY = 0xFF0B3D91.toInt()
private const val INK = 0xFF1F2937.toInt()
private const val MUTED = 0xFF6B7280.toInt()
private const val LINE = 0xFFE5E7EB.toInt()
private const val ZEBRA = 0xFFF5F8FD.toInt()
private const val BAND = 0xFFE8F0FE.toInt()
private const val GOOD = 0xFF16A34A.toInt()
private const val WARN = 0xFFD97706.toInt()
private const val BAD = 0xFFDC2626.toInt()
private const val EMPTY = 0xFFD1D5DB.toInt()

private val DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
private val DAY_MONTH = DateTimeFormatter.ofPattern("dd/MM")
private val GENERATED = DateTimeFormatter.ofPattern("dd/MM/yyyy 'às' HH:mm")

private val ACTIVITY_LABELS = mapOf(
    "caminhada" to "Caminhada", "corrida" to "Corrida", "ciclismo" to "Ciclismo",
    "natacao" to "Natação", "musculacao" to "Musculação", "yoga" to "Yoga / Pilates",
    "danca" to "Dança", "outro" to "Outro", "nenhuma" to "Nenhuma",
)
private val SLEEP_LABELS = mapOf(1 to "Muito ruim", 2 to "Ruim", 3 to "Regular", 4 to "Boa", 5 to "Excelente")
private val MOOD_LABELS = mapOf(1 to "Muito mal", 2 to "Mal", 3 to "Normal", 4 to "Bem", 5 to "Ótimo")
private val CARE_LEVEL_LABELS = mapOf(
    1 to "Nível 1 — Independente",
    2 to "Nível 2 — Precisa de acompanhamento",
    3 to "Nível 3 — Precisa de atenção especial",
    4 to "Nível 4 — Precisa de cuidado intensivo",
)
private val WEEKDAYS = listOf("Dom", "Seg", "Ter", "Qua", "Qui", "Sex", "Sáb")

/** O relatório completo em PDF (A4): cabeçalho com o logo e tudo o que o app sabe. */
object ReportPdf {

    fun write(context: Context, state: ReportsUiState, local: ReportLocalData, out: File) {
        out.parentFile?.mkdirs()
        out.outputStream().use { write(context, state, local, it) }
    }

    fun write(context: Context, state: ReportsUiState, local: ReportLocalData, out: OutputStream) {
        val doc = PdfDocument()
        try {
            val now = ZonedDateTime.now()
            val name = state.user?.name?.trim().orEmpty()
            val pages = Pages(context, doc, now, if (name.isBlank()) "Relatório MemorIA" else "Relatório MemorIA — $name")
            ReportContent(context, pages, state, local, now).draw()
            pages.finish()
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }

    fun fileName(state: ReportsUiState, now: LocalDate = LocalDate.now()): String {
        val first = state.user?.name?.trim()?.split(" ")?.firstOrNull().orEmpty()
            .let { java.text.Normalizer.normalize(it, java.text.Normalizer.Form.NFD) }
            .replace(Regex("[^A-Za-z0-9]"), "")
            .lowercase()
        return listOf("relatorio-memoria", first, now.toString()).filter { it.isNotBlank() }.joinToString("-") + ".pdf"
    }
}

// ---------------------------------------------------------------- páginas

private fun textPaint(size: Float, color: Int = INK, bold: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
    textSize = size
    this.color = color
    typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) else Typeface.SANS_SERIF
}

private fun layout(
    text: CharSequence,
    paint: TextPaint,
    width: Float,
    align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
): StaticLayout = StaticLayout.Builder.obtain(text, 0, text.length, paint, max(1, width.toInt()))
    .setAlignment(align)
    .setLineSpacing(0f, 1.08f)
    .setIncludePad(false)
    .build()

private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }

private fun stroke(color: Int, width: Float = 0.8f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.color = color; style = Paint.Style.STROKE; strokeWidth = width
}

/** Abre página nova quando o conteúdo não cabe; rodapé com número em toda página. */
private class Pages(
    private val context: Context,
    private val doc: PdfDocument,
    private val now: ZonedDateTime,
    private val runningTitle: String,
) {
    private var page: PdfDocument.Page? = null
    lateinit var canvas: Canvas
    var y = TOP
    var number = 0
    val width = RIGHT - LEFT

    private val small = textPaint(7.5f, MUTED)

    fun newPage() {
        closePage()
        number++
        val p = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, number).create())
        page = p
        canvas = p.canvas
        y = TOP
        if (number > 1) {
            canvas.drawText(runningTitle, LEFT, TOP - 12f, small)
            canvas.drawLine(LEFT, TOP - 6f, RIGHT, TOP - 6f, stroke(LINE))
            y = TOP + 4f
        }
    }

    fun ensure(height: Float) {
        if (page == null || y + height > BOTTOM) newPage()
    }

    private fun closePage() {
        val p = page ?: return
        val footerY = PAGE_H - 30f
        canvas.drawLine(LEFT, footerY - 10f, RIGHT, footerY - 10f, stroke(LINE))
        canvas.drawText(
            "MemorIA · gerado em ${now.format(GENERATED)} · dados registrados pelo próprio usuário",
            LEFT, footerY, small,
        )
        val label = "Página $number"
        canvas.drawText(label, RIGHT - small.measureText(label), footerY, small)
        doc.finishPage(p)
        page = null
    }

    fun finish() = closePage()

    // ---- blocos ----

    fun paragraph(text: CharSequence, paint: TextPaint, indent: Float = 0f, after: Float = 4f) {
        val l = layout(text, paint, width - indent)
        ensure(l.height.toFloat())
        drawLayout(l, LEFT + indent, y)
        y += l.height + after
    }

    fun drawLayout(l: StaticLayout, x: Float, top: Float) {
        canvas.save()
        canvas.translate(x, top)
        l.draw(canvas)
        canvas.restore()
    }

    fun section(title: String, subtitle: String? = null) {
        ensure(80f)
        y += 8f
        val h = 24f
        canvas.drawRoundRect(RectF(LEFT, y, RIGHT, y + h), 5f, 5f, fill(BAND))
        canvas.drawRoundRect(RectF(LEFT, y, LEFT + 4f, y + h), 2f, 2f, fill(BLUE))
        canvas.drawText(title, LEFT + 12f, y + 16.5f, textPaint(12.5f, NAVY, bold = true))
        y += h + 6f
        subtitle?.let { paragraph(it, textPaint(8.5f, MUTED), after = 6f) }
    }

    fun subheading(text: String) {
        ensure(40f)
        y += 2f
        paragraph(text, textPaint(10f, NAVY, bold = true), after = 3f)
    }

    /** Pares rótulo/valor em colunas, como uma ficha. */
    fun keyValues(pairs: List<Pair<String, String>>, columns: Int = 2) {
        val gap = 14f
        val colW = (width - gap * (columns - 1)) / columns
        val label = textPaint(7.5f, MUTED)
        val value = textPaint(9.5f, INK, bold = true)
        pairs.filter { it.second.isNotBlank() }.chunked(columns).forEach { row ->
            val cells = row.map { (k, v) -> layout(k.uppercase(Locale("pt", "BR")), label, colW) to layout(v, value, colW) }
            val h = cells.maxOf { (k, v) -> k.height + 2f + v.height }
            ensure(h + 8f)
            cells.forEachIndexed { i, (k, v) ->
                val x = LEFT + i * (colW + gap)
                drawLayout(k, x, y)
                drawLayout(v, x, y + k.height + 2f)
            }
            y += h + 8f
        }
    }

    /** Caixas com um número grande e o rótulo embaixo. */
    fun tiles(items: List<Triple<String, String, Int>>, perRow: Int = 3) {
        val gap = 10f
        val w = (width - gap * (perRow - 1)) / perRow
        val h = 54f
        items.chunked(perRow).forEach { row ->
            ensure(h + gap)
            row.forEachIndexed { i, (value, label, color) ->
                val x = LEFT + i * (w + gap)
                val r = RectF(x, y, x + w, y + h)
                canvas.drawRoundRect(r, 8f, 8f, fill(0xFFFFFFFF.toInt()))
                canvas.drawRoundRect(r, 8f, 8f, stroke(LINE, 1f))
                canvas.drawRoundRect(RectF(x, y, x + w, y + 4f), 2f, 2f, fill(color))
                val vp = textPaint(18f, color, bold = true)
                canvas.drawText(value, x + (w - vp.measureText(value)) / 2f, y + 29f, vp)
                val l = layout(label, textPaint(8f, MUTED), w - 8f, Layout.Alignment.ALIGN_CENTER)
                drawLayout(l, x + 4f, y + 35f)
            }
            y += h + gap
        }
    }

    /**
     * Tabela com cabeçalho azul que se repete quando a tabela passa de página.
     * [cellColor] pinta o texto de uma célula (ex.: "Perdida" em vermelho).
     */
    fun table(
        headers: List<String>,
        weights: List<Float>,
        rows: List<List<String>>,
        cellColor: (row: List<String>, col: Int) -> Int? = { _, _ -> null },
    ) {
        if (rows.isEmpty()) return
        val total = weights.sum()
        val widths = weights.map { it / total * width }
        val pad = 4f
        val headPaint = textPaint(8f, 0xFFFFFFFF.toInt(), bold = true)
        val cellPaint = textPaint(8.2f, INK)

        fun cells(values: List<String>, paintFor: (Int) -> TextPaint): List<StaticLayout> =
            values.mapIndexed { i, v -> layout(v, paintFor(i), widths[i] - pad * 2) }

        val headLayouts = cells(headers) { headPaint }
        val headH = headLayouts.maxOf { it.height } + pad * 2

        fun drawHeader() {
            canvas.drawRect(LEFT, y, RIGHT, y + headH, fill(BLUE))
            var x = LEFT
            headLayouts.forEachIndexed { i, l -> drawLayout(l, x + pad, y + pad); x += widths[i] }
            y += headH
        }

        val first = cells(rows.first()) { cellPaint }
        ensure(headH + first.maxOf { it.height } + pad * 2)
        drawHeader()
        rows.forEachIndexed { index, row ->
            val layouts = cells(row) { col ->
                cellColor(row, col)?.let { c -> textPaint(8.2f, c, bold = true) } ?: cellPaint
            }
            val h = layouts.maxOf { it.height } + pad * 2
            if (y + h > BOTTOM) {
                newPage()
                drawHeader()
            }
            if (index % 2 == 1) canvas.drawRect(LEFT, y, RIGHT, y + h, fill(ZEBRA))
            var x = LEFT
            layouts.forEachIndexed { i, l -> drawLayout(l, x + pad, y + pad); x += widths[i] }
            canvas.drawLine(LEFT, y + h, RIGHT, y + h, stroke(LINE, 0.5f))
            y += h
        }
        y += 8f
    }

    fun bitmap(res: Int, sample: Int = 1): Bitmap? = runCatching {
        BitmapFactory.decodeResource(context.resources, res, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()
}

// ---------------------------------------------------------------- conteúdo

private class ReportContent(
    private val context: Context,
    private val p: Pages,
    private val s: ReportsUiState,
    private val local: ReportLocalData,
    private val now: ZonedDateTime,
) {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today: LocalDate = now.toLocalDate()
    private val since30: LocalDate = today.minusDays(29)
    private val body = textPaint(9f, INK)
    private val muted = textPaint(8.5f, MUTED)
    private val icons = mutableMapOf<Int, Bitmap?>()

    fun draw() {
        header()
        patient()
        summary()
        medications()
        adherence()
        doseHistory()
        vitals()
        bodySection()
        wellbeing()
        activity()
        consultations()
        careNetwork()
        closing()
    }

    // ---- cabeçalho ----

    private fun header() {
        p.newPage()
        val c = p.canvas
        val bandH = 112f
        val band = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, PAGE_W.toFloat(), bandH, BLUE, NAVY, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, PAGE_W.toFloat(), bandH, band)

        val box = RectF(LEFT, 22f, LEFT + 68f, 90f)
        c.drawRoundRect(box, 14f, 14f, fill(0xFFFFFFFF.toInt()))
        p.bitmap(R.drawable.logo_memoria, sample = 4)?.let { logo ->
            c.drawBitmap(logo, null, RectF(box.left + 5f, box.top + 5f, box.right - 5f, box.bottom - 5f), Paint(Paint.FILTER_BITMAP_FLAG))
        }

        val x = box.right + 16f
        val white = 0xFFFFFFFF.toInt()
        val soft = 0xFFDCE8FF.toInt()
        c.drawText("MemorIA", x, 46f, textPaint(24f, white, bold = true))
        c.drawText("Relatório de Saúde, Medicamentos e Atividades", x, 64f, textPaint(11.5f, white))
        c.drawText(
            "Gerado em ${now.format(GENERATED)} · App MemorIA versão ${BuildConfig.VERSION_NAME}",
            x, 80f, textPaint(8.5f, soft),
        )
        c.drawText("Lembretes de medicamentos, saúde e bem-estar", x, 93f, textPaint(8.5f, soft))
        p.y = bandH + 16f

        p.paragraph(
            "Período: adesão com todo o histórico disponível (até 500 registros); doses, bem-estar e " +
                "atividade física dos últimos 30 dias (${since30.format(DATE)} a ${today.format(DATE)}).",
            muted, after = 2f,
        )
    }

    // ---- paciente ----

    private fun patient() {
        val u = s.user
        val safety = latestSafety()
        p.section("Dados do paciente")
        p.keyValues(
            listOf(
                "Nome" to u?.name.orEmpty(),
                "Nascimento" to birthText(u?.birthDate),
                "Sexo" to sexLabel(currentSex()),
                "Telefone" to u?.phone?.let { BrazilianPhone.format(it) }.orEmpty(),
                "E-mail" to u?.email.orEmpty(),
                "CPF" to u?.cpfMasked.orEmpty(),
                "Cidade" to listOf(u?.city.orEmpty(), u?.state.orEmpty()).filter { it.isNotBlank() }.joinToString(" / "),
                "Unidade de saúde" to u?.healthUnit.orEmpty(),
                "Nível de cuidado" to safety?.careLevel?.let { CARE_LEVEL_LABELS[it] }.orEmpty(),
                "Plano" to if (s.isPremium) "Premium" else "Gratuito",
            ),
        )
    }

    // ---- resumo ----

    private fun summary() {
        val active = s.medications.count { it.active }
        p.section("Resumo da adesão")
        p.tiles(
            listOf(
                Triple("${s.overallRate}%", "Adesão geral", rateColor(s.overallRate)),
                Triple("${s.last7Rate}%", "Adesão nos últimos 7 dias", rateColor(s.last7Rate)),
                Triple("$active", "Medicamentos ativos", BLUE),
                Triple("${s.taken}", "Doses tomadas", GOOD),
                Triple("${s.missed}", "Doses perdidas", BAD),
                Triple("${s.streak}", "Dias seguidos com tudo tomado", NAVY),
            ),
        )
    }

    // ---- medicamentos ----

    private fun medications() {
        val active = s.medications.filter { it.active }
        val inactive = s.medications.filterNot { it.active }
        val adherence = s.perMedication.associateBy { it.name }
        p.section("Medicamentos em uso", "Cada medicamento com forma, horários, estoque, tratamento, prescritor, farmácia e adesão.")
        if (active.isEmpty()) {
            p.paragraph("Nenhum medicamento ativo cadastrado.", body)
        }
        active.forEach { med -> medicationCard(med, med.id?.let { local.extras[it] }, med.id?.let { s.looks[it] }, adherence[med.name]) }
        if (inactive.isNotEmpty()) {
            p.paragraph(
                "Medicamentos inativos: " + inactive.joinToString(", ") { listOf(it.name, it.dosage).filter { t -> t.isNotBlank() }.joinToString(" ") },
                muted,
            )
        }
    }

    private fun medicationCard(med: Medication, extras: MedicationExtras?, look: MedicationLook?, adh: MedicationAdherence?) {
        val details = mutableListOf<String>()
        val form = medFormDef(look?.medicationForm).label
        details += "Forma: $form · Frequência: ${frequencyLabel(med.frequency)}" +
            (if (med.times.isNotEmpty()) " · Horários: ${med.times.joinToString(", ")}" else "")
        if (med.frequency == "weekly" && !med.weekDays.isNullOrEmpty()) {
            details += "Dias: " + med.weekDays.sorted().mapNotNull { WEEKDAYS.getOrNull(it) }.joinToString(", ")
        }
        val daily = Schedule.estimatedDailyDoses(med)
        val stock = med.stock.coerceAtLeast(0)
        val stockText = buildString {
            append("Estoque: $stock dose(s)")
            if (daily > 0) {
                append(" · Consumo: ${fmt(daily)} dose(s)/dia")
                val days = ceil(stock / daily).toLong()
                append(if (stock <= 0) " · Estoque esgotado" else " · Dura até ${today.plusDays((days - 1).coerceAtLeast(0)).format(DATE)}")
            }
        }
        details += stockText
        val continuous = extras?.continuousUse == true
        details += when {
            continuous -> "Uso contínuo"
            extras?.treatmentDurationDays != null -> {
                val end = treatmentEndDate(med, extras.treatmentDurationDays)
                "Tratamento de ${extras.treatmentDurationDays} dia(s)" + (end?.let { " · termina em ${it.format(DATE)}" }.orEmpty())
            }
            else -> "Tratamento sem duração informada"
        }
        extras?.prescribingDoctor?.takeIf { it.isNotBlank() }?.let { details += "Médico prescritor: $it" }
        val pharmacy = med.supplier?.name?.takeIf { it.isNotBlank() } ?: extras?.dispensingPharmacy.orEmpty()
        val pharmacyPhone = med.supplier?.phone?.takeIf { BrazilianPhone.isValid(it) }?.let { BrazilianPhone.format(it) }
        if (pharmacy.isNotBlank() || pharmacyPhone != null) {
            details += "Farmácia: " + listOfNotNull(pharmacy.ifBlank { null }, pharmacyPhone).joinToString(" · ")
        }
        med.instructions?.takeIf { it.isNotBlank() }?.let { details += "Instruções: $it" }

        val titleText = listOf(med.name, med.dosage).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Medicamento" }
        val iconSize = 26f
        val textX = LEFT + iconSize + 10f
        val adhText = adh?.takeIf { it.total > 0 }?.let { "Adesão ${it.rate}% (${it.taken}/${it.total})" } ?: "Sem registros de dose"
        val adhPaint = textPaint(9f, adh?.takeIf { it.total > 0 }?.let { rateColor(it.rate) } ?: MUTED, bold = true)
        val adhW = adhPaint.measureText(adhText)
        val title = layout(titleText, textPaint(11f, INK, bold = true), RIGHT - textX - adhW - 10f)
        val lines = details.map { layout(it, body, RIGHT - textX) }
        val h = title.height + 4f + lines.sumOf { it.height + 2 }.toFloat()

        p.ensure(h + 14f)
        val top = p.y
        drawMedIcon(look, RectF(LEFT, top, LEFT + iconSize, top + iconSize))
        p.drawLayout(title, textX, top)
        p.canvas.drawText(adhText, RIGHT - adhW, top + 10f, adhPaint)
        var y = top + title.height + 4f
        lines.forEach { l -> p.drawLayout(l, textX, y); y += l.height + 2f }
        p.y = max(y, top + iconSize) + 6f
        p.canvas.drawLine(LEFT, p.y, RIGHT, p.y, stroke(LINE, 0.6f))
        p.y += 8f
    }

    /** A mesma figura do app: a ilustração da forma, ou o comprimido/cápsula na cor escolhida. */
    private fun drawMedIcon(look: MedicationLook?, r: RectF) {
        val c = p.canvas
        val res = medicationFormImage(look?.medicationForm)
        if (res != null) {
            val bmp = icons.getOrPut(res) { p.bitmap(res, sample = 2) }
            if (bmp != null) {
                c.drawBitmap(bmp, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
                return
            }
        }
        val color1 = parseColor(look?.pillColor ?: look?.capsuleColor1, 0xFFE5E7EB.toInt())
        if (normalizeMedicationForm(look?.medicationForm) == "capsula") {
            val a = parseColor(look?.capsuleColor1, 0xFFE5E7EB.toInt())
            val b = parseColor(look?.capsuleColor2, BLUE)
            val capsule = RectF(r.left, r.centerY() - r.height() * 0.22f, r.right, r.centerY() + r.height() * 0.22f)
            val radius = capsule.height() / 2f
            c.save()
            c.clipRect(capsule.left, capsule.top, capsule.centerX(), capsule.bottom)
            c.drawRoundRect(capsule, radius, radius, fill(a))
            c.restore()
            c.save()
            c.clipRect(capsule.centerX(), capsule.top, capsule.right, capsule.bottom)
            c.drawRoundRect(capsule, radius, radius, fill(b))
            c.restore()
            c.drawRoundRect(capsule, radius, radius, stroke(0xFF9CA3AF.toInt()))
        } else {
            val inset = r.width() * 0.08f
            val pill = RectF(r.left + inset, r.top + inset, r.right - inset, r.bottom - inset)
            c.drawOval(pill, fill(color1))
            c.drawOval(pill, stroke(0xFF9CA3AF.toInt()))
            c.drawLine(pill.centerX(), pill.top + 4f, pill.centerX(), pill.bottom - 4f, stroke(0xFF9CA3AF.toInt()))
        }
    }

    // ---- adesão ----

    private fun adherence() {
        p.section("Adesão nos últimos 30 dias", "Porcentagem de doses tomadas em cada dia.")
        chart(s.last30Days)
        val weeks = s.weeklyRates.mapIndexed { i, r -> "Semana ${i + 1}: ${r?.let { "$it%" } ?: "sem registros"}" }
        p.paragraph("Últimas 4 semanas (da mais antiga para a atual): ${weeks.joinToString(" · ")}", body)
        p.paragraph("Tendência: ${trendText()} · Melhor dia da semana: ${s.bestWeekday} · Dia com mais esquecimentos: ${s.worstWeekday}", body)

        val per = s.perMedication.filter { it.total > 0 }
        if (per.isNotEmpty()) {
            p.subheading("Adesão por medicamento")
            p.table(
                listOf("Medicamento", "Doses registradas", "Tomadas", "Perdidas", "Adesão"),
                listOf(3f, 1.4f, 1f, 1f, 1f),
                per.map { listOf(it.name, "${it.total}", "${it.taken}", "${it.total - it.taken}", "${it.rate}%") },
            ) { row, col -> if (col == 4) rateColor(row[4].removeSuffix("%").toIntOrNull() ?: 0) else null }
        }
    }

    private fun chart(days: List<DayAdherence>) {
        val h = 110f
        p.ensure(h + 44f)
        val c = p.canvas
        val axisX = LEFT + 26f
        val top = p.y + 4f
        val base = top + h
        val label = textPaint(7f, MUTED)
        listOf(0, 50, 100).forEach { v ->
            val gy = base - h * v / 100f
            c.drawLine(axisX, gy, RIGHT, gy, stroke(LINE, 0.6f))
            val t = "$v%"
            c.drawText(t, axisX - 4f - label.measureText(t), gy + 2.5f, label)
        }
        val slot = (RIGHT - axisX) / days.size
        days.forEachIndexed { i, d ->
            val x = axisX + i * slot + slot * 0.18f
            val w = slot * 0.64f
            val rate = d.rate
            if (rate == null) {
                c.drawRect(x, base - 2f, x + w, base, fill(EMPTY))
            } else {
                c.drawRect(x, base - max(2f, h * rate / 100f), x + w, base, fill(rateColor(rate)))
            }
            if (i % 5 == 0 || i == days.lastIndex) {
                val t = d.date.format(DAY_MONTH)
                c.drawText(t, x + w / 2f - label.measureText(t) / 2f, base + 10f, label)
            }
        }
        var lx = axisX
        val ly = base + 24f
        listOf(GOOD to "80% ou mais", WARN to "50% a 79%", BAD to "abaixo de 50%", EMPTY to "sem registro").forEach { (col, t) ->
            c.drawRect(lx, ly - 6f, lx + 8f, ly + 1f, fill(col))
            c.drawText(t, lx + 11f, ly, label)
            lx += 11f + label.measureText(t) + 16f
        }
        p.y = ly + 10f
    }

    private fun trendText(): String {
        val w = s.weeklyRates
        val first = w.firstOrNull()
        val last = w.lastOrNull()
        return when {
            first == null || last == null -> "sem dados suficientes"
            last > first -> "melhorando"
            last < first -> "em queda"
            else -> "estável"
        }
    }

    // ---- histórico de doses ----

    private fun doseHistory() {
        val start = since30.atStartOfDay(zone).toInstant()
        val recent = s.history
            .mapNotNull { e -> entryInstant(e)?.let { it to e } }
            .filter { !it.first.isBefore(start) }
            .sortedByDescending { it.first }
        val shown = recent.take(250)
        p.section(
            "Histórico de doses — últimos 30 dias",
            if (recent.size > shown.size) "Mostrando as ${shown.size} mais recentes de ${recent.size} registros." else "${recent.size} registro(s).",
        )
        if (shown.isEmpty()) {
            p.paragraph("Nenhuma dose registrada nos últimos 30 dias.", body)
            return
        }
        p.table(
            listOf("Data e hora", "Medicamento", "Dose", "Horário previsto", "Situação"),
            listOf(1.5f, 2.4f, 1.1f, 1.1f, 1f),
            shown.map { (t, e) ->
                listOf(
                    t.atZone(zone).format(DATE_TIME),
                    e.medicationName.ifBlank { "—" },
                    e.dosage.ifBlank { "—" },
                    e.scheduleTime.ifBlank { "—" },
                    when (e.status) { "taken" -> "Tomada"; "missed" -> "Perdida"; "snoozed" -> "Adiada"; else -> e.status.ifBlank { "—" } },
                )
            },
        ) { row, col ->
            if (col == 4) when (row[4]) { "Tomada" -> GOOD; "Perdida" -> BAD; "Adiada" -> WARN; else -> null } else null
        }
    }

    // ---- sinais vitais ----

    private fun vitals() {
        val all = s.vitalSigns.sortedByDescending { instantOf(it.date)?.toEpochMilli() ?: 0L }
        p.section("Sinais vitais", "${all.size} registro(s) no celular.")
        if (all.isEmpty()) {
            p.paragraph("Nenhum sinal vital registrado.", body)
            return
        }
        val latest = mutableListOf<Pair<String, String>>()
        all.firstOrNull { it.systolic.nz() && it.diastolic.nz() }?.let {
            latest += "Pressão arterial" to "${it.systolic}/${it.diastolic} mmHg" +
                status(bloodPressureStatus(it.systolic?.toDouble(), it.diastolic?.toDouble())?.text) + whenText(it)
        }
        all.firstOrNull { it.heartRate.nz() }?.let {
            latest += "Frequência cardíaca" to "${it.heartRate} bpm" + status(heartRateStatus(it.heartRate?.toDouble())?.text) + whenText(it)
        }
        all.firstOrNull { it.spo2.nzd() }?.let {
            latest += "Saturação (SpO₂)" to "${jsNumber(it.spo2!!)}%" + status(spo2Status(it.spo2)?.text) + whenText(it)
        }
        all.firstOrNull { it.glucose.nzd() }?.let {
            latest += "Glicose" to "${jsNumber(it.glucose!!)} mg/dL${glucoseContext(it.glucoseContext)}" + status(glucoseStatus(it.glucose)?.text) + whenText(it)
        }
        all.firstOrNull { it.hba1c.nzd() }?.let {
            latest += "Hemoglobina glicada" to "${jsNumber(it.hba1c!!)}%" + status(hba1cStatus(it.hba1c)?.text) + whenText(it)
        }
        all.firstOrNull { it.temperature.nzd() }?.let {
            latest += "Temperatura" to "${jsNumber(it.temperature!!)} °C" + status(temperatureStatus(it.temperature)?.text) + whenText(it)
        }
        p.subheading("Última medição de cada sinal")
        p.keyValues(latest)

        val last30 = all.filter { localDateOf(it.date)?.let { d -> !d.isBefore(since30) } == true }
        if (last30.isNotEmpty()) {
            val avg = mutableListOf<String>()
            averageOf(last30.mapNotNull { it.systolic?.takeIf { v -> v != 0 }?.toDouble() })?.let { sys ->
                averageOf(last30.mapNotNull { it.diastolic?.takeIf { v -> v != 0 }?.toDouble() })?.let { dia ->
                    avg += "PA média ${sys.roundToInt()}/${dia.roundToInt()} mmHg"
                }
            }
            averageOf(last30.mapNotNull { it.heartRate?.takeIf { v -> v != 0 }?.toDouble() })?.let { avg += "FC média ${it.roundToInt()} bpm" }
            averageOf(last30.mapNotNull { it.glucose?.takeIf { v -> v != 0.0 } })?.let { avg += "glicose média ${it.roundToInt()} mg/dL" }
            averageOf(last30.mapNotNull { it.spo2?.takeIf { v -> v != 0.0 } })?.let { avg += "SpO₂ média ${fmt(it)}%" }
            if (avg.isNotEmpty()) p.paragraph("Médias dos últimos 30 dias (${last30.size} registro(s)): ${avg.joinToString(" · ")}.", body)
        }

        val rows = all.take(60)
        p.subheading(if (all.size > rows.size) "Registros (os ${rows.size} mais recentes)" else "Registros")
        p.table(
            listOf("Data", "PA (mmHg)", "FC (bpm)", "SpO₂ (%)", "Glicose (mg/dL)", "HbA1c (%)", "Temp. (°C)"),
            listOf(1.6f, 1.1f, 0.9f, 0.9f, 1.4f, 0.9f, 0.9f),
            rows.map { v ->
                listOf(
                    instantOf(v.date)?.atZone(zone)?.format(DATE_TIME) ?: v.date,
                    if (v.systolic.nz() && v.diastolic.nz()) "${v.systolic}/${v.diastolic}" else "—",
                    v.heartRate?.takeIf { it != 0 }?.toString() ?: "—",
                    v.spo2?.takeIf { it != 0.0 }?.let { jsNumber(it) } ?: "—",
                    v.glucose?.takeIf { it != 0.0 }?.let { jsNumber(it) + glucoseContext(v.glucoseContext) } ?: "—",
                    v.hba1c?.takeIf { it != 0.0 }?.let { jsNumber(it) } ?: "—",
                    v.temperature?.takeIf { it != 0.0 }?.let { jsNumber(it) } ?: "—",
                )
            },
        )
    }

    // ---- corpo e cuidados ----

    private fun bodySection() {
        val records = local.safety.sortedByDescending { instantOf(it.date)?.toEpochMilli() ?: 0L }
        val latest = records.firstOrNull()
        val weight = latest?.weight?.takeIf { it > 0 } ?: local.weight?.replace(',', '.')?.toDoubleOrNull()
        val height = latest?.height?.takeIf { it > 0 } ?: local.height?.replace(',', '.')?.toDoubleOrNull()
        val bmi = latest?.bmi?.takeIf { it > 0 } ?: bmiOf(weight, height)
        if (weight == null && height == null && bmi == null && latest?.careLevel == null) return

        p.section("Corpo e cuidados")
        p.keyValues(
            listOf(
                "Peso" to weight?.let { "${fmt(it)} kg" }.orEmpty(),
                "Altura" to height?.let { heightText(it) }.orEmpty(),
                "IMC" to bmi?.let { "${fmt(it)}" + status(bmiStatus(it, currentSex())?.text) }.orEmpty(),
                "Nível de cuidado" to latest?.careLevel?.let { CARE_LEVEL_LABELS[it] }.orEmpty(),
            ),
        )
        if (records.size > 1) {
            p.subheading("Evolução")
            p.table(
                listOf("Data", "Peso (kg)", "Altura", "IMC", "Nível de cuidado"),
                listOf(1.3f, 1f, 1f, 0.8f, 2.4f),
                records.take(20).map { r ->
                    listOf(
                        localDateOf(r.date)?.format(DATE) ?: r.date,
                        r.weight?.takeIf { it > 0 }?.let { fmt(it) } ?: "—",
                        r.height?.takeIf { it > 0 }?.let { heightText(it) } ?: "—",
                        r.bmi?.takeIf { it > 0 }?.let { fmt(it) } ?: "—",
                        r.careLevel?.let { CARE_LEVEL_LABELS[it] } ?: "—",
                    )
                },
            )
        }
    }

    // ---- bem-estar ----

    private fun recentWellbeing(): List<WellbeingRecord> = local.wellbeing
        .filter { localDateOf(it.date)?.let { d -> !d.isBefore(since30) } == true }
        .sortedByDescending { instantOf(it.date)?.toEpochMilli() ?: (localDateOf(it.date)?.toEpochDay() ?: 0L) }

    private fun wellbeing() {
        val rows = recentWellbeing().filter {
            it.sleepHours.nzd() || it.sleepQuality != null || it.hydration.nzd() || it.mood != null || it.moodNote.isNotBlank()
        }
        p.section("Bem-estar — últimos 30 dias", "Sono, hidratação e humor registrados na página Saúde.")
        if (rows.isEmpty()) {
            p.paragraph("Nenhum registro de bem-estar nos últimos 30 dias.", body)
            return
        }
        val summary = mutableListOf<Pair<String, String>>()
        averageOf(rows.mapNotNull { it.sleepHours?.takeIf { v -> v > 0 } })?.let { summary += "Sono médio" to "${fmt(it)} h por noite" }
        averageOf(rows.mapNotNull { it.sleepQuality?.toDouble() })?.let { summary += "Qualidade do sono (média)" to (SLEEP_LABELS[it.roundToInt()] ?: fmt(it)) }
        averageOf(rows.mapNotNull { it.hydration?.takeIf { v -> v > 0 } })?.let { summary += "Água (média)" to "${fmt(it)} L por dia" }
        averageOf(rows.mapNotNull { it.mood?.toDouble() })?.let { summary += "Humor (média)" to (MOOD_LABELS[it.roundToInt()] ?: fmt(it)) }
        summary += "Registros" to "${rows.size}"
        p.keyValues(summary)
        p.table(
            listOf("Data", "Sono (h)", "Qualidade do sono", "Água (L)", "Humor", "Observação"),
            listOf(1.1f, 0.8f, 1.3f, 0.8f, 1f, 2.4f),
            rows.map { w ->
                listOf(
                    localDateOf(w.date)?.format(DATE) ?: w.date,
                    w.sleepHours?.takeIf { it > 0 }?.let { fmt(it) } ?: "—",
                    w.sleepQuality?.let { SLEEP_LABELS[it] } ?: "—",
                    w.hydration?.takeIf { it > 0 }?.let { fmt(it) } ?: "—",
                    w.mood?.let { MOOD_LABELS[it] } ?: "—",
                    w.moodNote.ifBlank { "—" },
                )
            },
        )
    }

    // ---- atividade física ----

    private fun activity() {
        val sessions = recentWellbeing().filter { it.activityType.isNotBlank() && it.activityType != "nenhuma" }
        p.section("Atividade física — últimos 30 dias")
        if (sessions.isEmpty()) {
            p.paragraph("Nenhuma atividade física registrada nos últimos 30 dias.", body)
            return
        }
        val minutes = sessions.sumOf { it.activityDuration ?: 0 }
        val days = sessions.mapNotNull { localDateOf(it.date) }.toSet().size
        val weekly = minutes / 30.0 * 7.0
        p.tiles(
            listOf(
                Triple("$minutes", "Minutos no período", GOOD),
                Triple("${sessions.size}", "Sessões registradas", BLUE),
                Triple("$days", "Dias com atividade", NAVY),
            ),
        )
        p.paragraph(
            "Média de ${weekly.roundToInt()} min por semana" +
                (if (sessions.isNotEmpty() && minutes > 0) " e ${(minutes.toDouble() / sessions.size).roundToInt()} min por sessão" else "") +
                ". A recomendação da OMS para adultos é de 150 a 300 minutos de atividade moderada por semana.",
            body,
        )
        val byType = sessions.groupBy { it.activityType }
            .map { (type, list) -> Triple(ACTIVITY_LABELS[type] ?: type, list.size, list.sumOf { it.activityDuration ?: 0 }) }
            .sortedByDescending { it.third }
        p.subheading("Por tipo de atividade")
        p.table(
            listOf("Atividade", "Sessões", "Minutos"),
            listOf(3f, 1f, 1f),
            byType.map { (label, count, mins) -> listOf(label, "$count", "$mins") },
        )
        p.subheading("Sessões")
        p.table(
            listOf("Data", "Atividade", "Duração"),
            listOf(1.4f, 3f, 1.2f),
            sessions.map { w ->
                listOf(
                    localDateOf(w.date)?.format(DATE) ?: w.date,
                    ACTIVITY_LABELS[w.activityType] ?: w.activityType,
                    w.activityDuration?.takeIf { it > 0 }?.let { "$it min" } ?: "—",
                )
            },
        )
    }

    // ---- consultas ----

    private fun consultations() {
        val list = local.consultations.mapNotNull { c ->
            runCatching { LocalDateTime.parse(c.dateTime) }.getOrNull()?.let { it to c }
        }.sortedByDescending { it.first }
        if (list.isEmpty()) return
        val nowLocal = now.toLocalDateTime()
        p.section("Consultas médicas")
        p.table(
            listOf("Data e hora", "Profissional", "Local", "Observações", ""),
            listOf(1.4f, 1.8f, 1.6f, 2.2f, 0.9f),
            list.map { (t, c) ->
                listOf(
                    t.format(DATE_TIME),
                    c.professional.ifBlank { "—" },
                    c.location.ifBlank { "—" },
                    c.notes.ifBlank { "—" },
                    if (t.isAfter(nowLocal)) "Próxima" else "Realizada",
                )
            },
        ) { row, col -> if (col == 4 && row[4] == "Próxima") BLUE else null }
    }

    // ---- rede de cuidado ----

    private fun careNetwork() {
        val care = local.careContacts.filter { it.name.isNotBlank() }
        val emergency = local.emergencyContacts.filter { it.name.isNotBlank() }
        val caregivers = s.user?.caregivers.orEmpty()
        if (care.isEmpty() && emergency.isEmpty() && caregivers.isEmpty()) return
        p.section("Rede de cuidado")
        if (care.isNotEmpty()) {
            p.subheading("Médicos, clínicas e farmácias")
            p.table(
                listOf("Tipo", "Nome", "Contato", "Observações"),
                listOf(1.1f, 2f, 1.8f, 2.2f),
                care.map { listOf(careContactTypeLabel(it.type), it.name, it.info.ifBlank { "—" }, it.notes.ifBlank { "—" }) },
            )
        }
        if (emergency.isNotEmpty()) {
            p.subheading("Contatos de emergência")
            p.table(
                listOf("Nome", "Parentesco", "Telefone", "E-mail"),
                listOf(2f, 1.3f, 1.5f, 2.2f),
                emergency.map { listOf(it.name, it.relation.ifBlank { "—" }, BrazilianPhone.format(it.phone).ifBlank { "—" }, it.email.ifBlank { "—" }) },
            )
        } else if (caregivers.isNotEmpty()) {
            p.subheading("Cuidadores avisados pelo WhatsApp")
            p.table(
                listOf("Nome", "Parentesco", "Telefone"),
                listOf(2f, 1.5f, 1.5f),
                caregivers.map { listOf(it.name, it.relation.ifBlank { "—" }, BrazilianPhone.format(it.phone)) },
            )
        }
    }

    private fun closing() {
        p.y += 6f
        p.paragraph(
            "Este relatório foi gerado pelo aplicativo MemorIA com as informações registradas pelo próprio " +
                "usuário ou por seus cuidadores. Ele ajuda no acompanhamento, mas não substitui a avaliação de " +
                "um profissional de saúde.",
            textPaint(8f, MUTED),
        )
    }

    // ---- utilidades ----

    private fun latestSafety(): SafetyRecord? = local.safety.maxByOrNull { instantOf(it.date)?.toEpochMilli() ?: 0L }

    private fun currentSex(): String =
        latestSafety()?.sex?.takeIf { it.isNotBlank() && it != "auto" } ?: local.gender.orEmpty()

    /** "21/03/1950 (76 anos)"; sem a data, a idade que o perfil guardava. */
    private fun birthText(iso: String?): String {
        val date = iso?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (date != null) return "${date.format(DATE)} (${ChronoUnit.YEARS.between(date, today)} anos)"
        return local.age?.trim()?.takeIf { it.isNotEmpty() }?.let { "$it anos" }.orEmpty()
    }

    private fun sexLabel(sex: String): String = when (sex) {
        "female" -> "Feminino"
        "male" -> "Masculino"
        "other" -> "Outro / não binário"
        else -> ""
    }

    private fun localDateOf(raw: String?): LocalDate? =
        instantOf(raw)?.atZone(zone)?.toLocalDate()
            ?: raw?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    private fun whenText(v: VitalSignsRecord): String {
        val d = localDateOf(v.date) ?: return ""
        val ago = ChronoUnit.DAYS.between(d, today)
        return " · em ${d.format(DATE)}" + if (ago > 30) " (há $ago dias)" else ""
    }

    private fun status(text: String?): String = text?.let { " — $it" }.orEmpty()

    private fun glucoseContext(ctx: String?): String = when (ctx) {
        "fasting" -> " (jejum)"
        "postmeal" -> " (pós-refeição)"
        "random" -> " (aleatória)"
        else -> ""
    }

    private fun heightText(h: Double): String = if (h > 3) "${fmt(h)} cm" else "${fmt(h)} m"

    private fun bmiOf(weight: Double?, height: Double?): Double? {
        if (weight == null || height == null || weight <= 0 || height <= 0) return null
        val m = if (height > 3) height / 100.0 else height
        return weight / (m * m)
    }

    private fun Int?.nz(): Boolean = this != null && this != 0
    private fun Double?.nzd(): Boolean = this != null && this != 0.0
}

private fun rateColor(rate: Int): Int = when {
    rate >= 80 -> GOOD
    rate >= 50 -> WARN
    else -> BAD
}

private fun averageOf(values: List<Double>): Double? = if (values.isEmpty()) null else values.sum() / values.size

/** Uma casa decimal só quando precisa, com vírgula: 72 / 72,5. */
private fun fmt(v: Double): String {
    val rounded = (v * 10).roundToInt() / 10.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else String.format(Locale("pt", "BR"), "%.1f", rounded)
}

private fun parseColor(hex: String?, fallback: Int): Int =
    hex?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: fallback

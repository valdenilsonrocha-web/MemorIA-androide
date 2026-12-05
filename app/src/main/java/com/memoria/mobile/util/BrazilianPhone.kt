package com.memoria.mobile.util

/**
 * Brazilian WhatsApp numbers as stored by the app: DDD + local number, 10 or 11
 * digits, no country code. Prepending 55 by "does it already start with 55?"
 * treats Rio Grande do Sul (DDD 55) as if the country code were already there,
 * and `wa.me` then opens a number with no DDD.
 *
 * Same rule the backend uses in `formatPhone`: only a 10- or 11-digit value is a
 * local number; anything longer is left alone.
 */
object BrazilianPhone {

    fun digits(raw: String): String =
        raw.filter { it.isDigit() }.trimStart('0')

    /** Digits with country code 55 when the value is a local Brazilian number. */
    fun toWhatsAppId(raw: String): String {
        val d = digits(raw)
        return if (d.length == 10 || d.length == 11) "55$d" else d
    }

    fun waMeUrl(raw: String): String = "https://wa.me/${toWhatsAppId(raw)}"

    // ---- Validação: as mesmas regras do servidor (`brazilianLocalPhone` em whatsappTransport.js) ----
    // Um número com um dígito a mais (12 dígitos, "4591…") era gravado e o servidor o lia
    // como da Dinamarca (+45): o alerta do WhatsApp "saía" e nunca chegava.

    private val DDDS: Set<Int> = setOf(
        11, 12, 13, 14, 15, 16, 17, 18, 19, 21, 22, 24, 27, 28, 31, 32, 33, 34, 35, 37, 38,
        41, 42, 43, 44, 45, 46, 47, 48, 49, 51, 53, 54, 55, 61, 62, 63, 64, 65, 66, 67, 68, 69,
        71, 73, 74, 75, 77, 79, 81, 82, 83, 84, 85, 86, 87, 88, 89, 91, 92, 93, 94, 95, 96, 97, 98, 99,
    )

    /** Tira o 55 só de quem tem 12 ou 13 dígitos: 11 dígitos começando com 55 é DDD 55 (RS). */
    private fun withoutCountry(raw: String?): String {
        val d = digits(raw.orEmpty())
        return if ((d.length == 12 || d.length == 13) && d.startsWith("55")) d.drop(2) else d
    }

    /**
     * DDD + número (10 ou 11 dígitos) de um telefone que existe no Brasil, ou null:
     * DDD válido, celular com 11 dígitos começando com 9, fixo com 10 começando de 2 a 5.
     */
    fun local(raw: String?): String? {
        val d = withoutCountry(raw)
        if (d.length != 10 && d.length != 11) return null
        if (d.take(2).toInt() !in DDDS) return null
        if (d.length == 11 && d[2] != '9') return null
        if (d.length == 10 && d[2] !in '2'..'5') return null
        return d
    }

    fun isValid(raw: String?): Boolean = local(raw) != null

    /** "(45) 99123-4567" / "(45) 3222-1111"; o texto como veio quando não é válido. */
    fun format(raw: String?): String {
        val d = local(raw) ?: return raw.orEmpty()
        val number = d.drop(2)
        val split = if (number.length == 9) 5 else 4
        return "(${d.take(2)}) ${number.take(split)}-${number.drop(split)}"
    }

    /** Mensagem para o formulário, ou null quando o número está certo. */
    fun error(raw: String?, who: String = "Telefone"): String? {
        if (local(raw) != null) return null
        val d = withoutCountry(raw)
        return when {
            d.length < 10 -> "$who incompleto: informe DDD + número."
            d.length > 11 -> "$who com dígitos a mais: informe só DDD + número (11 dígitos no celular)."
            d.take(2).toInt() !in DDDS -> "$who com DDD que não existe (${d.take(2)})."
            d.length == 10 && d[2] in '6'..'9' -> "$who de celular precisa do 9 na frente: DDD + 9 + número."
            else -> "$who inválido: informe DDD + número (celular com 9 na frente)."
        }
    }
}

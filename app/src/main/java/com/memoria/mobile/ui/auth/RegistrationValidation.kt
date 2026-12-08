package com.memoria.mobile.ui.auth

import java.time.DateTimeException
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId

/**
 * The birth date rule of the web's `services/registrationValidation.js`
 * (`birthDateError`), with the same messages: the app refuses before sending
 * what the server would refuse after.
 */
object RegistrationValidation {

    private val ISO_DATE = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")

    const val MIN_AGE = 18

    /** `brazilToday`: the calendar date in Brasília, whatever the phone's time zone. */
    /** A mesma regra de `isValidRegistrationEmail` do servidor, em versão curta. */
    private val EMAIL = Regex("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$")

    fun isEmail(value: String): Boolean {
        val email = value.trim()
        return email.length <= 254 && EMAIL.matches(email) && !email.contains("..") &&
            !email.startsWith(".") && !email.substringBefore("@").endsWith(".")
    }

    fun brazilToday(): LocalDate = LocalDate.now(ZoneId.of("America/Sao_Paulo"))

    /**
     * The 8 digits typed in the "DD/MM/AAAA" field as the ISO date the server wants
     * (`yyyy-MM-dd`), or null while incomplete. Validity is [birthDateError]'s job.
     */
    fun birthDigitsToIso(digits: String): String? {
        if (digits.length != 8 || !digits.all { it.isDigit() }) return null
        return "${digits.substring(4, 8)}-${digits.substring(2, 4)}-${digits.substring(0, 2)}"
    }

    /** "1950-03-21" → "21031950", os dígitos do campo DD/MM/AAAA; "" quando não é data. */
    fun isoToBirthDigits(iso: String?): String {
        val d = iso?.take(10) ?: return ""
        if (!ISO_DATE.matches(d)) return ""
        return d.substring(8, 10) + d.substring(5, 7) + d.substring(0, 4)
    }

    /** Idade em anos completos numa data de nascimento válida, ou null. */
    fun ageFromIso(iso: String?, today: LocalDate = brazilToday()): Int? {
        val d = iso?.take(10)?.takeIf { ISO_DATE.matches(it) } ?: return null
        val date = runCatching { LocalDate.parse(d) }.getOrNull() ?: return null
        if (date.isAfter(today)) return null
        return Period.between(date, today).years
    }

    /** `birthDateError`: complete, real, not in the future, from 1900 on, and 18 full years. */
    fun birthDateError(iso: String?, today: LocalDate = brazilToday()): String? {
        if (iso == null || !ISO_DATE.matches(iso)) return "Informe a data de nascimento completa."
        val (year, month, day) = iso.split('-').map { it.toInt() }
        val date = try { LocalDate.of(year, month, day) } catch (_: DateTimeException) { null }
        if (year < 1900 || date == null || date.isAfter(today)) return "Data de nascimento inválida."
        return if (Period.between(date, today).years < MIN_AGE) {
            "O cadastro é permitido apenas para maiores de 18 anos (18 anos completos)."
        } else {
            null
        }
    }

    /** `saveProfile` of the web: the age is optional, but when typed it must be 18 to 150. */
    fun profileAgeError(age: String): String? {
        val typed = age.trim()
        if (typed.isEmpty()) return null
        return if (typed.toIntOrNull()?.let { it in MIN_AGE..150 } == true) {
            null
        } else {
            "❌ A idade deve ser de pelo menos 18 anos."
        }
    }
}

package com.memoria.mobile.ui.auth

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RegistrationValidationTest {
    private val today = LocalDate.of(2026, 12, 1)
    private fun error(digits: String) =
        RegistrationValidation.birthDateError(RegistrationValidation.birthDigitsToIso(digits), today)

    @Test fun `typed digits become an ISO date`() {
        assertEquals("1960-03-25", RegistrationValidation.birthDigitsToIso("25031960"))
        assertNull(RegistrationValidation.birthDigitsToIso("2503196"))
    }

    @Test fun `adult birth date passes`() {
        assertNull(error("25031960"))
    }

    @Test fun `eighteenth birthday is the first allowed day`() {
        assertNull(error("01122008"))
        assertEquals("O cadastro é permitido apenas para maiores de 18 anos (18 anos completos).", error("02122008"))
    }

    @Test fun `incomplete impossible old and future dates are refused`() {
        assertEquals("Informe a data de nascimento completa.", error("0101"))
        assertEquals("Data de nascimento inválida.", error("31021960"))
        assertEquals("Data de nascimento inválida.", error("01011899"))
        assertEquals("Data de nascimento inválida.", error("01012030"))
    }

    @Test fun `profile age is optional but never under eighteen`() {
        assertNull(RegistrationValidation.profileAgeError(""))
        assertNull(RegistrationValidation.profileAgeError("18"))
        assertNull(RegistrationValidation.profileAgeError("150"))
        val refused = "❌ A idade deve ser de pelo menos 18 anos."
        assertEquals(refused, RegistrationValidation.profileAgeError("17"))
        assertEquals(refused, RegistrationValidation.profileAgeError("0"))
        assertEquals(refused, RegistrationValidation.profileAgeError("151"))
    }
}

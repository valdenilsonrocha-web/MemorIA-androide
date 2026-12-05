package com.memoria.mobile.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BrazilianPhoneTest {

    @Test
    fun elevenDigitMobileGetsCountryCode() {
        assertEquals("5511987654321", BrazilianPhone.toWhatsAppId("11987654321"))
    }

    @Test
    fun tenDigitLandlineGetsCountryCode() {
        assertEquals("551133334444", BrazilianPhone.toWhatsAppId("1133334444"))
    }

    @Test
    fun ddd55IsNotMistakenForCountryCode() {
        // RS (DDD 55) stored as DDD+number: 11 digits starting with 55.
        assertEquals("5555991234567", BrazilianPhone.toWhatsAppId("55991234567"))
        assertEquals("https://wa.me/5555991234567", BrazilianPhone.waMeUrl("(55) 99123-4567"))
    }

    @Test
    fun alreadyInternationalStaysUntouched() {
        assertEquals("5511987654321", BrazilianPhone.toWhatsAppId("5511987654321"))
        assertEquals("5555991234567", BrazilianPhone.toWhatsAppId("5555991234567"))
    }

    @Test
    fun leadingZeroIsStripped() {
        assertEquals("5511987654321", BrazilianPhone.toWhatsAppId("011987654321"))
    }

    @Test
    fun shortOrEmptyIsNotInvented() {
        assertEquals("", BrazilianPhone.toWhatsAppId(""))
        assertEquals("123", BrazilianPhone.toWhatsAppId("123"))
    }

    @Test
    fun twelveDigitsWithoutCountryIsRejected() {
        // O número do cuidador que o servidor lia como da Dinamarca (+45).
        assertNull(BrazilianPhone.local("459912345678"))
        assertNotNull(BrazilianPhone.error("459912345678"))
    }

    @Test
    fun validNumbersAreKeptAsDddPlusNumber() {
        assertEquals("45991234567", BrazilianPhone.local("(45) 99123-4567"))
        assertEquals("45991234567", BrazilianPhone.local("+55 45 99123-4567"))
        assertEquals("4532221111", BrazilianPhone.local("45 3222-1111"))
        assertEquals("55991234567", BrazilianPhone.local("55991234567"))
        assertNull(BrazilianPhone.error("45991234567"))
    }

    @Test
    fun numbersThatDoNotExistAreRejected() {
        assertNull(BrazilianPhone.local("4591234567"))   // celular sem o 9
        assertNull(BrazilianPhone.local("45812345678"))  // 11 dígitos sem o 9
        assertNull(BrazilianPhone.local("20991234567"))  // DDD 20 não existe
        assertNull(BrazilianPhone.local("123"))
        assertNull(BrazilianPhone.local(null))
    }

    @Test
    fun formatShowsDddAndNumber() {
        assertEquals("(45) 99123-4567", BrazilianPhone.format("45991234567"))
        assertEquals("(45) 3222-1111", BrazilianPhone.format("4532221111"))
        assertEquals("459912345678", BrazilianPhone.format("459912345678"))
    }
}

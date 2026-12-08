package com.memoria.mobile.data.remote

import com.memoria.mobile.di.MoshiProvider
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * O JSON do cadastro tem de ter os nomes que o servidor lê em
 * `routes/auth.js` (`register/verification` e `register`).
 */
class RegistrationJsonTest {
    private val moshi = MoshiProvider.instance

    @Test fun `code request carries the identity the server checks`() {
        val json = moshi.adapter(RegistrationVerificationRequest::class.java).toJson(
            RegistrationVerificationRequest(
                cpf = "52998224725", email = "maria@example.com", phone = "45991234567",
                birthDate = "1950-03-21", lgpdConsent = true,
            )
        )
        listOf(
            "\"cpf\":\"52998224725\"", "\"email\":\"maria@example.com\"", "\"phone\":\"45991234567\"",
            "\"birthDate\":\"1950-03-21\"", "\"lgpdConsent\":true",
        ).forEach { assertTrue("faltou $it em $json", json.contains(it)) }
    }

    @Test fun `register sends the verification id and the WhatsApp code`() {
        val json = moshi.adapter(RegisterRequest::class.java).toJson(
            RegisterRequest(
                cpf = "52998224725", name = "Maria Silva", password = "SenhaForte123",
                email = "maria@example.com", phone = "45991234567", birthDate = "1950-03-21",
                verificationId = "3f2b8c1e-1234-4abc-9def-0123456789ab", phoneCode = "123456",
            )
        )
        assertTrue(json.contains("\"verificationId\":\"3f2b8c1e-1234-4abc-9def-0123456789ab\""))
        assertTrue(json.contains("\"phoneCode\":\"123456\""))
        assertTrue("o e-mail não leva mais código", !json.contains("emailCode"))
    }

    @Test fun `server answer gives the verification id`() {
        val type = Types.newParameterizedType(Envelope::class.java, RegistrationVerificationData::class.java)
        val envelope = moshi.adapter<Envelope<RegistrationVerificationData>>(type).fromJson(
            """{"success":true,"message":"Enviamos um código para o seu WhatsApp. Ele vale por 10 minutos.",""" +
                """"data":{"id":"3f2b8c1e-1234-4abc-9def-0123456789ab","expiresAt":"2026-12-08T16:00:00.000Z"}}"""
        )!!
        assertTrue(envelope.success)
        assertEquals("3f2b8c1e-1234-4abc-9def-0123456789ab", envelope.data?.id)
    }
}

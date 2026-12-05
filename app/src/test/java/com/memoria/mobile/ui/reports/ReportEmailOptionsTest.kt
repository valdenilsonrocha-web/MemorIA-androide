package com.memoria.mobile.ui.reports

import com.memoria.mobile.data.local.CareContact
import com.memoria.mobile.data.local.EmergencyContactRecord
import com.memoria.mobile.data.remote.ReportSettings
import com.memoria.mobile.data.remote.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportEmailOptionsTest {

    @Test
    fun registeredEmailsComeWithoutRepeats() {
        val state = ReportsUiState(
            user = User(
                name = "Maria",
                email = "maria@gmail.com",
                reportSettings = ReportSettings(contactType = "doctor", contactEmail = "dr.joao@clinica.com.br"),
            ),
            local = ReportLocalData(
                emergencyContacts = listOf(
                    EmergencyContactRecord(id = "1", name = "Ana", relation = "filha", email = "ana@gmail.com"),
                    EmergencyContactRecord(id = "2", name = "Sem e-mail", relation = "filho"),
                    EmergencyContactRecord(id = "3", name = "Repetido", relation = "neto", email = "MARIA@gmail.com"),
                ),
                careContacts = listOf(
                    CareContact(id = "c", type = "medico", name = "Dra. Paula", info = "(45) 3222-1111 / paula@saude.com"),
                ),
            ),
            lastEmail = "ana@gmail.com",
        )
        val emails = state.emailOptions.map { it.email }
        assertEquals(
            listOf("ana@gmail.com", "dr.joao@clinica.com.br", "MARIA@gmail.com", "paula@saude.com"),
            emails,
        )
        assertEquals("Relatório automático (médico)", state.emailOptions[1].label)
    }

    @Test
    fun emailCheck() {
        assertTrue(isEmail(" nome@gmail.com "))
        assertFalse(isEmail("nome@gmail"))
        assertFalse(isEmail("nome gmail.com"))
        assertFalse(isEmail(""))
    }
}

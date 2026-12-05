package com.memoria.mobile.ui.replenishment

import com.memoria.mobile.data.remote.Medication
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PharmacyMessageTest {

    private fun item(pharmacy: String = "") = ReplenishmentItem(
        medication = Medication(id = "1", name = "Losartana", dosage = "50mg", stock = 2),
        look = null,
        stock = 2,
        dailyDoses = 1.0,
        daysRemaining = 2.0,
        continuousUse = true,
        treatmentEnd = null,
        stockEndDate = LocalDate.now(),
        purchaseDate = LocalDate.now(),
        urgency = Urgency.HIGH,
        pharmacyName = pharmacy,
    )

    @Test
    fun messageHasMedicationUserAndNumber() {
        assertEquals(
            "Olá, Farmácia Central!\n\n" +
                "O remédio \"Losartana 50mg\" do usuário \"Maria Souza\", com número (45) 99123-4567, " +
                "está prestes a acabar. Favor entrar em contato para reposição.\n\n" +
                "(Enviado pelo app MemorIA)",
            pharmacyMessage(item("Farmácia Central"), "Maria Souza", "45991234567"),
        )
    }

    @Test
    fun withoutPharmacyOrPhoneTheSentenceStillReads() {
        assertEquals(
            "O remédio \"Losartana 50mg\" do usuário \"Maria Souza\" está prestes a acabar. " +
                "Favor entrar em contato para reposição.\n\n" +
                "(Enviado pelo app MemorIA)",
            pharmacyMessage(item(), "Maria Souza", ""),
        )
    }
}

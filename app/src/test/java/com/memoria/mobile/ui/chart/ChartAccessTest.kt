package com.memoria.mobile.ui.chart

import com.memoria.mobile.data.ApiResult
import com.memoria.mobile.data.MemoriaRepository
import com.memoria.mobile.data.remote.ChartCode
import com.memoria.mobile.data.remote.ChartProfessional
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChartAccessTest {

    private val repo = mockk<MemoriaRepository> {
        every { currentBaseUrl() } returns "https://exemplo.com/"
        coEvery { setChartSharing(any()) } returns Unit
        coEvery { syncChartDataIfSharing() } returns Unit
    }

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test fun `no code is asked for without the consent box`() {
        coEvery { repo.newChartCode() } returns ApiResult.Ok(ChartCode("ABCD-2345"))
        val vm = ChartAccessViewModel(repo)
        vm.generate()
        assertNull(vm.state.value.code)
        coVerify(exactly = 0) { repo.newChartCode() }
        vm.onConsent(true)
        vm.generate()
        assertEquals("ABCD-2345", vm.state.value.code?.code)
    }

    @Test fun `a failed revoke keeps the professional on the list`() {
        val doctor = ChartProfessional(id = "g1", name = "Dra. Teste")
        coEvery { repo.chartAccess() } returns ApiResult.Ok(com.memoria.mobile.data.remote.ChartAccess(listOf(doctor)))
        coEvery { repo.revokeChartAccess("g1") } returns ApiResult.Err("sem rede")
        val vm = ChartAccessViewModel(repo)
        vm.load()
        vm.revoke(doctor)
        assertEquals(listOf(doctor), vm.state.value.professionals)
        assertEquals("sem rede", vm.state.value.error)
    }

    @Test fun `phone data goes up only while someone has access`() {
        val doctor = ChartProfessional(id = "g1", name = "Dra. Teste")
        coEvery { repo.chartAccess() } returns ApiResult.Ok(com.memoria.mobile.data.remote.ChartAccess(listOf(doctor)))
        coEvery { repo.revokeChartAccess("g1") } returns ApiResult.Ok(Unit)
        val vm = ChartAccessViewModel(repo)
        vm.load()
        coVerify(exactly = 1) { repo.setChartSharing(true) }
        vm.revoke(doctor)
        coVerify(exactly = 1) { repo.setChartSharing(false) }
    }

    @Test fun `labels the patient reads`() {
        assertEquals("https://exemplo.com/prontuario/", chartPortalUrl("https://exemplo.com/"))
        assertEquals("Enfermeiro(a) · COREN-SP 123", chartCouncilLabel(ChartProfessional("1", profession = "enfermeiro", councilNumber = "123", councilState = "SP")))
        assertEquals("—", chartDateTime(null))
    }
}

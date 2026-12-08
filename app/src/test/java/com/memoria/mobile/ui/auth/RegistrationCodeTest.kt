package com.memoria.mobile.ui.auth

import com.memoria.mobile.data.ApiResult
import com.memoria.mobile.data.MemoriaRepository
import com.memoria.mobile.data.remote.User
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Cadastro em dois toques: pedir o código do WhatsApp e depois criar a conta com ele. */
@OptIn(ExperimentalCoroutinesApi::class)
class RegistrationCodeTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var repo: MemoriaRepository
    private lateinit var vm: AuthViewModel
    private var registered = 0

    @Before fun setup() {
        Dispatchers.setMain(dispatcher)
        repo = mockk(relaxed = true)
        every { repo.currentBaseUrl() } returns "https://example.test"
        coEvery { repo.requestRegistrationCode(any(), any(), any(), any(), any()) } returns ApiResult.Ok("id-1")
        coEvery {
            repo.register(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns ApiResult.Ok(User(name = "Pessoa Teste"))
        vm = AuthViewModel(repo)
    }

    @After fun teardown() { Dispatchers.resetMain() }

    private fun tap(phone: String = "45 99123-4567", code: String = "", email: String = "pessoa@example.com") {
        vm.register(
            "12345678901", "Pessoa Teste", "Senha1234", "Senha1234", email, phone, true, { registered++ },
            birthDate = "21031950", phoneCode = code,
        )
    }

    @Test fun `first tap only asks the code and says where it went`() = runTest(dispatcher) {
        tap()
        advanceUntilIdle()
        assertTrue(vm.state.value.waitingCode)
        assertEquals("(45) 99123-4567", vm.state.value.codeSentTo)
        coVerify(exactly = 0) { repo.register(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun `second tap creates the account with the id and the code`() = runTest(dispatcher) {
        tap()
        advanceUntilIdle()
        tap(code = "123 456")
        advanceUntilIdle()
        coVerify(exactly = 1) {
            repo.register(
                "12345678901", "Pessoa Teste", "Senha1234", "pessoa@example.com", "45991234567", true,
                "", "not_informed", "1950-03-21", "id-1", "123456",
            )
        }
        assertEquals(1, registered)
        assertFalse(vm.state.value.waitingCode)
    }

    @Test fun `without the six digits nothing is sent`() = runTest(dispatcher) {
        tap()
        advanceUntilIdle()
        tap(code = "123")
        advanceUntilIdle()
        assertEquals("Digite o código de 6 números que chegou no WhatsApp.", vm.state.value.error)
        coVerify(exactly = 0) { repo.register(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun `changing the phone asks a new code`() = runTest(dispatcher) {
        tap()
        advanceUntilIdle()
        tap(phone = "45 99888-7766", code = "123456")
        advanceUntilIdle()
        coVerify(exactly = 1) { repo.requestRegistrationCode(any(), any(), "45998887766", any(), any()) }
        coVerify(exactly = 0) { repo.register(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test fun `expired code goes back to asking a new one`() = runTest(dispatcher) {
        coEvery {
            repo.register(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns ApiResult.Err("Código expirado ou bloqueado. Peça um novo código.")
        tap()
        advanceUntilIdle()
        tap(code = "123456")
        advanceUntilIdle()
        assertFalse(vm.state.value.waitingCode)
        assertEquals("Código expirado ou bloqueado. Peça um novo código.", vm.state.value.error)
    }

    @Test fun `landline and missing e-mail are refused before the server`() = runTest(dispatcher) {
        tap(phone = "45 3222-1111")
        advanceUntilIdle()
        assertTrue(vm.state.value.error!!.contains("celular", ignoreCase = true))
        tap(email = "")
        advanceUntilIdle()
        assertEquals("Informe um e-mail válido. O e-mail é obrigatório.", vm.state.value.error)
        coVerify(exactly = 0) { repo.requestRegistrationCode(any(), any(), any(), any(), any()) }
    }
}

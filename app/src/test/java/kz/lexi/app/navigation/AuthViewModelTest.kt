package kz.lexi.app.navigation

import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.*
import kz.lexi.core.common.*
import kz.lexi.core.model.User
import kz.lexi.domain.repository.AuthRepository
import kz.lexi.feature.auth.*
import org.junit.*
import org.junit.Assert.*

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    private val main = StandardTestDispatcher()
    private val gate = CompletableDeferred<Unit>()
    private var calls = 0
    private var digits = 0
    private val repo = object : AuthRepository {
        override fun observeCurrentUser() = emptyFlow<User?>()
        override suspend fun signIn(email: String, password: String): AppResult<User> {
            calls++
            gate.await()
            return AppResult.Failure(NetworkError.Offline)
        }
        override suspend fun signUp(email: String, password: String): AppResult<Unit> {
            calls++
            return AppResult.Success(Unit)
        }
        override suspend fun confirmEmail(email: String, code: String): AppResult<User> {
            digits = code.length
            return AppResult.Failure(ValidationError("otp", ValidationError.Reason.INVALID_FORMAT))
        }
        override suspend fun resendCode(email: String): AppResult<Unit> {
            calls++
            return AppResult.Failure(NetworkError.RateLimited)
        }
        override suspend fun resetPassword(email: String) = AppResult.Success(Unit)
        override suspend fun finishRecovery(email: String, code: String, password: String): AppResult<Unit> {
            digits = code.length
            return AppResult.Success(Unit)
        }
        override suspend fun restoreSession() = error("unexpected")
        override suspend fun signOut(userId: UUID) = error("unexpected")
    }
    private val vm = AuthViewModel(repo)
    private fun address() = vm.submit(AuthUiAction.EmailChanged("test@example.invalid"))
    private fun secret() = UUID.randomUUID().toString().toCharArray()
    private fun code() = CharArray(8) { ('0'..'9').random() }

    @Before fun setup() = Dispatchers.setMain(main)
    @After fun clear() = Dispatchers.resetMain()

    @Test fun validationRejectsInvalidAddressAndEmptyPasswords() {
        vm.submit(AuthUiAction.SignIn(secret()))
        assertEquals("email", (vm.state.value.error as ValidationError).field)
        address()
        vm.submit(AuthUiAction.SignIn(charArrayOf()))
        assertEquals("password", (vm.state.value.error as ValidationError).field)
        vm.submit(AuthUiAction.Open(AuthStep.Register))
        vm.submit(AuthUiAction.SignUp(charArrayOf()))
        assertEquals("password", (vm.state.value.error as ValidationError).field)
        assertEquals(0, calls)
    }

    @Test fun busyLoginWipesDuplicatesAndRecoversFromOffline() {
        address()
        val first = secret()
        val duplicate = secret()
        vm.submit(AuthUiAction.SignIn(first))
        vm.submit(AuthUiAction.SignIn(duplicate))
        assertTrue(vm.state.value.loading)
        assertTrue(duplicate.all { it == '\u0000' })
        assertEquals(1, calls)
        gate.complete(Unit)
        main.scheduler.runCurrent()
        assertFalse(vm.state.value.loading)
        assertTrue(first.all { it == '\u0000' })
        assertEquals(NetworkError.Offline, vm.state.value.error)
    }

    @Test fun signupVerificationPreservesLengthAndDoesNotRetryRateLimit() {
        address()
        vm.submit(AuthUiAction.Open(AuthStep.Register))
        vm.submit(AuthUiAction.SignUp(secret()))
        assertEquals(AuthStep.Verify, vm.state.value.step)
        val otp = code()
        vm.submit(AuthUiAction.Verify(otp))
        assertEquals(8, digits)
        assertTrue(otp.all { it == '\u0000' })
        assertEquals("otp", (vm.state.value.error as ValidationError).field)
        vm.submit(AuthUiAction.Resend)
        assertEquals(1, calls)
        main.scheduler.advanceUntilIdle()
        vm.submit(AuthUiAction.Resend)
        main.scheduler.advanceUntilIdle()
        assertEquals(NetworkError.RateLimited, vm.state.value.error)
        assertEquals(2, calls)
    }

    @Test fun recoveryReturnsToLoginWithoutCreatingSession() {
        address()
        vm.submit(AuthUiAction.Open(AuthStep.Forgot))
        vm.submit(AuthUiAction.SendRecovery)
        assertEquals(AuthStep.Reset, vm.state.value.step)
        val otp = code()
        val password = secret()
        vm.submit(AuthUiAction.Reset(otp, password))
        assertEquals(8, digits)
        assertTrue((otp + password).all { it == '\u0000' })
        assertEquals(AuthStep.Login, vm.state.value.step)
        assertNotNull(vm.state.value.notice)
        assertEquals(0, calls)
    }
}

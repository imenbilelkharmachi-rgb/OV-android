package com.ovigest.feature.settings

import com.ovigest.core.common.result.AppResult
import com.ovigest.core.common.result.appError
import com.ovigest.core.domain.model.AppLanguage
import com.ovigest.core.domain.model.AppPreferences
import com.ovigest.core.domain.model.FarmCountry
import com.ovigest.core.domain.model.FarmProfile
import com.ovigest.core.domain.model.ThemeMode
import com.ovigest.core.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant

/**
 * Non-régression de l'audit Réglages :
 * - F1 : échec repository → errorKey visible, busy relâché ;
 * - F6 : valeur déjà active → AUCUNE écriture repository ;
 * - F7 : mutations sérialisées, deux toggles rapides tous deux appliqués ;
 * - F4 : profil validé/normalisé, createdAt/devise gérés par le repository ;
 * - F3/F5 : messages de succès localisés (devise, profil).
 *
 * CORRECTIF COMPILATION — FakeSettingsRepository implémente désormais TOUT le contrat
 * SettingsRepository, y compris setTaskRemindersEnabled / setTaskReminderHour (LOT
 * ASSISTANT+) : sans ces deux overrides, « Class 'FakeSettingsRepository' is not
 * abstract and does not implement abstract member » → compileDebugUnitTestKotlin échouait.
 *
 * Exécution : ./gradlew :feature:settings:testDebugUnitTest
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val mainDispatcher = StandardTestDispatcher()

    @Before fun setUp() { Dispatchers.setMain(mainDispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    /** Fake fidèle au contrat : AppResult, flux de préférences, injection d'échec. */
    private class FakeSettingsRepository : SettingsRepository {
        val prefs = MutableStateFlow(AppPreferences())
        val calls = mutableListOf<String>()
        var failNext = false
        var lastFarm: Triple<String, String?, FarmCountry>? = null

        override fun observePreferences(): Flow<AppPreferences> = prefs

        private fun outcome(tag: String): AppResult<Unit> {
            calls += tag
            if (failNext) {
                failNext = false
                return AppResult.failure(appError("unexpected", "error_unexpected"))
            }
            return AppResult.Success(Unit)
        }

        override suspend fun setLanguage(language: AppLanguage?): AppResult<Unit> {
            val r = outcome("language")
            if (r is AppResult.Success) prefs.update { it.copy(language = language) }
            return r
        }

        override suspend fun setCurrency(code: String): AppResult<Unit> {
            val r = outcome("currency")
            if (r is AppResult.Success) prefs.update { it.copy(currencyCode = code) }
            return r
        }

        override suspend fun createOrUpdateFarm(
            name: String,
            ownerName: String?,
            country: FarmCountry,
        ): AppResult<FarmProfile> {
            calls += "farm"
            if (failNext) {
                failNext = false
                return AppResult.failure(appError("unexpected", "error_unexpected"))
            }
            lastFarm = Triple(name, ownerName, country)
            val profile = FarmProfile(name, ownerName, country, Instant.EPOCH)
            prefs.update { it.copy(farm = profile) }
            return AppResult.Success(profile)
        }

        override suspend fun completeOnboarding(): AppResult<Unit> = outcome("onboarding")

        override suspend fun setHighContrast(enabled: Boolean): AppResult<Unit> {
            val r = outcome("highContrast")
            if (r is AppResult.Success) prefs.update { it.copy(highContrast = enabled) }
            return r
        }

        override suspend fun setDynamicColor(enabled: Boolean): AppResult<Unit> {
            val r = outcome("dynamicColor")
            if (r is AppResult.Success) prefs.update { it.copy(dynamicColor = enabled) }
            return r
        }

        override suspend fun setThemeMode(mode: ThemeMode): AppResult<Unit> {
            val r = outcome("themeMode")
            if (r is AppResult.Success) prefs.update { it.copy(themeMode = mode) }
            return r
        }

        override suspend fun setMilkRecordingEnabled(enabled: Boolean): AppResult<Unit> {
            val r = outcome("milk")
            if (r is AppResult.Success) prefs.update { it.copy(milkRecordingEnabled = enabled) }
            return r
        }

        override suspend fun setAutoBackupEnabled(enabled: Boolean): AppResult<Unit> {
            val r = outcome("autoBackup")
            if (r is AppResult.Success) prefs.update { it.copy(autoBackupEnabled = enabled) }
            return r
        }

        override suspend fun setAdviceEnabled(enabled: Boolean): AppResult<Unit> {
            val r = outcome("advice")
            if (r is AppResult.Success) prefs.update { it.copy(adviceEnabled = enabled) }
            return r
        }

        override suspend fun setTaskRemindersEnabled(enabled: Boolean): AppResult<Unit> {
            val r = outcome("taskReminders")
            if (r is AppResult.Success) prefs.update { it.copy(taskRemindersEnabled = enabled) }
            return r
        }

        override suspend fun setTaskReminderHour(hour: Int): AppResult<Unit> {
            val r = outcome("taskReminderHour")
            if (r is AppResult.Success) prefs.update { it.copy(taskReminderHour = hour.coerceIn(0, 23)) }
            return r
        }
    }

    /** ViewModel + collecteur actif (active le WhileSubscribed du stateIn). */
    private fun TestScope.viewModel(repo: FakeSettingsRepository): SettingsViewModel {
        val vm = SettingsViewModel(repo)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect { } }
        return vm
    }

    @Test fun preferences_areExposed_afterLoading() = runTest {
        val repo = FakeSettingsRepository()
        repo.prefs.value = AppPreferences(currencyCode = "DZD")
        val vm = viewModel(repo)
        advanceUntilIdle()
        assertEquals("DZD", vm.state.value.preferences?.currencyCode)
        assertFalse(vm.state.value.busy)
        assertNull(vm.state.value.errorKey)
    }

    @Test fun setCurrency_sameCode_isNoOp() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setCurrency("TND") // défaut AppPreferences
        advanceUntilIdle()
        assertTrue(repo.calls.isEmpty())
        assertNull(vm.state.value.messageKey)
    }

    @Test fun setCurrency_change_writesAndSignalsSuccess() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setCurrency("EUR")
        advanceUntilIdle()
        assertEquals("EUR", repo.prefs.value.currencyCode)
        assertEquals("settings_currency_changed", vm.state.value.messageKey)
        assertEquals(listOf<Any>("EUR"), vm.state.value.messageArgs)
    }

    @Test fun repositoryFailure_isSurfaced_andBusyReleased() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        repo.failNext = true
        vm.setHighContrast(true)
        advanceUntilIdle()
        assertEquals("error_unexpected", vm.state.value.errorKey)
        assertFalse(vm.state.value.busy)
        assertFalse(repo.prefs.value.highContrast)
        vm.clearError()
        assertNull(vm.state.value.errorKey)
    }

    @Test fun setLanguage_noOpThenChange() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setLanguage(null) // déjà null (système)
        advanceUntilIdle()
        assertTrue(repo.calls.isEmpty())
        vm.setLanguage(AppLanguage.ARABIC)
        advanceUntilIdle()
        assertEquals(AppLanguage.ARABIC, repo.prefs.value.language)
        assertEquals(listOf("language"), repo.calls)
    }

    @Test fun toggles_noOpWhenEqual_writeWhenDifferent() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setAutoBackupEnabled(true) // défaut true
        vm.setAdviceEnabled(true)     // défaut true
        vm.setMilkRecording(false)    // défaut false
        advanceUntilIdle()
        assertTrue(repo.calls.isEmpty())
        vm.setAdviceEnabled(false)
        vm.setMilkRecording(true)
        vm.setAutoBackupEnabled(false)
        advanceUntilIdle()
        assertEquals(listOf("advice", "milk", "autoBackup"), repo.calls)
        assertFalse(repo.prefs.value.adviceEnabled)
        assertTrue(repo.prefs.value.milkRecordingEnabled)
        assertFalse(repo.prefs.value.autoBackupEnabled)
    }

    @Test fun saveFarm_blankName_isRejectedWithoutWrite() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.saveFarm("   ", "", FarmCountry.TUNISIA)
        advanceUntilIdle()
        assertEquals("error_farm_name_required", vm.state.value.errorKey)
        assertTrue(repo.calls.isEmpty())
        assertFalse(vm.state.value.busy)
    }

    @Test fun saveFarm_valid_isNormalizedAndSignalled() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.saveFarm("  Ferme El Fellah  ", "  Ali  ", FarmCountry.MOROCCO)
        advanceUntilIdle()
        assertEquals(Triple("Ferme El Fellah", "Ali", FarmCountry.MOROCCO), repo.lastFarm)
        assertEquals("settings_farm_saved", vm.state.value.messageKey)
        assertEquals("Ferme El Fellah", vm.state.value.preferences?.farm?.name)
        assertFalse(vm.state.value.busy)
        // Responsable vide → null (jamais une chaîne vide persistée).
        vm.saveFarm("Ferme El Fellah", "   ", FarmCountry.MOROCCO)
        advanceUntilIdle()
        assertNull(repo.lastFarm?.second)
    }

    @Test fun saveFarm_repositoryFailure_isSurfaced() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        repo.failNext = true
        vm.saveFarm("Ferme", "", FarmCountry.TUNISIA)
        advanceUntilIdle()
        assertEquals("error_unexpected", vm.state.value.errorKey)
        assertFalse(vm.state.value.busy)
        assertNull(vm.state.value.preferences?.farm)
    }

    @Test fun rapidMutations_areSerialized_allApplied() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setHighContrast(true)
        vm.setDynamicColor(true)
        advanceUntilIdle()
        assertEquals(listOf("highContrast", "dynamicColor"), repo.calls)
        assertTrue(repo.prefs.value.highContrast)
        assertTrue(repo.prefs.value.dynamicColor)
        assertFalse(vm.state.value.busy)
        assertNull(vm.state.value.errorKey)
    }

    // ==================== Thème clair/sombre/automatique ====================

    @Test fun themeMode_noOpWhenEqual_writeWhenDifferent() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setThemeMode(ThemeMode.SYSTEM) // défaut SYSTEM → aucune écriture
        advanceUntilIdle()
        assertTrue(repo.calls.isEmpty())
        vm.setThemeMode(ThemeMode.DARK)
        advanceUntilIdle()
        assertEquals(listOf("themeMode"), repo.calls)
        assertEquals(ThemeMode.DARK, repo.prefs.value.themeMode)
        vm.setThemeMode(ThemeMode.DARK) // déjà actif → aucune écriture
        advanceUntilIdle()
        assertEquals(listOf("themeMode"), repo.calls)
        vm.setThemeMode(ThemeMode.LIGHT)
        advanceUntilIdle()
        assertEquals(ThemeMode.LIGHT, repo.prefs.value.themeMode)
        assertEquals(listOf("themeMode", "themeMode"), repo.calls)
    }

    @Test fun themeMode_repositoryFailure_isSurfaced() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        repo.failNext = true
        vm.setThemeMode(ThemeMode.DARK)
        advanceUntilIdle()
        assertEquals("error_unexpected", vm.state.value.errorKey)
        assertEquals(ThemeMode.SYSTEM, repo.prefs.value.themeMode)
        vm.clearError()
        assertNull(vm.state.value.errorKey)
    }

    // ==================== LOT ASSISTANT+ : rappels quotidiens ====================

    @Test fun taskReminders_noOpWhenEqual_writeWhenDifferent() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setTaskRemindersEnabled(false) // défaut false
        advanceUntilIdle()
        assertTrue(repo.calls.isEmpty())
        vm.setTaskRemindersEnabled(true)
        advanceUntilIdle()
        assertEquals(listOf("taskReminders"), repo.calls)
        assertTrue(repo.prefs.value.taskRemindersEnabled)
        vm.setTaskRemindersEnabled(true) // déjà actif → aucune écriture
        advanceUntilIdle()
        assertEquals(listOf("taskReminders"), repo.calls)
    }

    @Test fun taskReminderHour_clampedAndNoOpWhenEqual() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.setTaskReminderHour(7) // défaut 7
        advanceUntilIdle()
        assertTrue(repo.calls.isEmpty())
        vm.setTaskReminderHour(25) // borné à 23
        advanceUntilIdle()
        assertEquals(listOf("taskReminderHour"), repo.calls)
        assertEquals(23, repo.prefs.value.taskReminderHour)
        vm.setTaskReminderHour(-3) // borné à 0
        advanceUntilIdle()
        assertEquals(0, repo.prefs.value.taskReminderHour)
        assertEquals(listOf("taskReminderHour", "taskReminderHour"), repo.calls)
    }

    @Test fun taskReminders_repositoryFailure_isSurfaced() = runTest {
        val repo = FakeSettingsRepository()
        val vm = viewModel(repo)
        advanceUntilIdle()
        repo.failNext = true
        vm.setTaskRemindersEnabled(true)
        advanceUntilIdle()
        assertEquals("error_unexpected", vm.state.value.errorKey)
        assertFalse(repo.prefs.value.taskRemindersEnabled)
        assertFalse(vm.state.value.busy)
    }
}
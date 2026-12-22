package sk.tiktoklive.reader2026

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.serialization.Serializable
import sk.tiktoklive.reader2026.data.SettingsRepository
import sk.tiktoklive.reader2026.source.FakeCommentSource
import sk.tiktoklive.reader2026.source.TikTokCommentSource
import sk.tiktoklive.reader2026.tts.SpeechEngine
import sk.tiktoklive.reader2026.tts.PiperSpeech
import sk.tiktoklive.reader2026.tts.NoOpSpeech
import sk.tiktoklive.reader2026.sound.SoundPlayer
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import sk.tiktoklive.reader2026.ui.WelcomeScreen
import sk.tiktoklive.reader2026.i18n.L10n
import sk.tiktoklive.reader2026.ui.NewSettingsScreen
import sk.tiktoklive.reader2026.ui.MainScreen
import sk.tiktoklive.reader2026.ui.SettingsScreen
import sk.tiktoklive.reader2026.ui.SunsetTheme
import sk.tiktoklive.reader2026.ui.WizardScreen
import sk.tiktoklive.reader2026.auth.*
import androidx.credentials.CredentialManager
import androidx.credentials.CreatePasswordRequest
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

@Serializable object HomeRoute
@Serializable object SettingsRoute

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val crashPrefs = getSharedPreferences("crashes", MODE_PRIVATE)
        val crashCount = crashPrefs.getInt("count", 0)
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            crashPrefs.edit().putInt("count", crashCount + 1).apply()
            defaultHandler?.uncaughtException(t, e)
        }
        // Po minúte bez pádu počítadlo vynuluj
        android.os.Handler(mainLooper).postDelayed({
            crashPrefs.edit().putInt("count", 0).apply()
        }, 60_000)
        try { sk.tiktoklive.reader2026.stability.Watchdog.schedule(this) } catch (_: Throwable) {}
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            try { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) } catch (_: Throwable) {}
        }
        val appContext = applicationContext
        setContent {
            val vm: MainViewModel = viewModel(factory = object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    MainViewModel(
                        store = sk.tiktoklive.reader2026.datastore.SettingsDataStore(appContext),
                        piperSpeech = runCatching { PiperSpeech(appContext) }.getOrElse { NoOpSpeech() },
                        googleSpeech = runCatching { SpeechEngine(appContext) }.getOrElse { NoOpSpeech() },
                        soundPlayer = runCatching { SoundPlayer(appContext) }.getOrNull(),
                        onVibrate = {
                            try {
                                val vib = if (Build.VERSION.SDK_INT >= 31)
                                    (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
                                        as VibratorManager).defaultVibrator
                                else @Suppress("DEPRECATION")
                                    appContext.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                                vib.vibrate(VibrationEffect.createOneShot(120,
                                    VibrationEffect.DEFAULT_AMPLITUDE))
                            } catch (_: Throwable) {}
                        },
                        realSource = TikTokCommentSource(),
                        fakeSource = FakeCommentSource(),
                        onServiceStart = { user ->
                            try { sk.tiktoklive.reader2026.stability.Watchdog
                                .setShouldRun(appContext, true) } catch (_: Throwable) {}
                            LiveService.start(appContext, user)
                        },
                        onServiceStop = {
                            try { sk.tiktoklive.reader2026.stability.Watchdog
                                .setShouldRun(appContext, false) } catch (_: Throwable) {}
                            LiveService.stop(appContext)
                        },
                        isThermalThrottled = {
                            sk.tiktoklive.reader2026.stability.ThermalGuard
                                .isThrottled(appContext)
                        },
                        checkpointSave = { raw ->
                            try {
                                appContext.getSharedPreferences("checkpoint", MODE_PRIVATE)
                                    .edit().putString("state", raw).apply()
                            } catch (_: Throwable) {}
                        },
                        checkpointLoad = {
                            try {
                                appContext.getSharedPreferences("checkpoint", MODE_PRIVATE)
                                    .getString("state", "") ?: ""
                            } catch (_: Throwable) { "" }
                        },
                        restoreOnStart = try {
                            appContext.getSharedPreferences("watchdog", MODE_PRIVATE)
                                .getBoolean("shouldRun", false)
                        } catch (_: Throwable) { false }
                    ) as T
            })
            val state by vm.state.collectAsStateWithLifecycle()
            SunsetTheme(state.settings.theme, state.settings.fontScale) {
                // Nová privítacia obrazovka a nastavenia; základ a spojenie zo včerajšej 5.1.0.
                var step by remember { mutableStateOf(0) }
                if (step == 0) {
                    WelcomeScreen(onContinue = { step = 1 }, language = state.settings.language)
                } else if (step == 1) {
                    NewSettingsScreen(state = state,
                        onChange = { vm.updateSettings(it) },
                        onTestVoice = { vm.testTts() },
                        onSaveStart = {
                            vm.updateSettings { it.copy(wizardDone = true) }
                            step = 2
                            if (state.settings.username.isNotBlank()) vm.start()
                        })
                } else {
                val nav = rememberNavController()
                NavHost(navController = nav, startDestination = HomeRoute) {
                    composable<HomeRoute> {
                        MainScreen(
                            state = state,
                            onUsername = { name -> vm.updateSettings { it.copy(username = name) } },
                            onStartStop = {
                                if (state.conn == sk.tiktoklive.reader2026.model.ConnState.OFF ||
                                    state.conn == sk.tiktoklive.reader2026.model.ConnState.ERROR)
                                    vm.start() else vm.stop()
                            },
                            onSkip = { vm.skipCurrent() },
                            onSettings = { nav.navigate(SettingsRoute) },
                            onMute = { vm.mute10Minutes() },
                            onStandby = { vm.startStandby() },
                            onTestTts = { vm.testTts() },
                            onReconnect = { vm.reconnect() },
                            onMuteNames = { vm.toggleMuteNames() }
                        )
                    }
                    composable<SettingsRoute> {
                        SettingsScreen(
                            state = state,
                            onBack = { nav.popBackStack() },
                            onChange = { transform -> vm.updateSettings(transform) },
                            onTestVoice = {
                                vm.testTts()
                            },
                            onTestSound = { rule -> vm.testSound(rule) },
                            onAuth = { email, password, register ->
                                val cur = state.settings
                                var saved = Triple(cur.authEmail, cur.authSalt, cur.authHash)
                                val repo = LocalAuthRepository(
                                    load = { saved },
                                    save = { e, salt, hash ->
                                        saved = Triple(e, salt, hash)
                                        vm.updateSettings {
                                            it.copy(authEmail = e, authSalt = salt, authHash = hash)
                                        }
                                    })
                                val result = if (register) repo.register(email, password)
                                             else repo.login(email, password)
                                when (result) {
                                    is AuthResult.Ok -> {
                                        vm.updateSettings {
                                            it.copy(loggedInEmail = result.user.email,
                                                profileName = it.profileName.ifBlank {
                                                    result.user.email.substringBefore("@") })
                                        }
                                        L10n.t(L10n.resolve(state.settings.language), "auth_done", result.user.email)
                                    }
                                    is AuthResult.Error -> L10n.t(L10n.resolve(state.settings.language), when (result.messageSk) {
                                            "Zadaj platný email." -> "auth_email_invalid"
                                            "Heslo musí mať aspoň 6 znakov." -> "auth_password_short"
                                            "Účet ešte neexistuje, najprv sa zaregistruj." -> "auth_no_account"
                                            else -> "auth_wrong"
                                        })
                                }
                            },
                            onSavePassword = { email, password ->
                                lifecycleScope.launch {
                                    try {
                                        CredentialManager.create(this@MainActivity)
                                            .createCredential(
                                                context = this@MainActivity,
                                                request = CreatePasswordRequest(email, password))
                                    } catch (_: Throwable) {}
                                }
                            }
                        )
                    }
                }
                }
            }
        }
    }
}

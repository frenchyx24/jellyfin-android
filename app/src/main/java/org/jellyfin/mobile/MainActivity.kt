package org.jellyfin.mobile

import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Color
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.OrientationEventListener
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.jellyfin.mobile.events.ActivityEventHandler
import org.jellyfin.mobile.events.ActivityEvent
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.jellyfin.mobile.player.cast.Chromecast
import org.jellyfin.mobile.player.cast.IChromecast
import org.jellyfin.mobile.player.ui.PlayerFragment
import org.jellyfin.mobile.nflix.NflixLoginFragment
import org.jellyfin.mobile.nflix.NflixAppFragment
import org.jellyfin.mobile.nflix.music.NflixMusicService
import org.jellyfin.mobile.nflix.NflixUpdateDialog
import org.jellyfin.mobile.nflix.NflixUpdater
import org.jellyfin.mobile.ui.utils.AppTheme
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import org.jellyfin.mobile.utils.AndroidVersion
import org.jellyfin.mobile.utils.BackPressInterceptor
import org.jellyfin.mobile.utils.BluetoothPermissionHelper
import org.jellyfin.mobile.utils.Constants
import org.jellyfin.mobile.utils.PermissionRequestHelper
import org.jellyfin.mobile.utils.SmartOrientationListener
import org.jellyfin.mobile.utils.extensions.replaceFragment
import org.jellyfin.mobile.utils.isWebViewSupported
import org.jellyfin.mobile.webapp.RemotePlayerService
import org.jellyfin.mobile.webapp.WebViewFragment
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject
import org.koin.androidx.fragment.android.setupKoinFragmentFactory
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : AppCompatActivity() {
    private val activityEventHandler: ActivityEventHandler = get()
    val mainViewModel: MainViewModel by viewModel()
    val bluetoothPermissionHelper: BluetoothPermissionHelper = BluetoothPermissionHelper(this, get())
    val chromecast: IChromecast = Chromecast()
    private val permissionRequestHelper: PermissionRequestHelper by inject()
    private val nflixUpdater: NflixUpdater by inject()

    var serviceBinder: RemotePlayerService.ServiceBinder? = null
        private set
    private val serviceConnection: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(componentName: ComponentName, binder: IBinder) {
            serviceBinder = binder as? RemotePlayerService.ServiceBinder
        }

        override fun onServiceDisconnected(componentName: ComponentName) {
            serviceBinder = null
        }
    }

    private val orientationListener: OrientationEventListener by lazy { SmartOrientationListener(this) }

    /**
     * Passes back press events onto the currently visible [Fragment] if it implements the [BackPressInterceptor] interface.
     *
     * If the current fragment does not implement [BackPressInterceptor] or has decided not to intercept the event
     * (see result of [BackPressInterceptor.onInterceptBackPressed]), the topmost backstack entry will be popped.
     *
     * If there is no topmost backstack entry, the event will be passed onto the dispatcher's fallback handler.
     */
    private val onBackPressedCallback: OnBackPressedCallback.() -> Unit = callback@{
        val currentFragment = supportFragmentManager.findFragmentById(R.id.fragment_container)
        if (currentFragment is BackPressInterceptor && currentFragment.onInterceptBackPressed()) {
            // Top fragment handled back press
            return@callback
        }

        // This is the same default action as in Activity.onBackPressed
        if (!supportFragmentManager.isStateSaved && supportFragmentManager.popBackStackImmediate()) {
            // Removed fragment from back stack
            return@callback
        }

        // Let the system handle the back press
        isEnabled = false
        // Make sure that we *really* call the fallback handler
        assert(!onBackPressedDispatcher.hasEnabledCallbacks()) {
            "MainActivity should be the lowest onBackPressCallback"
        }
        onBackPressedDispatcher.onBackPressed()
        isEnabled = true // re-enable callback in case activity isn't finished
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition {
            mainViewModel.serverState.value is ServerState.Pending || mainViewModel.userState.value is UserState.Pending
        }
        setupKoinFragmentFactory()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) org.jellyfin.mobile.nflix.perf.PerfWatch.measureColdStart(this)
        setContentView(R.layout.activity_main)

        // Nflix update prompt, drawn above every screen
        addContentView(
            ComposeView(this).apply {
                setContent {
                    // Waits for the first-run tutorial to close instead of covering it.
                    AppTheme { if (!org.jellyfin.mobile.nflix.ui.tutorial.Tutorial.covering) NflixUpdateDialog(nflixUpdater) }
                }
            },
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        // Check WebView support
        if (!isWebViewSupported()) {
            AlertDialog.Builder(this).apply {
                setTitle(R.string.dialog_web_view_not_supported)
                setMessage(R.string.dialog_web_view_not_supported_message)
                setCancelable(false)
                if (AndroidVersion.isAtLeastN) {
                    setNeutralButton(R.string.dialog_button_open_settings) { _, _ ->
                        startActivity(Intent(Settings.ACTION_WEBVIEW_SETTINGS))
                        Toast.makeText(context, R.string.toast_reopen_after_change, Toast.LENGTH_LONG).show()
                        finishAfterTransition()
                    }
                }
                setNegativeButton(R.string.dialog_button_close_app) { _, _ ->
                    finishAfterTransition()
                }
            }.show()
            return
        }

        // Bind player service
        bindService(Intent(this, RemotePlayerService::class.java), serviceConnection, Service.BIND_AUTO_CREATE)

        // Subscribe to activity events
        with(activityEventHandler) { subscribe() }

        // Mira Connect may ask Nflix to sign in right away
        handleMiraIntent(intent)

        // Load UI: native Nflix login until a session exists, then the library
        lifecycleScope.launch {
            combine(mainViewModel.serverState, mainViewModel.userState, mainViewModel.webMode) { server, user, web -> Triple(server, user, web) }
                .collectLatest { (server, user, web) ->
                    lifecycle.withStarted {
                        handleState(server, user, web)
                    }
                }
        }

        // Handle back presses
        onBackPressedDispatcher.addCallback(this, onBackPressed = onBackPressedCallback)

        // Setup Chromecast
        chromecast.initializePlugin(this)
    }

    override fun onStart() {
        super.onStart()
        orientationListener.enable()
        lifecycleScope.launch { nflixUpdater.check() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleMiraIntent(intent)
    }

    private fun handleMiraIntent(intent: Intent?) {
        org.jellyfin.mobile.nflix.tv.TvLink.fromUri(intent?.data)?.let { request ->
            intent?.data = null
            org.jellyfin.mobile.nflix.tv.TvLink.propose(request)
        }
        val alerts = org.jellyfin.mobile.nflix.alerts.NflixAlerts
        val openItem = intent?.getStringExtra(alerts.EXTRA_OPEN_ITEM)
        val playItem = intent?.getBooleanExtra(alerts.EXTRA_PLAY_ITEM, false) == true
        intent?.removeExtra(alerts.EXTRA_OPEN_ITEM)
        intent?.removeExtra(alerts.EXTRA_PLAY_ITEM)
        openItem?.takeIf(alerts::isJellyfinId)?.let { id ->
            mainViewModel.requestOpenItem(id)
            if (playItem) {
                val uuid = id.toUUIDOrNull()
                if (uuid != null) {
                    activityEventHandler.emit(
                        ActivityEvent.LaunchNativePlayer(
                            PlayOptions(
                                ids = listOf(uuid),
                                mediaSourceId = null,
                                startIndex = 0,
                                startPosition = null,
                                audioStreamIndex = null,
                                subtitleStreamIndex = null,
                                playFromDownloads = false,
                            ),
                        ),
                    )
                }
            }
        }
        if (intent?.getBooleanExtra(NflixMusicService.EXTRA_OPEN_PLAYER, false) == true) {
            intent.removeExtra(NflixMusicService.EXTRA_OPEN_PLAYER)
            mainViewModel.requestOpenPlayer()
        }
        if (intent?.getBooleanExtra(NflixLoginFragment.EXTRA_MIRA_LOGIN, false) == true) {
            intent.removeExtra(NflixLoginFragment.EXTRA_MIRA_LOGIN)
            if (mainViewModel.userState.value !is UserState.Available) mainViewModel.requestMiraLogin()
        }
    }

    private fun handleState(server: ServerState, user: UserState, web: Boolean) {
        with(supportFragmentManager) {
            val currentFragment = findFragmentById(R.id.fragment_container)
            when {
                server is ServerState.Pending || user is UserState.Pending -> {
                    // Splash screen is still visible
                }
                server is ServerState.Available && user is UserState.Available && !web -> {
                    if (currentFragment !is NflixAppFragment) replaceFragment<NflixAppFragment>()
                }
                server is ServerState.Available && user is UserState.Available -> {
                    if (currentFragment !is WebViewFragment || currentFragment.server != server.server) {
                        replaceFragment<WebViewFragment>(
                            Bundle().apply {
                                putParcelable(Constants.FRAGMENT_WEB_VIEW_EXTRA_SERVER, server.server)
                            },
                        )
                    }
                }
                else -> {
                    if (currentFragment !is NflixLoginFragment) {
                        replaceFragment<NflixLoginFragment>()
                    }
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        permissionRequestHelper.handleRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    override fun onSupportNavigateUp(): Boolean {
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        for (fragment in supportFragmentManager.fragments) {
            if (fragment is PlayerFragment && fragment.isVisible) {
                fragment.onUserLeaveHint()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        orientationListener.disable()
    }

    override fun onDestroy() {
        unbindService(serviceConnection)
        chromecast.destroy()
        super.onDestroy()
    }
}

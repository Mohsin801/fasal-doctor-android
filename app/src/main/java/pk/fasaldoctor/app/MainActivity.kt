package pk.fasaldoctor.app

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.IdRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.databinding.ActivityMainBinding

/**
 * Single activity hosting every screen through the Navigation Component.
 *
 * Startup: the splash screen stays up until [MainViewModel] knows whether onboarding is done,
 * then the nav graph is set with the matching start destination.
 *
 * Edge-to-edge insets: each screen's AppBarLayout pads for the status bar and the
 * BottomNavigationView pads for the navigation bar; this activity only pads left/right
 * (landscape, display cutouts). Screens without the bottom bar pad the bottom themselves.
 * While the keyboard is open the bottom bar is hidden (the keyboard would cover it anyway).
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()
    private var onTopLevelDestination = false
    private var keyboardOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        splashScreen.setKeepOnScreenCondition { viewModel.startDestination.value == null }
        splashScreen.setOnExitAnimationListener { provider ->
            provider.view.animate()
                .alpha(0f)
                .setDuration(SPLASH_FADE_MS)
                .withEndAction { provider.remove() }
                .start()
        }

        applyHorizontalInsets()
        setupNavigation()
    }

    /** Switches to a bottom-nav tab (e.g. Home's quick scan opens the Scan tab), keeping its back stack. */
    fun selectTab(@IdRes destinationId: Int) {
        binding.bottomNav.selectedItemId = destinationId
    }

    private fun setupNavigation() {
        val navHost =
            supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        val navController = navHost.navController

        // Menu item ids match destination ids, so each tab keeps its own back stack.
        binding.bottomNav.setupWithNavController(navController)

        // Onboarding and detail screens hide the bottom bar.
        navController.addOnDestinationChangedListener { _, destination, _ ->
            onTopLevelDestination = destination.id in TOP_LEVEL_DESTINATIONS
            updateBottomNavVisibility()
        }

        // Runs synchronously when the start destination is already known (e.g. after a
        // language or theme change recreated the activity), so the back stack restores at once.
        lifecycleScope.launch {
            val start = viewModel.startDestination.filterNotNull().first()
            setGraph(navController, start)
        }
    }

    private fun setGraph(navController: NavController, startDestination: Int) {
        val graph = navController.navInflater.inflate(R.navigation.nav_graph)
        graph.setStartDestination(startDestination)
        navController.graph = graph
    }

    private fun applyHorizontalInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(left = bars.left, right = bars.right)
            // The keyboard covers the bottom bar anyway; hiding it lets the assistant's input sit on the keyboard.
            keyboardOpen = insets.isVisible(WindowInsetsCompat.Type.ime())
            updateBottomNavVisibility()
            insets
        }
    }

    private fun updateBottomNavVisibility() {
        binding.bottomNav.isVisible = onTopLevelDestination && !keyboardOpen
    }

    private companion object {
        const val SPLASH_FADE_MS = 250L

        val TOP_LEVEL_DESTINATIONS = setOf(
            R.id.homeFragment,
            R.id.scanFragment,
            R.id.historyFragment,
            R.id.assistantFragment,
            R.id.profileFragment,
        )
    }
}

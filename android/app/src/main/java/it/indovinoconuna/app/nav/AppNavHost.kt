package it.indovinoconuna.app.nav

import android.content.Context
import android.content.Intent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import it.indovinoconuna.app.LicensesScreen
import it.indovinoconuna.app.classic.ClassicScreen
import it.indovinoconuna.app.home.HomeScreen
import it.indovinoconuna.app.party.host.HostScreen
import it.indovinoconuna.app.party.player.PlayerScreen
import it.indovinoconuna.app.party.screen.ReceiverScreen
import it.indovinoconuna.app.ui.LocalWindow

private class ControllerNavigator(
    private val controller: NavHostController,
    private val context: Context,
    private val isTv: Boolean,
) : AppNavigator {
    override val canOpenLinks: Boolean get() = !isTv

    override fun open(route: Route) {
        when (val target = route.forDevice(isTv)) {
            Route.Home -> home()
            else -> controller.navigate(target) { launchSingleTop = true }
        }
    }

    /** Un link va sempre sopra la Home, così Indietro non torna in una partita lasciata a metà. */
    fun openLink(route: Route) {
        val target = route.forDevice(isTv)
        if (target == Route.Home) return home()
        if (controller.currentBackStackEntry?.route() == target) return
        controller.navigate(target) { popUpTo(Route.Home) }
    }

    override fun back() {
        // Due pressioni ravvicinate non devono svuotare la pila e lasciare lo schermo vuoto.
        if (controller.previousBackStackEntry != null) controller.popBackStack()
    }

    override fun home() {
        controller.popBackStack(Route.Home, inclusive = false)
    }

    override fun openUrl(url: String) {
        if (canOpenLinks) start(Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    override fun share(text: String) {
        if (isTv) return
        start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
    }

    /** Un dispositivo senza browser o senza app per condividere non deve far chiudere il gioco. */
    private fun start(intent: Intent) {
        runCatching { context.startActivity(intent) }
    }
}

private fun NavBackStackEntry.route(): Route? = when {
    destination.hasRoute<Route.Home>() -> Route.Home
    destination.hasRoute<Route.Classic>() -> Route.Classic
    destination.hasRoute<Route.PartyHost>() -> Route.PartyHost
    destination.hasRoute<Route.PartyPlay>() -> toRoute<Route.PartyPlay>()
    destination.hasRoute<Route.PartyScreen>() -> toRoute<Route.PartyScreen>()
    destination.hasRoute<Route.Licenses>() -> Route.Licenses
    else -> null
}

/** [link] è la pagina chiesta da un link esterno; [onLinkOpened] va chiamato una volta aperta. */
@Composable
fun AppNavHost(link: Route?, onLinkOpened: () -> Unit) {
    val context = LocalContext.current
    val isTv = LocalWindow.current.isTv
    val controller = rememberNavController()
    val nav = remember(controller, context, isTv) { ControllerNavigator(controller, context, isTv) }
    // Niente dissolvenze tra schermate: sarebbero due strati trasparenti a tutto schermo.
    NavHost(
        controller,
        startDestination = Route.Home,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None },
    ) {
        composable<Route.Home> { HomeScreen(nav) }
        composable<Route.Classic> {
            // Ultima difesa: sulla TV queste due pagine non si aprono nemmeno da una pila ripristinata.
            if (isTv) LaunchedEffect(Unit) { nav.home() } else ClassicScreen(nav)
        }
        composable<Route.PartyHost> { HostScreen(nav) }
        composable<Route.PartyPlay> {
            if (isTv) LaunchedEffect(Unit) { nav.home() } else PlayerScreen(it.toRoute<Route.PartyPlay>().code, nav)
        }
        composable<Route.PartyScreen> { ReceiverScreen(it.toRoute<Route.PartyScreen>().code, nav) }
        composable<Route.Licenses> { LicensesScreen(nav) }
    }
    LaunchedEffect(link, nav) {
        if (link != null) {
            nav.openLink(link)
            onLinkOpened()
        }
    }
}

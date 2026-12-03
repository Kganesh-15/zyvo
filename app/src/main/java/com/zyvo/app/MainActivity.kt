package com.zyvo.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.razorpay.Checkout
import com.razorpay.PaymentData
import com.razorpay.PaymentResultWithDataListener
import org.json.JSONObject

private val ZyvoLightBackground = Color(0xFFF4F6FC)
internal val ZyvoBackground: Color
    @Composable get() = MaterialTheme.colorScheme.background
internal val ZyvoPanel: Color
    @Composable get() = MaterialTheme.colorScheme.surface
internal val ZyvoPanelLight: Color
    @Composable get() = MaterialTheme.colorScheme.surfaceVariant
internal val ZyvoPurple: Color
    @Composable get() = MaterialTheme.colorScheme.primary
internal val ZyvoBlue: Color
    @Composable get() = MaterialTheme.colorScheme.secondary
internal val ZyvoPink = Color(0xFFEF5485)
internal val ZyvoGold = Color(0xFFD89016)
internal val ZyvoMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
internal val ZyvoTextPrimary: Color
    @Composable get() = MaterialTheme.colorScheme.onBackground
internal val ZyvoBorder: Color
    @Composable get() = MaterialTheme.colorScheme.outlineVariant

private val ZyvoTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold)
)

internal enum class ZyvoPage(val title: String) {
    Welcome("Welcome"),
    Home("Home"),
    Explore("Explore"),
    ExploreCategory("Category"),
    Search("Search"),
    Videos("ZyvoPlay"),
    WatchHistory("Watch History"),
    Playlists("Playlists"),
    CreatorAnalytics("Creator Analytics"),
    Subscriptions("Subscriptions"),
    Workspace("Workspace"),
    Social("ZyvoVibe"),
    AiTools("AI Tools"),
    Editor("Zyvo Studio"),
    Music("Music Studio"),
    Office("Zyvo Office"),
    Education("Education"),
    Jobs("Jobs & Career"),
    Shopping("Zyvo Market"),
    Library("Library"),
    Notifications("Notifications"),
    Profile("Profile"),
    AboutDeveloper("About the Developer"),
    More("More")
}

internal data class ZyvoPaymentResult(val paymentId: String, val razorpayOrderId: String, val signature: String)

class MainActivity : ComponentActivity(), PaymentResultWithDataListener {
    private var checkoutCallback: ((Result<ZyvoPaymentResult>) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = ZyvoLightBackground.toArgb()
        window.navigationBarColor = ZyvoLightBackground.toArgb()
        Checkout.preload(applicationContext)
        setContent { ZyvoApp(this@MainActivity) }
    }

    internal fun startCheckout(
        order: ZyvoCheckoutOrder,
        api: ZyvoApiClient,
        token: String,
        onComplete: (Result<ZyvoMarketOrder>) -> Unit
    ) {
        if (checkoutCallback != null) {
            onComplete(Result.failure(IllegalStateException("A payment is already in progress.")))
            return
        }
        checkoutCallback = { paymentResult ->
            paymentResult.fold(
                onSuccess = { payment ->
                    if (payment.razorpayOrderId != order.razorpayOrderId) {
                        onComplete(Result.failure(IllegalStateException("Razorpay returned a different order.")))
                    } else {
                        api.verifyCheckout(
                            token,
                            order.id,
                            payment.paymentId,
                            payment.razorpayOrderId,
                            payment.signature,
                            onComplete
                        )
                    }
                },
                onFailure = { onComplete(Result.failure(it)) }
            )
        }
        try {
            val checkout = Checkout()
            checkout.setKeyID(order.keyId)
            val options = JSONObject()
                .put("name", "Zyvo")
                .put("description", "Zyvo Market purchase")
                .put("order_id", order.razorpayOrderId)
                .put("currency", order.currency)
                .put("amount", order.amountMinor)
                .put("theme.color", "#8A32FF")
                .put("retry", JSONObject().put("enabled", true).put("max_count", 3))
            checkout.open(this, options)
        } catch (error: Exception) {
            checkoutCallback = null
            onComplete(Result.failure(error))
        }
    }

    override fun onPaymentSuccess(paymentId: String?, paymentData: PaymentData) {
        val callback = checkoutCallback
        checkoutCallback = null
        val orderId = paymentData.orderId
        val signature = paymentData.signature
        if (callback == null) return
        if (paymentId.isNullOrBlank() || orderId.isNullOrBlank() || signature.isNullOrBlank()) {
            callback(Result.failure(IllegalStateException("Razorpay returned incomplete payment details.")))
            return
        }
        callback(Result.success(ZyvoPaymentResult(paymentId, orderId, signature)))
    }

    override fun onPaymentError(errorCode: Int, response: String?, paymentData: PaymentData) {
        val callback = checkoutCallback
        checkoutCallback = null
        callback?.invoke(
            Result.failure(
                IllegalStateException(
                    if (errorCode == Checkout.PAYMENT_CANCELED) "Payment cancelled."
                    else response?.takeIf { it.isNotBlank() } ?: "Razorpay payment could not be completed."
                )
            )
        )
    }
}

@Composable
private fun ZyvoApp(activity: MainActivity) {
    val context = LocalContext.current
    val preferences = remember {
        context.getSharedPreferences("zyvo_preferences", Context.MODE_PRIVATE)
    }
    var nightMode by remember { mutableStateOf(preferences.getBoolean("night_mode", false)) }
    val colorScheme = if (nightMode) {
        darkColorScheme(
            primary = Color(0xFFB6A4FF),
            onPrimary = Color(0xFF211044),
            secondary = Color(0xFF8FBBFF),
            background = Color(0xFF121318),
            onBackground = Color(0xFFF1F2F7),
            surface = Color(0xFF1B1D24),
            onSurface = Color(0xFFF1F2F7),
            surfaceVariant = Color(0xFF292C35),
            onSurfaceVariant = Color(0xFFB4B8C5),
            outlineVariant = Color(0xFF3A3E49)
        )
    } else {
        lightColorScheme(
            primary = Color(0xFF6949F5),
            onPrimary = Color.White,
            secondary = Color(0xFF2878E8),
            background = Color(0xFFF4F6FC),
            onBackground = Color(0xFF20263A),
            surface = Color.White,
            onSurface = Color(0xFF20263A),
            surfaceVariant = Color(0xFFE9EDFA),
            onSurfaceVariant = Color(0xFF697386),
            outlineVariant = Color(0xFFDDE3EF)
        )
    }
    SideEffect {
        val systemBarColor = if (nightMode) Color(0xFF121318) else ZyvoLightBackground
        activity.window.statusBarColor = systemBarColor.toArgb()
        activity.window.navigationBarColor = systemBarColor.toArgb()
        activity.window.decorView.systemUiVisibility = if (nightMode) {
            0
        } else {
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }
    MaterialTheme(colorScheme = colorScheme, typography = ZyvoTypography) {
        ZyvoAppContent(
            activity = activity,
            preferences = context.getSharedPreferences("zyvo_session", Context.MODE_PRIVATE),
            nightMode = nightMode,
            onNightModeChanged = { enabled ->
                nightMode = enabled
                preferences.edit().putBoolean("night_mode", enabled).apply()
            }
        )
    }
}

@Composable
private fun ZyvoAppContent(
    activity: MainActivity,
    preferences: SharedPreferences,
    nightMode: Boolean,
    onNightModeChanged: (Boolean) -> Unit
) {
    var page by remember { mutableStateOf(ZyvoPage.Welcome) }
    var selectedExploreCategory by remember { mutableStateOf<ZyvoCategory?>(null) }
    val context = LocalContext.current
    val api = remember { ZyvoApiClient() }
    var authMode by remember { mutableStateOf<ZyvoAuthMode?>(null) }
    var token by remember { mutableStateOf<String?>(null) }
    var user by remember { mutableStateOf<ZyvoUser?>(null) }
    var authLoading by remember { mutableStateOf(false) }
    var restoringSession by remember { mutableStateOf(true) }
    var authError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val savedToken = preferences.getString("token", null)
        if (savedToken == null) {
            restoringSession = false
        } else {
            api.currentUser(savedToken) { result ->
                result.fold(
                    onSuccess = { currentUser ->
                        token = savedToken
                        user = currentUser
                        page = ZyvoPage.Home
                    },
                    onFailure = {
                        preferences.edit().remove("token").apply()
                        authError = "Your session expired. Please sign in again."
                    }
                )
                restoringSession = false
            }
        }
    }

    val navigate: (ZyvoPage) -> Unit = {
        page = it
        if (it != ZyvoPage.ExploreCategory) selectedExploreCategory = null
    }

    if (restoringSession) {
        Box(
            modifier = Modifier.fillMaxSize().background(ZyvoBackground),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = ZyvoBlue)
        }
    } else if (token == null) {
        if (authMode == null) {
            WelcomeScreen(
                onGetStarted = {
                    authError = null
                    authMode = ZyvoAuthMode.Register
                },
                onSignIn = {
                    authError = null
                    authMode = ZyvoAuthMode.SignIn
                }
            )
        } else {
            val selectedAuthMode = authMode ?: ZyvoAuthMode.SignIn
            ZyvoAuthScreen(
                mode = selectedAuthMode,
                loading = authLoading,
                error = authError,
                onSubmit = { usernameOrEmail, email, displayName, password ->
                    authLoading = true
                    authError = null
                    val complete: (Result<ZyvoSession>) -> Unit = { result ->
                        result.fold(
                            onSuccess = { session ->
                                preferences.edit().putString("token", session.token).apply()
                                token = session.token
                                user = session.user
                                page = ZyvoPage.Home
                                authMode = null
                            },
                            onFailure = { error ->
                                authError = error.message ?: "Unable to connect to the Zyvo server."
                            }
                        )
                        authLoading = false
                    }
                    if (selectedAuthMode == ZyvoAuthMode.Register) {
                        api.register(usernameOrEmail, email, displayName, password, complete)
                    } else {
                        api.login(usernameOrEmail, password, complete)
                    }
                },
                onSwitchMode = {
                    authError = null
                    authMode = if (selectedAuthMode == ZyvoAuthMode.Register) {
                        ZyvoAuthMode.SignIn
                    } else {
                        ZyvoAuthMode.Register
                    }
                }
            )
        }
    } else {
        val activeToken = token ?: error("An authenticated screen requires a session token.")
        Scaffold(
            containerColor = ZyvoBackground,
            bottomBar = {
                ZyvoBottomBar(current = page, onNavigate = navigate)
            }
        ) { insets ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(ZyvoBackground)
                    .padding(insets),
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                ZyvoTopBar(
                    title = if (page == ZyvoPage.ExploreCategory) selectedExploreCategory?.title ?: "Explore" else page.title,
                    showBack = page !in setOf(
                        ZyvoPage.Home,
                        ZyvoPage.Explore,
                        ZyvoPage.Videos,
                        ZyvoPage.Editor,
                        ZyvoPage.Library,
                        ZyvoPage.Profile
                    ),
                    onBack = { navigate(ZyvoPage.Explore) },
                    onSearch = { navigate(ZyvoPage.Search) },
                    onNotifications = { navigate(ZyvoPage.Notifications) },
                    onProfile = { navigate(ZyvoPage.Profile) }
                )
                when (page) {
                    ZyvoPage.Home -> ZyvoFeedScreen(api, activeToken, "post", false)
                    ZyvoPage.Explore -> ZyvoExploreHubScreen(
                        onOpenCategory = { category ->
                            selectedExploreCategory = category
                            page = ZyvoPage.ExploreCategory
                        },
                        onSearch = { navigate(ZyvoPage.Search) },
                        onWatch = { navigate(ZyvoPage.Videos) },
                        onCreate = { navigate(ZyvoPage.Editor) },
                        onMore = { navigate(ZyvoPage.More) }
                    )
                    ZyvoPage.ExploreCategory -> {
                        val category = selectedExploreCategory
                        if (category == null) {
                            ZyvoExploreHubScreen(
                                onOpenCategory = { selectedExploreCategory = it; page = ZyvoPage.ExploreCategory },
                                onSearch = { navigate(ZyvoPage.Search) },
                                onWatch = { navigate(ZyvoPage.Videos) },
                                onCreate = { navigate(ZyvoPage.Editor) },
                                onMore = { navigate(ZyvoPage.More) }
                            )
                        } else {
                            ZyvoExploreCategoryScreen(
                                api = api,
                                token = activeToken,
                                category = category,
                                onOpenCategory = { selectedExploreCategory = it },
                                onCreate = { navigate(ZyvoPage.Editor) }
                            )
                        }
                    }
                    ZyvoPage.Search -> ZyvoSearchScreen(api, activeToken)
                    ZyvoPage.Videos,
                    ZyvoPage.WatchHistory,
                    ZyvoPage.Playlists,
                    ZyvoPage.CreatorAnalytics -> ZyvoWatchScreen(api, activeToken, page, navigate)
                    ZyvoPage.Social -> ZyvoFeedScreen(api, activeToken, "post", true)
                    ZyvoPage.AiTools -> ZyvoAiScreen(context, api, activeToken)
                    ZyvoPage.Editor -> ZyvoCreateScreen(context, api, activeToken) { isVideo ->
                        navigate(if (isVideo) ZyvoPage.Videos else ZyvoPage.Social)
                    }
                    ZyvoPage.Music -> ZyvoMusicScreen(context, api, activeToken)
                    ZyvoPage.Office -> ZyvoOfficeScreen(context)
                    ZyvoPage.Education -> ZyvoEducationScreen(api, activeToken) { order, complete ->
                        activity.startCheckout(order, api, activeToken, complete)
                    }
                    ZyvoPage.Jobs -> ZyvoJobsScreen(api, activeToken)
                    ZyvoPage.Shopping -> ZyvoMarketScreen(api, activeToken) { order, complete ->
                        activity.startCheckout(order, api, activeToken, complete)
                    }
                    ZyvoPage.Library -> ZyvoSavedPostsScreen(api, activeToken)
                    ZyvoPage.Workspace -> ZyvoWorkspaceScreen(api, activeToken)
                    ZyvoPage.Subscriptions -> ZyvoSubscriptionsScreen(api, activeToken)
                    ZyvoPage.Notifications -> ZyvoNotificationsScreen(api, activeToken)
                    ZyvoPage.AboutDeveloper -> ZyvoDeveloperScreen()
                    ZyvoPage.Profile -> ProfileScreen(
                        navigate = navigate,
                        user = user,
                        api = api,
                        token = activeToken,
                        onSignOut = {
                            authError = null
                            authLoading = true
                            api.logout(activeToken) { result ->
                                result.fold(
                                    onSuccess = {
                                        preferences.edit().remove("token").apply()
                                        token = null
                                        user = null
                                        page = ZyvoPage.Welcome
                                    },
                                    onFailure = { error ->
                                        authError = error.message ?: "Unable to sign out."
                                    }
                                )
                                authLoading = false
                            }
                        },
                        signOutError = authError,
                        signingOut = authLoading,
                        onProfileUpdated = { user = it }
                    )
                    ZyvoPage.More -> MoreScreen(
                        navigate = navigate,
                        nightMode = nightMode,
                        onNightModeChanged = onNightModeChanged
                    )
                    ZyvoPage.Welcome -> Unit
                }
            }
        }
    }
}

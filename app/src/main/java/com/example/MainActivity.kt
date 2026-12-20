package com.example

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.credentials.CredentialManager
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ads.AdCreative
import com.example.ads.AdPreloadManager
import com.example.ads.AdScheduleController
import com.example.data.firebase.StreamTubeRepository
import com.example.data.model.ChannelProfile
import com.example.data.model.LibraryEntryType
import com.example.data.model.SocialMediaLinkHelper
import com.example.data.model.VideoPost
import com.example.data.model.VideoType
import com.example.data.model.YouTubeLinkParser
import com.example.data.offline.OfflineDownloadManager
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.signOutUser
import com.example.ui.auth.verifyActiveSessionOrClear
import com.example.data.tv.TvChannelCatalog
import com.example.data.tv.TvChannelItem
import com.example.ui.components.AdWebViewWarmPool
import com.example.ui.components.CommentsBottomSheet
import com.example.ui.components.DownloadQualityBottomSheet
import com.example.ui.components.LaunchSplashOverlay
import com.example.ui.components.LinkYouTubeChannelDialog
import com.example.ui.components.LiveStreamingAdDock
import com.example.ui.components.LiveTvPlayerOverlay
import com.example.ui.components.LocalBottomLiveDockActive
import com.example.ui.components.LocalTopLiveAdActive
import com.example.ui.components.ShareReceiverDownloadSheet
import com.example.ui.components.SponsoredAdOverlayDialog
import com.example.ui.components.StreamTubeBottomBar
import com.example.ui.components.TutorialGuideDialog
import com.example.ui.components.TvChannelsFullDirectoryDialog
import com.example.ui.components.VideoOptionsSheet
import com.example.ui.components.YouTubeOfflineBottomBar
import com.example.ui.components.YouTubeWebPlayerPool
import com.example.ui.components.shouldUseNonBlockingLiveAdOverlay
import com.example.ui.screens.ChannelScreen
import com.example.ui.screens.DownloadsFolderScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.NotificationsScreen
import com.example.ui.screens.PlaylistDetailScreen
import com.example.ui.screens.PublishLinkScreen
import com.example.ui.screens.PublishMode
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ShortsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.screens.VideoPlayerScreen
import com.example.ui.screens.YouScreen
import com.example.ui.theme.StreamTubeTheme
import com.example.ui.theme.YtBackground
import com.example.ui.viewmodel.MainTab
import com.example.ui.viewmodel.PlaylistFilter
import com.example.ui.viewmodel.SecondaryDestination
import com.example.ui.viewmodel.StreamTubeViewModel
import com.example.ui.viewmodel.UiState
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.example.player.AudioPlayerUiState
import com.example.player.StreamTubeAudioController
import com.example.player.StreamTubeAudioService
import com.example.player.resolveAdjacentTrackIndex
import com.example.ui.theme.YtDivider
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import com.example.ui.viewmodel.resolveUnreadNotificationCount
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : ComponentActivity() {
    private val _pendingSharedLink = MutableStateFlow<String?>(null)
    private val _pendingViewLink = MutableStateFlow<String?>(null)
    private val _pendingOpenAudioPlayer = MutableStateFlow(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferHighRefreshRate()
        captureIncomingShareIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color(0xFF0F0F0F).toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color(0xFF0F0F0F).toArgb()),
        )
        setContent {
            StreamTubeTheme(darkTheme = true) {
                AppContent(
                    pendingSharedLinkFlow = _pendingSharedLink.asStateFlow(),
                    onConsumeSharedLink = { _pendingSharedLink.value = null },
                    pendingViewLinkFlow = _pendingViewLink.asStateFlow(),
                    onConsumeViewLink = { _pendingViewLink.value = null },
                    pendingOpenAudioFlow = _pendingOpenAudioPlayer.asStateFlow(),
                    onConsumeOpenAudio = { _pendingOpenAudioPlayer.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureIncomingShareIntent(intent)
    }

    private fun captureIncomingShareIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(StreamTubeAudioService.EXTRA_OPEN_AUDIO_PLAYER, false) ||
            intent.dataString == "streamtube://audio"
        ) {
            _pendingOpenAudioPlayer.value = true
            return
        }
        val candidates = buildList {
            when (intent.action) {
                Intent.ACTION_SEND -> {
                    intent.getStringExtra(Intent.EXTRA_TEXT)?.let(::add)
                    intent.getStringExtra(Intent.EXTRA_HTML_TEXT)?.let(::add)
                    intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let(::add)
                    intent.clipData?.let { clip ->
                        for (i in 0 until clip.itemCount) {
                            val item = clip.getItemAt(i)
                            item.coerceToText(this@MainActivity)?.toString()?.let(::add)
                            item.uri?.toString()?.let(::add)
                        }
                    }
                }
                Intent.ACTION_VIEW -> {
                    intent.dataString?.let(::add)
                    intent.clipData?.let { clip ->
                        for (i in 0 until clip.itemCount) {
                            val item = clip.getItemAt(i)
                            item.uri?.toString()?.let(::add)
                            item.coerceToText(this@MainActivity)?.toString()?.let(::add)
                        }
                    }
                }
            }
        }
        val extractedCandidates = candidates
            .asSequence()
            .map { SocialMediaLinkHelper.extractOrCleanUrl(it) }
            .filter { SocialMediaLinkHelper.isValidHttpUrl(it) }
            .toList()
        val extracted = extractedCandidates.firstOrNull { SocialMediaLinkHelper.isValidYouTubeUrl(it) }
            ?: extractedCandidates.firstOrNull()
            ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            _pendingViewLink.value = extracted
        } else {
            _pendingSharedLink.value = extracted
        }
    }

    private fun preferHighRefreshRate() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            val activeDisplay = display ?: return
            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
                ?: return
            if (bestMode.modeId != currentMode.modeId) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                }
            }
        }
    }
}

@Composable
fun AppContent(
    pendingSharedLinkFlow: StateFlow<String?> = remember { MutableStateFlow(null) },
    onConsumeSharedLink: () -> Unit = {},
    pendingViewLinkFlow: StateFlow<String?> = remember { MutableStateFlow(null) },
    onConsumeViewLink: () -> Unit = {},
    pendingOpenAudioFlow: StateFlow<Boolean> = remember { MutableStateFlow(false) },
    onConsumeOpenAudio: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
    var justSignedOut by remember { mutableStateOf(false) }
    var showAuthModal by remember { mutableStateOf(false) }
    var authPromptReason by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) {
                showAuthModal = false
                authPromptReason = null
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(justSignedOut) {
        if (justSignedOut) return@LaunchedEffect
        val existing = Firebase.auth.currentUser
        if (existing != null) {
            currentUser = verifyActiveSessionOrClear(credentialManager)
        } else {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope,
            )
        }
    }

    val appInstance = context.applicationContext as? StreamTubeApplication
    val sharedDownloadManager = remember(appInstance, context) {
        appInstance?.offlineDownloadManager ?: OfflineDownloadManager(context.applicationContext)
    }
    val isOnlineAuth by sharedDownloadManager.isOnlineFlow.collectAsStateWithLifecycle()
    val pendingSharedLink by pendingSharedLinkFlow.collectAsStateWithLifecycle()
    val pendingViewLink by pendingViewLinkFlow.collectAsStateWithLifecycle()
    val pendingOpenAudio by pendingOpenAudioFlow.collectAsStateWithLifecycle()

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, sharedDownloadManager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                sharedDownloadManager.refreshNetworkState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showLaunchSplash by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (showLaunchSplash) {
            kotlinx.coroutines.delay(if (pendingSharedLink != null || pendingViewLink != null || pendingOpenAudio) 250L else 1150L)
            showLaunchSplash = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        val user = currentUser
        val shellKey = user?.uid ?: "guest"
        key(shellKey) {
            StreamTubeAuthenticatedShell(
                currentUserId = user?.uid.orEmpty(),
                firebaseUser = user,
                isSignedIn = user != null,
                pendingSharedUrl = pendingSharedLink,
                pendingViewUrl = pendingViewLink,
                pendingOpenAudio = pendingOpenAudio,
                isLaunchSplashVisible = showLaunchSplash,
                onConsumeSharedUrl = onConsumeSharedLink,
                onConsumeViewUrl = onConsumeViewLink,
                onConsumeOpenAudio = onConsumeOpenAudio,
                onOpenAuthModal = { reason ->
                    authPromptReason = reason
                    showAuthModal = true
                },
                onSignOut = {
                    justSignedOut = true
                    signOutUser(
                        credentialManager = credentialManager,
                        scope = scope,
                        onSignOutComplete = { currentUser = null },
                    )
                },
            )
        }

        if (showAuthModal) {
            AuthScreen(
                onAuthSuccess = {
                    justSignedOut = false
                    currentUser = Firebase.auth.currentUser
                    showAuthModal = false
                    authPromptReason = null
                },
                isOnline = isOnlineAuth,
                onRetryConnectivity = { sharedDownloadManager.refreshNetworkState() },
                onSkipOrClose = {
                    showAuthModal = false
                    authPromptReason = null
                },
                promptReason = authPromptReason,
            )
        }

        LaunchSplashOverlay(visible = showLaunchSplash)
    }
}

@Composable
private fun StreamTubeAuthenticatedShell(
    currentUserId: String,
    firebaseUser: FirebaseUser?,
    isSignedIn: Boolean,
    pendingSharedUrl: String?,
    pendingViewUrl: String?,
    pendingOpenAudio: Boolean,
    isLaunchSplashVisible: Boolean,
    onConsumeSharedUrl: () -> Unit,
    onConsumeViewUrl: () -> Unit,
    onConsumeOpenAudio: () -> Unit,
    onOpenAuthModal: (String?) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val viewModel: StreamTubeViewModel = viewModel(
        key = currentUserId.ifBlank { "guest" },
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val dlManager = (app as? StreamTubeApplication)?.offlineDownloadManager
                    ?: OfflineDownloadManager(app)
                StreamTubeViewModel(
                    repository = StreamTubeRepository(db),
                    currentUserId = currentUserId,
                    firebaseUser = firebaseUser,
                    offlineDownloadManager = dlManager,
                    appContext = app,
                )
            }
        },
    )

    val userProfileState by viewModel.userProfileState.collectAsStateWithLifecycle()
    val videosState by viewModel.videosState.collectAsStateWithLifecycle()
    val channelsState by viewModel.channelsState.collectAsStateWithLifecycle()
    val libraryState by viewModel.libraryState.collectAsStateWithLifecycle()
    val activeVideoId by viewModel.activeVideoId.collectAsStateWithLifecycle()
    val activeChannelId by viewModel.activeChannelId.collectAsStateWithLifecycle()
    val isPublishing by viewModel.isPublishing.collectAsStateWithLifecycle()
    val isSyncingChannel by viewModel.isSyncingChannel.collectAsStateWithLifecycle()
    val publishError by viewModel.publishError.collectAsStateWithLifecycle()
    val downloadedItems by viewModel.downloadedItems.collectAsStateWithLifecycle()
    val activeDownloads by viewModel.activeDownloads.collectAsStateWithLifecycle()
    val activeDownloadsBadgeCount = remember(activeDownloads) {
        activeDownloads.count { !it.isCompleted && !it.isFailed }
    }
    val cachedShortPaths by viewModel.cachedShortPaths.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnlineFlow.collectAsStateWithLifecycle()
    val hasDataConnection by viewModel.hasDataConnectionFlow.collectAsStateWithLifecycle()
    val customTvLinks by viewModel.customTvLinksFlow.collectAsStateWithLifecycle()
    val liveIptvChannels by viewModel.liveIptvChannelsFlow.collectAsStateWithLifecycle()
    val isLoadingIptv by viewModel.isLoadingIptvFlow.collectAsStateWithLifecycle()
    val iptvError by viewModel.iptvErrorFlow.collectAsStateWithLifecycle()
    val channelHealthMap by viewModel.channelHealthMapFlow.collectAsStateWithLifecycle()
    val workingUrlSlotMap by viewModel.workingUrlSlotMapFlow.collectAsStateWithLifecycle()
    val isCheckingChannels by viewModel.isCheckingChannelsFlow.collectAsStateWithLifecycle()
    val activeTvChannel by viewModel.activeTvChannel.collectAsStateWithLifecycle()
    val mutedBellChannelIds by viewModel.mutedBellChannelIds.collectAsStateWithLifecycle()
    val seenNotificationIds by viewModel.seenNotificationIds.collectAsStateWithLifecycle()
    val userDefaultCreatorAd by viewModel.userDefaultCreatorAdFlow.collectAsStateWithLifecycle()
    val titleOverrides by viewModel.titleOverrides.collectAsStateWithLifecycle()

    val userProfile = (userProfileState as? UiState.Success)?.data
    val allVideos = (videosState as? UiState.Success)?.data.orEmpty()
    val allChannels = (channelsState as? UiState.Success)?.data.orEmpty()
    val libraryEntries = (libraryState as? UiState.Success)?.data.orEmpty()
    val isLoadingMoreVideos by viewModel.isLoadingMoreVideos.collectAsStateWithLifecycle()
    val canLoadMoreVideos by viewModel.canLoadMoreVideos.collectAsStateWithLifecycle()
    val recentInterestVideos by viewModel.recentInterestVideos.collectAsStateWithLifecycle()
    val watchedVideoIds = remember(libraryEntries, recentInterestVideos) {
        buildSet {
            libraryEntries.forEach { entry ->
                if (entry.parsedType == LibraryEntryType.HISTORY && entry.targetId.isNotBlank()) {
                    add(entry.targetId)
                }
            }
            recentInterestVideos.forEach { v ->
                if (v.id.isNotBlank()) add(v.id)
            }
        }
    }
    val effectiveChannelOwnerId = currentUserId.ifBlank {
        com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID
    }
    val unreadNotificationsCount = remember(allVideos, seenNotificationIds) {
        resolveUnreadNotificationCount(allVideos, seenNotificationIds)
    }

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var liveTvHubMode by rememberSaveable { mutableIntStateOf(0) }
    var previousTabBeforePublish by remember { mutableStateOf(MainTab.HOME) }
    var publishInitialMode by remember { mutableStateOf(PublishMode.LONG_VIDEO) }
    var secondaryDestination by remember { mutableStateOf(SecondaryDestination.NONE) }
    var channelInitialTab by remember { mutableIntStateOf(0) }
    var activePlaylistFilter by remember { mutableStateOf(PlaylistFilter.HISTORY) }
    var initialShortId by remember { mutableStateOf<String?>(null) }
    var optionsSheetVideo by remember { mutableStateOf<VideoPost?>(null) }
    var downloadSheetVideo by remember { mutableStateOf<VideoPost?>(null) }
    var showTvDirectoryDialog by remember { mutableStateOf(false) }
    var showTutorialDialog by rememberSaveable { mutableStateOf(false) }
    var offlineFallbackVideo by remember { mutableStateOf<VideoPost?>(null) }
    var preferLocalPlayback by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }
    var showLinkYouTubeDialog by remember { mutableStateOf(false) }
    var showQuickPasteLinkDialog by remember { mutableStateOf(false) }
    var manualDownloaderUrl by remember { mutableStateOf<String?>(null) }
    var isPlayerMinimized by rememberSaveable { mutableStateOf(false) }
    var handledOfflineDownloadsRedirect by rememberSaveable { mutableStateOf(false) }
    val miniBarBottomPaddingDp = 0.dp

    val audioState by StreamTubeAudioController.uiState.collectAsStateWithLifecycle()
    val trackChangedEvent by StreamTubeAudioController.trackChangedEvents.collectAsStateWithLifecycle()
    val adScheduler = remember { AdScheduleController(initialGraceDownloads = 1) }
    var adQueue by remember { mutableStateOf<List<String>>(emptyList()) }
    val creatorAdCreativeByUrl = remember { mutableStateMapOf<String, AdCreative>() }
    var liveDockExpandNonce by remember { mutableIntStateOf(0) }
    val activeAdUrl = adQueue.firstOrNull()
    val latestIsOnline by rememberUpdatedState(isOnline)
    val latestHasDataConnection by rememberUpdatedState(hasDataConnection)
    val latestActiveVideoId by rememberUpdatedState(activeVideoId)
    val latestIsAudioMode by rememberUpdatedState(audioState.isAudioMode)
    val latestAdQueue by rememberUpdatedState(adQueue)
    val latestAllVideos by rememberUpdatedState(allVideos)
    val latestAllChannels by rememberUpdatedState(allChannels)
    val latestOfflineFallbackVideo by rememberUpdatedState(offlineFallbackVideo)
    val latestEffectiveOwnerId by rememberUpdatedState(effectiveChannelOwnerId)
    val latestUserDefaultCreatorAd by rememberUpdatedState(userDefaultCreatorAd)
    val latestShowTutorial by rememberUpdatedState(showTutorialDialog)

    var latestPlaybackPosMs by remember { mutableLongStateOf(0L) }
    var latestManuallyPaused by remember { mutableStateOf(false) }

    val launchOrQueueAdUrls: (List<String>) -> Unit = remember {
        { urls ->
            if (latestIsOnline) {
                val updated = resolveAdQueueOnTrigger(
                    currentQueue = latestAdQueue,
                    incomingUrls = urls,
                    replaceExisting = false,
                )
                if (updated != latestAdQueue) {
                    adQueue = updated
                }
            }
        }
    }
    val enqueueAdUrls: (List<String>) -> Unit = launchOrQueueAdUrls

    val dismissCurrentAd: () -> Unit = remember(adScheduler) {
        {
            adScheduler.notifyAdDismissed()
            latestAdQueue.firstOrNull()?.let { dismissedUrl ->
                creatorAdCreativeByUrl.remove(dismissedUrl)
            }
            val nextQueue = latestAdQueue.drop(1)
            adQueue = nextQueue
            if (nextQueue.isEmpty()) {
                liveDockExpandNonce = 0
            }
        }
    }

    val resolveCreatorAdForVideo: (VideoPost) -> Pair<String, String>? = remember {
        { target ->
            val matchedChannel = com.example.data.model.resolveChannelForKeys(
                channels = latestAllChannels,
                primaryId = target.channelId,
                secondaryId = target.ownerId,
            )
            val ownerIdNow = latestEffectiveOwnerId
            val isOwnedByCurrentUser = target.ownerId == ownerIdNow ||
                target.channelId == ownerIdNow ||
                (ownerIdNow != com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID &&
                    (target.ownerId == com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID ||
                        target.channelId == com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID))
            val (resolvedUrl, resolvedTitle) = com.example.data.offline.LinkedChannelLocalStore.resolveEffectiveCreatorAd(
                videoAdUrl = target.creatorAdUrl,
                videoAdTitle = target.creatorAdTitle,
                channelAdUrl = matchedChannel?.defaultCreatorAdUrl.orEmpty(),
                channelAdTitle = matchedChannel?.defaultCreatorAdTitle.orEmpty(),
                userDefaultAdUrl = latestUserDefaultCreatorAd.adUrl,
                userDefaultAdTitle = latestUserDefaultCreatorAd.adTitle,
                isOwnedByCurrentUser = isOwnedByCurrentUser,
            )
            resolvedUrl.takeIf { it.isNotBlank() }?.let { safeUrl -> safeUrl to resolvedTitle }
        }
    }

    val openNextSponsoredAd: () -> Unit = remember(adScheduler) {
        {
            if (latestIsOnline) {
                adScheduler.peekNextAdUrl()?.let { candidateUrl ->
                    val currentFront = latestAdQueue.firstOrNull()
                    val nextUrl = if (!currentFront.isNullOrBlank() && currentFront == candidateUrl) {
                        com.example.ui.components.resolveNextCyclingAdUrl(currentFront)
                    } else {
                        candidateUrl
                    }
                    liveDockExpandNonce += 1
                    adScheduler.markAdOpenedManually()
                    adQueue = resolveAdQueueOnTrigger(
                        currentQueue = latestAdQueue,
                        incomingUrls = listOf(nextUrl),
                        replaceExisting = true,
                    )
                }
            }
        }
    }

    val openCreatorAdForVideo: (VideoPost) -> Unit = remember(resolveCreatorAdForVideo) {
        { target ->
            val resolved = resolveCreatorAdForVideo(target)
            val rawCreatorUrl = resolved?.first.orEmpty()
            val rawCreatorTitle = resolved?.second.orEmpty()
            if (latestIsOnline &&
                rawCreatorUrl.isNotBlank() &&
                AdScheduleController.isSafeWebNavigationUrl(rawCreatorUrl)
            ) {
                AdScheduleController.buildCreatorAdCreative(
                    creatorAdUrl = rawCreatorUrl,
                    creatorAdTitle = rawCreatorTitle,
                    creatorName = target.channelName,
                )?.let { built ->
                    creatorAdCreativeByUrl[rawCreatorUrl] = built
                }
                liveDockExpandNonce += 1
                adQueue = resolveAdQueueOnTrigger(
                    currentQueue = latestAdQueue,
                    incomingUrls = listOf(rawCreatorUrl),
                    replaceExisting = true,
                )
            }
        }
    }

    var trackedVideoId by remember { mutableStateOf<String?>(null) }
    var trackedVideoSeconds by remember { mutableLongStateOf(0L) }

    val finalizeTrackedVideoSession: () -> Unit = remember(adScheduler) {
        {
            val prevId = trackedVideoId
            val prevSeconds = trackedVideoSeconds
            if (!prevId.isNullOrBlank() && prevSeconds >= AdScheduleController.BRIEF_VIDEO_MIN_SECONDS) {
                if (prevSeconds >= AdScheduleController.ONE_MINUTE_VIDEO_SECONDS) {
                    adScheduler.recordCompletedOrOneMinVideo(prevId)
                } else {
                    adScheduler.recordBriefVideoWatched(prevId, prevSeconds)
                }
            }
            trackedVideoId = null
            trackedVideoSeconds = 0L
        }
    }

    val checkAdForNextVideo: (String) -> Unit = remember(finalizeTrackedVideoSession) {
        { nextVideoId ->
            if (trackedVideoId != nextVideoId) {
                finalizeTrackedVideoSession()
            }
        }
    }

    val triggerMidRollAd: (String, Long, Int, Long, Long) -> Unit =
        remember(adScheduler, enqueueAdUrls, resolveCreatorAdForVideo) {
            { videoId, activeSeconds, slotIndex, videoDurationSec, viewsCount ->
                if (latestAdQueue.isEmpty()) {
                    val targetVideo = latestAllVideos.firstOrNull { it.id == videoId }
                        ?: latestOfflineFallbackVideo?.takeIf { it.id == videoId }
                    val resolvedCreatorAd = targetVideo?.let { resolveCreatorAdForVideo(it) }
                    val customAdUrl = resolvedCreatorAd?.first
                    val customAdTitle = resolvedCreatorAd?.second.orEmpty()
                    val allowOwnerFallback = !(targetVideo != null &&
                        (targetVideo.isCreatorSubmittedVideo() || resolvedCreatorAd != null))
                    adScheduler.onVideoMidRollRequested(
                        videoId = videoId,
                        activeSeconds = activeSeconds,
                        midRollSlotIndex = slotIndex,
                        videoDurationSeconds = videoDurationSec,
                        viewsCount = viewsCount,
                        isOnline = latestIsOnline,
                        isAdCurrentlyVisible = false,
                        creatorAdUrl = customAdUrl,
                        allowOwnerFallback = allowOwnerFallback,
                    )?.let { adUrl ->
                        if (!customAdUrl.isNullOrBlank() && adUrl == customAdUrl.trim() && targetVideo != null) {
                            AdScheduleController.buildCreatorAdCreative(
                                creatorAdUrl = customAdUrl,
                                creatorAdTitle = customAdTitle,
                                creatorName = targetVideo.channelName,
                            )?.let { built ->
                                creatorAdCreativeByUrl[adUrl] = built
                            }
                        }
                        enqueueAdUrls(listOf(adUrl))
                    }
                }
            }
        }

    val triggerLiveTvAd: (Long, Int, String) -> Unit = remember(adScheduler, enqueueAdUrls) {
        { activeWatchSeconds, slotIndex, sessionKey ->
            if (latestAdQueue.isEmpty()) {
                adScheduler.onLiveTvAdRequested(
                    activeWatchSeconds = activeWatchSeconds,
                    slotIndex = slotIndex,
                    sessionKey = sessionKey,
                    isOnline = latestIsOnline,
                    isAdCurrentlyVisible = false,
                )?.let { adUrl ->
                    creatorAdCreativeByUrl.remove(adUrl)
                    liveDockExpandNonce += 1
                    enqueueAdUrls(listOf(adUrl))
                }
            }
        }
    }

    val startDownloadDirect: (VideoPost, com.example.data.offline.DownloadQuality) -> Unit =
        remember(viewModel, adScheduler, enqueueAdUrls) {
            { targetVideo, quality ->
                viewModel.startVideoDownload(targetVideo, quality)
                if (latestAdQueue.isEmpty()) {
                    val batch = adScheduler.onDownloadStartedBatch(
                        isOnline = latestIsOnline,
                        isAdCurrentlyVisible = false,
                    )
                    if (batch.isNotEmpty()) {
                        enqueueAdUrls(batch)
                    }
                }
            }
        }

    val instantDownloadUrl: (String) -> Unit = remember(viewModel, adScheduler, enqueueAdUrls) {
        { rawUrl ->
            viewModel.startInstantUrlDownload(rawUrl)
            if (latestAdQueue.isEmpty()) {
                val batch = adScheduler.onDownloadStartedBatch(
                    isOnline = latestIsOnline,
                    isAdCurrentlyVisible = false,
                )
                if (batch.isNotEmpty()) {
                    enqueueAdUrls(batch)
                }
            }
        }
    }

    val instantDownloadUrlWithQuality: (String, com.example.data.offline.DownloadQuality) -> Unit =
        remember(viewModel, adScheduler, enqueueAdUrls) {
            { rawUrl, quality ->
                viewModel.startInstantUrlDownload(rawUrl, quality)
                if (latestAdQueue.isEmpty()) {
                    val batch = adScheduler.onDownloadStartedBatch(
                        isOnline = latestIsOnline,
                        isAdCurrentlyVisible = false,
                    )
                    if (batch.isNotEmpty()) {
                        enqueueAdUrls(batch)
                    }
                }
            }
        }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }
    LaunchedEffect(Unit) {
        AdPreloadManager.start(context)
    }

    val activeVideo = remember(activeVideoId, allVideos, offlineFallbackVideo, titleOverrides) {
        activeVideoId?.let { id ->
            val base = allVideos.firstOrNull { it.id == id } ?: offlineFallbackVideo?.takeIf { it.id == id }
            if (base != null && com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(base.title)) {
                val resolved = titleOverrides[base.id]
                    ?.takeIf { !com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(it) }
                    ?: titleOverrides[base.youtubeVideoId]
                        ?.takeIf { !com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(it) }
                if (resolved != null && resolved != base.title) base.copy(title = resolved) else base
            } else {
                base
            }
        }
    }
    val missingDurationVideos = remember(allVideos) {
        allVideos
            .asSequence()
            .filter { it.parsedType != VideoType.LIVE && it.durationText.isBlank() }
            .take(4)
            .toList()
    }
    val missingDurationIdsKey = remember(missingDurationVideos) {
        missingDurationVideos.map { it.id }
    }
    LaunchedEffect(missingDurationIdsKey, isOnline) {
        if (isOnline && missingDurationVideos.isNotEmpty()) {
            viewModel.backfillMissingDurationsStaggered(missingDurationVideos)
        }
    }
    val missingTitleVideos = remember(allVideos) {
        allVideos
            .asSequence()
            .filter {
                com.example.data.network.YouTubeMetadataFetcher.isGenericPlaceholderTitle(it.title) &&
                    YouTubeLinkParser.parse(it.youtubeUrl) != null
            }
            .take(6)
            .toList()
    }
    val missingTitleIdsKey = remember(missingTitleVideos) {
        missingTitleVideos.map { it.id }
    }
    LaunchedEffect(missingTitleIdsKey, isOnline) {
        if (isOnline && missingTitleVideos.isNotEmpty()) {
            viewModel.backfillMissingTitlesStaggered(missingTitleVideos)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val startBackgroundAudio: (VideoPost, Long) -> Unit = { target, startPositionMs ->
        val downloaded = viewModel.findExistingDownload(target)
            ?: downloadedItems.firstOrNull {
                it.videoId == target.id ||
                    (target.youtubeVideoId.isNotBlank() && it.youtubeVideoId == target.youtubeVideoId)
            }
        val queue = com.example.data.model.CategoryRecommendationEngine
            .buildCategoryPlaylist(target, allVideos, watchedVideoIds = watchedVideoIds)
            .distinctBy { it.id }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        StreamTubeAudioController.playAudioForVideo(
            context = context,
            video = target,
            queueVideos = queue,
            downloadedItem = downloaded,
            startPositionMs = startPositionMs,
        )
    }

    val shellLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(shellLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNetworkState()
            }
        }
        shellLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { shellLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(allVideos.size, activeVideo?.id, watchedVideoIds) {
        val current = activeVideo
        val videosSnapshot = allVideos
        val watchedSnapshot = watchedVideoIds
        val queue = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            current?.let {
                com.example.data.model.CategoryRecommendationEngine.buildCategoryPlaylist(
                    currentVideo = it,
                    allVideos = videosSnapshot,
                    watchedVideoIds = watchedSnapshot,
                )
            } ?: videosSnapshot.distinctBy { it.id }
        }
        if (queue.isNotEmpty()) {
            StreamTubeAudioController.updateQueue(queue)
        }
    }

    LaunchedEffect(trackChangedEvent) {
        val nextTrack = trackChangedEvent ?: return@LaunchedEffect
        offlineFallbackVideo = nextTrack
        preferLocalPlayback = false
        if (activeVideo != null) {
            viewModel.openVideo(nextTrack)
        }
        StreamTubeAudioController.consumeTrackChangedEvent()
    }

    LaunchedEffect(pendingOpenAudio, audioState.currentVideo?.id) {
        if (pendingOpenAudio) {
            audioState.currentVideo?.let { current ->
                offlineFallbackVideo = current
                preferLocalPlayback = false
                isPlayerMinimized = false
                viewModel.openVideo(current)
            }
            onConsumeOpenAudio()
        }
    }

    val latestChannels by rememberUpdatedState(allChannels)

    val openQuickDownloader: (String) -> Unit = remember(viewModel) {
        { rawUrl ->
            val clean = SocialMediaLinkHelper.extractOrCleanUrl(rawUrl)
            if (SocialMediaLinkHelper.isValidHttpUrl(clean)) {
                manualDownloaderUrl = clean
            } else {
                viewModel.emitMessage("Please paste a valid video link (YouTube, TikTok, Instagram, Facebook, etc.).")
            }
        }
    }

    val latestIsSignedIn by rememberUpdatedState(isSignedIn)
    val requireGmailAuth: (String, () -> Unit) -> Unit = remember(viewModel, onOpenAuthModal) {
        { reason, action ->
            if (latestIsSignedIn) {
                action()
            } else {
                viewModel.emitMessage(reason)
                onOpenAuthModal(reason)
            }
        }
    }

    val subscribeForVideo: (VideoPost) -> Unit = remember(viewModel) {
        { video ->
            val ch = com.example.data.model.resolveChannelForKeys(
                channels = latestChannels,
                primaryId = video.channelId,
                secondaryId = video.ownerId,
            )
            val resolvedChannelId = ch?.id?.takeIf { it.isNotBlank() }
                ?: video.channelId.ifBlank { video.ownerId }
            viewModel.toggleSubscribe(
                channelId = resolvedChannelId,
                channelName = ch?.name ?: video.channelName,
                channelAvatarUrl = ch?.avatarUrl ?: video.channelAvatarUrl,
                fallbackOwnerId = video.ownerId,
            )
        }
    }

    val shareVideo: (VideoPost) -> Unit = remember(viewModel, context) {
        { video ->
            viewModel.recordVideoShare(video)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TEXT, "${video.title}\n${video.youtubeUrl}")
                type = "text/plain"
            }
            runCatching { context.startActivity(Intent.createChooser(sendIntent, "Share Video")) }
        }
    }

    val openChannel: (String) -> Unit = remember(viewModel, activeVideoId, isPlayerMinimized) {
        { channelId ->
            if (activeVideoId != null && !isPlayerMinimized) {
                isPlayerMinimized = true
            }
            channelInitialTab = 0
            viewModel.setActiveChannel(channelId)
            secondaryDestination = SecondaryDestination.CHANNEL
        }
    }

    val openDownloadedInDeviceStorage: (com.example.data.offline.DownloadedVideoItem) -> Unit = remember(viewModel, context) {
        { item ->
            if (!item.publicUriString.startsWith("content://")) {
                viewModel.emitMessage("Saved in ${item.storageLabel}")
            } else {
                val lowerPath = item.localVideoPath.lowercase()
                val isAudio = lowerPath.endsWith(".m4a") ||
                    lowerPath.endsWith(".mp3") ||
                    lowerPath.endsWith("audio.webm") ||
                    item.qualityLabel.contains("Audio", ignoreCase = true) ||
                    item.storageLabel.startsWith("Music", ignoreCase = true)
                val mime = when {
                    isAudio -> "audio/*"
                    lowerPath.endsWith(".webm") -> "video/webm"
                    else -> "video/mp4"
                }
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(item.publicUriString.toUri(), mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(Intent.createChooser(viewIntent, "Open Saved Media"))
                }.onFailure {
                    viewModel.emitMessage("Saved in ${item.storageLabel}")
                }
            }
        }
    }

    val openAllDownloadsFolder: () -> Unit = remember(viewModel, activeVideoId, isPlayerMinimized) {
        {
            if (activeVideoId != null && !isPlayerMinimized) {
                isPlayerMinimized = true
            }
            activePlaylistFilter = PlaylistFilter.SAVED
            secondaryDestination = SecondaryDestination.LIBRARY_PLAYLIST
        }
    }

    val launchVideoNow: (VideoPost, Boolean) -> Unit = remember(
        viewModel,
        audioState.isAudioMode,
        audioState.currentVideo?.id,
        finalizeTrackedVideoSession,
        checkAdForNextVideo,
        allVideos,
        downloadedItems,
        cachedShortPaths,
    ) {
        { video, fromDownloads ->
            val hasLocalMedia = fromDownloads ||
                downloadedItems.any {
                    (it.videoId == video.id ||
                        (video.youtubeVideoId.isNotBlank() && it.youtubeVideoId == video.youtubeVideoId)) &&
                        it.hasLocalVideoFile
                } ||
                !cachedShortPaths[video.id].isNullOrBlank()
            if (!latestIsOnline && !hasLocalMedia) {
                viewModel.emitMessage("No internet connection. Turn on working Mobile Data or Wi-Fi, or open Downloads.")
                return@remember
            }
            viewModel.closeLiveTvChannel()
            if (audioState.isAudioMode && audioState.currentVideo?.id != video.id) {
                StreamTubeAudioController.switchToVideoMode()
            }
            offlineFallbackVideo = video
            preferLocalPlayback = hasLocalMedia && (!latestIsOnline || fromDownloads)
            val existsInShortsFeed = video.parsedType == VideoType.SHORT &&
                allVideos.any { it.id == video.id || (video.youtubeVideoId.isNotBlank() && it.youtubeVideoId == video.youtubeVideoId) }
            if (existsInShortsFeed && !fromDownloads) {
                val matchedId = allVideos.firstOrNull {
                    it.id == video.id || (video.youtubeVideoId.isNotBlank() && it.youtubeVideoId == video.youtubeVideoId)
                }?.id ?: video.id
                finalizeTrackedVideoSession()
                isPlayerMinimized = false
                viewModel.closeVideo()
                initialShortId = matchedId
                secondaryDestination = SecondaryDestination.NONE
                currentTab = MainTab.SHORTS
            } else {
                checkAdForNextVideo(video.id)
                isPlayerMinimized = false
                viewModel.openVideo(video)
            }
        }
    }

    val openLiveTvPlayer: (TvChannelItem) -> Unit = remember(viewModel, finalizeTrackedVideoSession) {
        { tvChannel ->
            finalizeTrackedVideoSession()
            if (StreamTubeAudioController.uiState.value.isAudioMode) {
                StreamTubeAudioController.switchToVideoMode()
            }
            if (DevicePerformanceTier.isLowRamDevice(context)) {
                YouTubeWebPlayerPool.clearPool()
                AdWebViewWarmPool.clearPool()
            }
            isPlayerMinimized = false
            viewModel.closeVideo()
            showTvDirectoryDialog = false
            viewModel.openLiveTvChannel(tvChannel)
        }
    }

    val openVideoPlayer: (VideoPost, Boolean) -> Unit = remember(launchVideoNow) {
        { video, fromDownloads ->
            launchVideoNow(video, fromDownloads)
        }
    }

    val openUrlDirectlyInApp: (String) -> Unit = remember(viewModel, openVideoPlayer, downloadedItems) {
        { rawUrl ->
            val targetVideo = viewModel.resolveOrBuildInAppVideo(rawUrl)
            if (targetVideo != null) {
                val downloaded = viewModel.findExistingDownload(targetVideo)
                    ?: downloadedItems.firstOrNull {
                        it.videoId == targetVideo.id ||
                            (targetVideo.youtubeVideoId.isNotBlank() && it.youtubeVideoId == targetVideo.youtubeVideoId)
                    }
                openVideoPlayer(targetVideo, downloaded?.hasLocalVideoFile == true && !latestIsOnline)
            }
        }
    }

    LaunchedEffect(pendingViewUrl) {
        val url = pendingViewUrl ?: return@LaunchedEffect
        val parsedVideo = YouTubeLinkParser.parse(url)
        val parsedChannel = if (parsedVideo == null) YouTubeLinkParser.parseChannel(url) else null
        if (parsedChannel != null) {
            showLinkYouTubeDialog = true
        } else {
            openUrlDirectlyInApp(url)
        }
        onConsumeViewUrl()
    }

    val onOpenVideoDefault: (VideoPost) -> Unit = remember(openVideoPlayer) {
        { video -> openVideoPlayer(video, false) }
    }
    val onOpenMoreSheet: (VideoPost) -> Unit = remember {
        { video -> optionsSheetVideo = video }
    }
    val onOpenDownloadSheet: (VideoPost) -> Unit = remember {
        { video -> downloadSheetVideo = video }
    }
    val onToggleLikeVideo: (VideoPost) -> Unit = remember(viewModel) {
        { video ->
            viewModel.toggleLike(video)
        }
    }
    val onOpenSearchScreen: () -> Unit = remember {
        { secondaryDestination = SecondaryDestination.SEARCH }
    }
    val onOpenNotificationsScreen: () -> Unit = remember(viewModel, allVideos) {
        {
            viewModel.markNotificationsSeen(allVideos.map { it.id })
            secondaryDestination = SecondaryDestination.NOTIFICATIONS
        }
    }
    val onOpenHomePublish: () -> Unit = remember {
        {
            previousTabBeforePublish = MainTab.HOME
            publishInitialMode = PublishMode.LONG_VIDEO
            currentTab = MainTab.PUBLISH
        }
    }
    val onOpenShortFromHome: (VideoPost) -> Unit = remember(viewModel, downloadedItems, cachedShortPaths) {
        { video ->
            val hasLocalMedia = downloadedItems.any {
                (it.videoId == video.id ||
                    (video.youtubeVideoId.isNotBlank() && it.youtubeVideoId == video.youtubeVideoId)) &&
                    it.hasLocalVideoFile
            } || !cachedShortPaths[video.id].isNullOrBlank()
            if (!latestIsOnline && !hasLocalMedia) {
                viewModel.emitMessage("No internet connection. Turn on working Mobile Data or Wi-Fi.")
            } else {
                initialShortId = video.id
                currentTab = MainTab.SHORTS
            }
        }
    }
    val tabStateHolder = rememberSaveableStateHolder()

    val view = LocalView.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var fullscreenPreference by remember { mutableStateOf<Boolean?>(null) }
    var hadOrientationOverride by remember { mutableStateOf(false) }
    var hadFullscreenBarsHidden by remember { mutableStateOf(false) }
    LaunchedEffect(activeVideoId) {
        if (activeVideoId == null) {
            finalizeTrackedVideoSession()
            isPlayerMinimized = false
            fullscreenPreference = null
            if (hadOrientationOverride) {
                hadOrientationOverride = false
                (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
    LaunchedEffect(isLandscape, fullscreenPreference) {
        if ((fullscreenPreference == true && isLandscape) || (fullscreenPreference == false && !isLandscape)) {
            kotlinx.coroutines.delay(900L)
            if (hadOrientationOverride) {
                hadOrientationOverride = false
                (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
            fullscreenPreference = null
        }
    }
    val isPlayerFullscreen = activeVideo != null && !isPlayerMinimized && (fullscreenPreference ?: isLandscape)

    DisposableEffect(isPlayerFullscreen) {
        val window = (context as? Activity)?.window
        if (window != null && (isPlayerFullscreen || hadFullscreenBarsHidden)) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isPlayerFullscreen) {
                hadFullscreenBarsHidden = true
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                hadFullscreenBarsHidden = false
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (hadFullscreenBarsHidden) {
                val w = (context as? Activity)?.window
                if (w != null) {
                    hadFullscreenBarsHidden = false
                    WindowCompat.getInsetsController(w, view).show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    val isPlayingLocalMediaInForeground = remember(
        activeVideo?.id,
        activeVideo?.youtubeVideoId,
        isPlayerMinimized,
        preferLocalPlayback,
        audioState.isAudioMode,
        downloadedItems,
        cachedShortPaths,
    ) {
        val activeHasLocal = activeVideo != null && (
            preferLocalPlayback ||
                downloadedItems.any {
                    (it.videoId == activeVideo.id ||
                        (activeVideo.youtubeVideoId.isNotBlank() && it.youtubeVideoId == activeVideo.youtubeVideoId)) &&
                        it.hasLocalVideoFile
                } ||
                !cachedShortPaths[activeVideo.id].isNullOrBlank()
            )
        audioState.isAudioMode || (activeVideo != null && !isPlayerMinimized && activeHasLocal)
    }

    LaunchedEffect(
        isOnline,
        secondaryDestination,
        activePlaylistFilter,
        handledOfflineDownloadsRedirect,
        isPlayingLocalMediaInForeground,
    ) {
        if (isOnline) {
            handledOfflineDownloadsRedirect = false
            return@LaunchedEffect
        }
        val alreadyInDownloads = secondaryDestination == SecondaryDestination.LIBRARY_PLAYLIST &&
            activePlaylistFilter == PlaylistFilter.SAVED
        if (alreadyInDownloads) {
            handledOfflineDownloadsRedirect = true
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(650L)
        val inDownloadsNow = secondaryDestination == SecondaryDestination.LIBRARY_PLAYLIST &&
            activePlaylistFilter == PlaylistFilter.SAVED
        if (shouldAutoRedirectToDownloadsWhenOffline(
                isOnline = latestIsOnline,
                isAlreadyInDownloadsFolder = inDownloadsNow,
                hasHandledCurrentOfflineEpisode = handledOfflineDownloadsRedirect,
                isPlayingLocalMediaInForeground = isPlayingLocalMediaInForeground,
            )
        ) {
            handledOfflineDownloadsRedirect = true
            showTvDirectoryDialog = false
            viewModel.closeLiveTvChannel()
            if (activeVideo != null) {
                isPlayerMinimized = false
                viewModel.closeVideo()
            }
            if (currentTab == MainTab.PUBLISH) {
                currentTab = MainTab.HOME
            }
            activePlaylistFilter = PlaylistFilter.SAVED
            secondaryDestination = SecondaryDestination.LIBRARY_PLAYLIST
        }
    }

    val isLiveTvTabForeground = activeVideo == null &&
        currentTab == MainTab.LIVE_TV &&
        liveTvHubMode == 0 &&
        secondaryDestination == SecondaryDestination.NONE &&
        !showTvDirectoryDialog
    val isLiveTvScreenActive = activeTvChannel != null || isLiveTvTabForeground || showTvDirectoryDialog
    LaunchedEffect(isLiveTvScreenActive, activeVideo?.id) {
        val frontUrl = adQueue.firstOrNull()
        val frontIsCreatorAd = frontUrl != null && creatorAdCreativeByUrl.containsKey(frontUrl)
        if ((isLiveTvScreenActive || activeVideo == null) && frontIsCreatorAd) {
            creatorAdCreativeByUrl.clear()
            adQueue = emptyList()
            liveDockExpandNonce = 0
        }
    }
    val isInPlayerAdHandledByVideoScreen = activeAdUrl != null && activeVideo != null && !isPlayerMinimized
    val isLiveVideoForeground = activeVideo?.parsedType == VideoType.LIVE && !isPlayerMinimized
    val isLiveStreamingAdContext = shouldUseNonBlockingLiveAdOverlay(
        hasActiveTvChannel = activeTvChannel != null,
        isLiveTvTabActive = isLiveTvTabForeground || showTvDirectoryDialog,
        isLiveVideoPlayingInForeground = isLiveVideoForeground,
    )

    val isBottomDockVisibleNow = activeAdUrl != null &&
        isLiveStreamingAdContext &&
        !isInPlayerAdHandledByVideoScreen
    CompositionLocalProvider(
        LocalTopLiveAdActive provides false,
        LocalBottomLiveDockActive provides isBottomDockVisibleNow,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(YtBackground),
        ) {
            val showChromeBars = !isPlayerFullscreen &&
                activeTvChannel == null &&
                currentTab != MainTab.PUBLISH &&
                (isPlayerMinimized || activeVideo != null || secondaryDestination == SecondaryDestination.NONE)

            BackHandler(enabled = (activeVideo != null && !isPlayerMinimized) || secondaryDestination != SecondaryDestination.NONE) {
                when {
                    isPlayerFullscreen -> {
                        fullscreenPreference = false
                        (context as? Activity)?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    activeVideo != null && !isPlayerMinimized -> {
                        isPlayerMinimized = true
                    }
                    secondaryDestination != SecondaryDestination.NONE -> secondaryDestination = SecondaryDestination.NONE
                }
            }

            Scaffold(
                containerColor = YtBackground,
                contentWindowInsets = if (isPlayerFullscreen || activeTvChannel != null) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                if (showChromeBars) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        YouTubeOfflineBottomBar(
                            isOnline = isOnline,
                            onRetryConnectivity = viewModel::refreshNetworkState,
                        )
                        StreamTubeBottomBar(
                            currentTab = currentTab,
                            userAvatarUrl = userProfile?.photoUrl ?: firebaseUser?.photoUrl?.toString().orEmpty(),
                            userName = userProfile?.displayName ?: firebaseUser?.displayName ?: "You",
                            onTabSelected = { tab ->
                                fullscreenPreference = null
                                if (!isPlayerMinimized || tab == MainTab.SHORTS || tab == MainTab.PUBLISH) {
                                    isPlayerMinimized = false
                                    viewModel.closeVideo()
                                }
                                if (tab == MainTab.LIVE_TV && DevicePerformanceTier.isLowRamDevice(context)) {
                                    YouTubeWebPlayerPool.clearPool()
                                    AdWebViewWarmPool.clearPool()
                                }
                                secondaryDestination = SecondaryDestination.NONE
                                if (tab == MainTab.PUBLISH) {
                                    previousTabBeforePublish = currentTab
                                    publishInitialMode = if (currentTab == MainTab.SHORTS) {
                                        PublishMode.SHORT_VIDEO
                                    } else {
                                        PublishMode.LONG_VIDEO
                                    }
                                }
                                if (tab == MainTab.SHORTS && allVideos.count { it.parsedType == VideoType.SHORT } < 5) {
                                    viewModel.loadNextVideoBatch()
                                }
                                currentTab = tab
                            },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                    // Base layer: keeps Home / Shorts / Subscriptions / You mounted so Back navigation is 0ms instant
                    if (currentTab == MainTab.PUBLISH) {
                        val existingVideoKeys = remember(allVideos) {
                            allVideos.map {
                                com.example.data.model.SocialMediaLinkHelper.canonicalUniqueVideoKey(
                                    youtubeUrl = it.youtubeUrl,
                                    youtubeVideoId = it.youtubeVideoId,
                                    fallbackId = it.id,
                                )
                            }.toHashSet()
                        }
                        PublishLinkScreen(
                            isPublishing = isPublishing,
                            initialMode = publishInitialMode,
                            isOnline = isOnline,
                            onRetryConnectivity = viewModel::refreshNetworkState,
                            publishError = publishError,
                            onClearPublishError = viewModel::clearPublishError,
                            onQuickDownloadUrl = openQuickDownloader,
                            savedDefaultCreatorAdUrl = userDefaultCreatorAd.adUrl,
                            savedDefaultCreatorAdTitle = userDefaultCreatorAd.adTitle,
                            existingVideoKeys = existingVideoKeys,
                            onClose = {
                                viewModel.clearPublishError()
                                currentTab = previousTabBeforePublish
                            },
                            onPublishVideo = { url, title, desc, cat, dur, type, thumbUrl, creatorAdUrl, creatorAdTitle ->
                                viewModel.publishVideo(
                                    youtubeUrl = url,
                                    title = title,
                                    description = desc,
                                    category = cat,
                                    durationText = dur,
                                    videoType = type,
                                    thumbnailUrl = thumbUrl,
                                    creatorAdUrl = creatorAdUrl,
                                    creatorAdTitle = creatorAdTitle,
                                ) { _ ->
                                    viewModel.closeVideo()
                                    channelInitialTab = if (type == VideoType.SHORT) 1 else 0
                                    viewModel.setActiveChannel(effectiveChannelOwnerId)
                                    currentTab = MainTab.YOU
                                    secondaryDestination = SecondaryDestination.CHANNEL
                                }
                            },
                            onPublishCommunityPost = { content, url ->
                                viewModel.publishCommunityPost(content, url)
                                channelInitialTab = 2
                                viewModel.setActiveChannel(effectiveChannelOwnerId)
                                currentTab = MainTab.YOU
                                secondaryDestination = SecondaryDestination.CHANNEL
                            },
                            onLinkYouTubeChannel = { channelUrlOrHandle, creatorAdUrl, creatorAdTitle ->
                                viewModel.linkAndSyncYouTubeChannel(
                                    channelUrlOrHandle = channelUrlOrHandle,
                                    creatorAdUrl = creatorAdUrl,
                                    creatorAdTitle = creatorAdTitle,
                                ) { linkedChannel, _ ->
                                    viewModel.closeVideo()
                                    channelInitialTab = 0
                                    viewModel.setActiveChannel(linkedChannel.id)
                                    currentTab = MainTab.YOU
                                    secondaryDestination = SecondaryDestination.CHANNEL
                                }
                            },
                            onOpenTvChannels = {
                                viewModel.closeVideo()
                                liveTvHubMode = 0
                                currentTab = MainTab.LIVE_TV
                            },
                            onOpenInAppVideoUrl = openUrlDirectlyInApp,
                        )
                    } else {
                        val recentSearchTerms by viewModel.recentSearchTerms.collectAsStateWithLifecycle()
                        val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
                        val audioPlayingVideo = audioState.currentVideo?.takeIf { audioState.isAudioMode }
                        val personalizedFeedProfile by androidx.compose.runtime.produceState(
                            initialValue = emptyMap<String, Int>() to emptySet<String>(),
                            key1 = libraryEntries.size,
                            key2 = allVideos.size,
                            key3 = (selectedCategory to audioPlayingVideo?.id) to
                                (recentSearchTerms.size to recentInterestVideos.size),
                        ) {
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                val byId = allVideos.associateBy { it.id }
                                val watchedList = (listOfNotNull(audioPlayingVideo) + recentInterestVideos + libraryEntries
                                    .asSequence()
                                    .filter { it.parsedType == LibraryEntryType.HISTORY }
                                    .mapNotNull { byId[it.targetId] }
                                    .take(20)
                                    .toList()).distinctBy { it.id }
                                val likedList = libraryEntries
                                    .asSequence()
                                    .filter { it.parsedType == LibraryEntryType.LIKED }
                                    .mapNotNull { byId[it.targetId] }
                                    .take(20)
                                    .toList()
                                val activeHintCat = (activeVideo ?: audioPlayingVideo ?: recentInterestVideos.firstOrNull())?.let {
                                    com.example.data.model.CategoryRecommendationEngine.inferEffectiveCategory(it)
                                } ?: selectedCategory.takeIf { !it.equals("All", ignoreCase = true) }
                                val affinities = com.example.data.model.CategoryRecommendationEngine.computeCategoryAffinities(
                                    watchedOrLikedVideos = watchedList,
                                    recentActiveCategory = activeHintCat,
                                    likedVideos = likedList,
                                    recentSearchTerms = recentSearchTerms,
                                )
                                val tokens = com.example.data.model.CategoryRecommendationEngine.computeInterestTokens(
                                    watchedVideos = watchedList,
                                    likedVideos = likedList,
                                    recentSearchTerms = recentSearchTerms,
                                )
                                affinities to tokens
                            }
                        }
                        val recentCategoryAffinities = personalizedFeedProfile.first
                        val userInterestTokens = personalizedFeedProfile.second

                        tabStateHolder.SaveableStateProvider(currentTab) {
                            when (currentTab) {
                                MainTab.HOME -> {
                                    HomeScreen(
                                        videosState = videosState,
                                        selectedCategory = selectedCategory,
                                        unreadNotificationsCount = unreadNotificationsCount,
                                        onSelectCategory = viewModel::selectCategory,
                                        onVideoClick = onOpenVideoDefault,
                                        onShortClick = onOpenShortFromHome,
                                        onChannelClick = openChannel,
                                        onMoreVideoClick = onOpenMoreSheet,
                                        onDownloadVideoClick = onOpenDownloadSheet,
                                        downloadsCount = downloadedItems.size,
                                        activeDownloadsCount = activeDownloadsBadgeCount,
                                        onDownloadsFolderClick = openAllDownloadsFolder,
                                        isOnline = isOnline,
                                        onRetryConnectivity = viewModel::refreshNetworkState,
                                        libraryEntries = libraryEntries,
                                        channels = allChannels,
                                        onLikeVideoClick = onToggleLikeVideo,
                                        onShareVideoClick = shareVideo,
                                        onSubscribeVideoClick = subscribeForVideo,
                                        onSearchClick = onOpenSearchScreen,
                                        onNotificationsClick = onOpenNotificationsScreen,
                                        onPublishClick = onOpenHomePublish,
                                        onQuickDownloadUrl = instantDownloadUrl,
                                        onQuickDownloadWithQuality = instantDownloadUrlWithQuality,
                                        onQuickDownloadOptionsUrl = openQuickDownloader,
                                        onQuickWatchUrl = openUrlDirectlyInApp,
                                        onPasteLinkClick = { showQuickPasteLinkDialog = true },
                                        onOpenSponsoredAd = openNextSponsoredAd,
                                        onOpenTvChannels = {
                                            liveTvHubMode = 0
                                            currentTab = MainTab.LIVE_TV
                                        },
                                        downloadedItems = downloadedItems,
                                        onPlayDownloadedOffline = { saved ->
                                            val offlinePost = allVideos.firstOrNull { it.id == saved.videoId } ?: VideoPost(
                                                id = saved.videoId,
                                                channelId = saved.channelId,
                                                channelName = saved.channelName,
                                                youtubeUrl = saved.youtubeUrl,
                                                youtubeVideoId = saved.youtubeVideoId,
                                                thumbnailUrl = if (saved.youtubeVideoId.isNotBlank()) "https://img.youtube.com/vi/${saved.youtubeVideoId}/hqdefault.jpg" else "",
                                                title = saved.title,
                                                category = "Downloads",
                                                durationText = saved.durationText,
                                                videoType = VideoType.VIDEO.name,
                                            )
                                            openVideoPlayer(offlinePost, true)
                                        },
                                        recentCategoryAffinities = recentCategoryAffinities,
                                        userInterestTokens = userInterestTokens,
                                        watchedVideoIds = watchedVideoIds,
                                        isLoadingMoreVideos = isLoadingMoreVideos,
                                        canLoadMoreVideos = canLoadMoreVideos,
                                        onLoadMoreVideos = viewModel::loadNextVideoBatch,
                                        onOpenTutorial = { showTutorialDialog = true },
                                    )
                                }

                                MainTab.SHORTS -> ShortsScreen(
                                    videosState = videosState,
                                    libraryEntries = libraryEntries,
                                    initialShortId = initialShortId,
                                    onShortVisible = { short ->
                                        viewModel.onShortFocused(short)
                                    },
                                    onShortWatched = { short ->
                                        viewModel.reportShortWatchView(short)
                                    },
                                    onLikeClick = onToggleLikeVideo,
                                    onCommentClick = {
                                        viewModel.selectCommentsTarget(it.id)
                                        showCommentsSheet = true
                                    },
                                    onSaveClick = { viewModel.toggleWatchLater(it) },
                                    onShareClick = shareVideo,
                                    onSubscribeClick = subscribeForVideo,
                                    onChannelClick = openChannel,
                                    onSearchClick = onOpenSearchScreen,
                                    onMoreClick = onOpenMoreSheet,
                                    onDownloadClick = onOpenDownloadSheet,
                                    activeDownloadsFlow = viewModel.activeDownloads,
                                    downloadedItems = downloadedItems,
                                    isOnline = isOnline,
                                    onRetryConnectivity = viewModel::refreshNetworkState,
                                    channels = allChannels,
                                    isViewportActive = (activeVideo == null || isPlayerMinimized) && secondaryDestination == SecondaryDestination.NONE,
                                    isAdOverlayVisible = activeAdUrl != null,
                                    onShortBriefWatched = { short ->
                                        if (latestAdQueue.isEmpty()) {
                                            val resolvedCreatorAd = resolveCreatorAdForVideo(short)
                                            val customShortAdUrl = resolvedCreatorAd?.first
                                            val customShortAdTitle = resolvedCreatorAd?.second.orEmpty()
                                            val allowOwnerFallback = !(short.isCreatorSubmittedVideo() || resolvedCreatorAd != null)
                                            adScheduler.onShortBriefWatched(
                                                shortId = short.id,
                                                isOnline = latestIsOnline,
                                                isAdCurrentlyVisible = false,
                                                creatorAdUrl = customShortAdUrl,
                                                allowOwnerFallback = allowOwnerFallback,
                                            )?.let { adUrl ->
                                                if (!customShortAdUrl.isNullOrBlank() && adUrl == customShortAdUrl.trim()) {
                                                    AdScheduleController.buildCreatorAdCreative(
                                                        creatorAdUrl = customShortAdUrl,
                                                        creatorAdTitle = customShortAdTitle,
                                                        creatorName = short.channelName,
                                                    )?.let { built ->
                                                        creatorAdCreativeByUrl[adUrl] = built
                                                    }
                                                }
                                                enqueueAdUrls(listOf(adUrl))
                                            }
                                        }
                                    },
                                    onOpenDownloadsFolderClick = openAllDownloadsFolder,
                                    cachedShortPaths = cachedShortPaths,
                                    onPrefetchUpcomingShorts = viewModel::prefetchUpcomingShorts,
                                    onOpenInAppVideoUrl = openUrlDirectlyInApp,
                                    onOpenSponsoredAd = openNextSponsoredAd,
                                    categoryAffinities = recentCategoryAffinities,
                                    userInterestTokens = userInterestTokens,
                                    watchedVideoIds = watchedVideoIds,
                                    onDurationResolved = viewModel::reportResolvedVideoDuration,
                                    onOpenCreatorAd = openCreatorAdForVideo,
                                    onPublishShortClick = {
                                        previousTabBeforePublish = MainTab.SHORTS
                                        publishInitialMode = PublishMode.SHORT_VIDEO
                                        currentTab = MainTab.PUBLISH
                                    },
                                )

                                MainTab.LIVE_TV -> {
                                    DownloadsFolderScreen(
                                        downloads = downloadedItems,
                                        activeDownloadsFlow = viewModel.activeDownloads,
                                        allVideos = allVideos,
                                        isOnline = isOnline,
                                        onBack = { currentTab = MainTab.HOME },
                                        onPlayDownloaded = { video ->
                                            openVideoPlayer(video, true)
                                        },
                                        onOpenInDeviceStorage = openDownloadedInDeviceStorage,
                                        onDeleteDownload = { item ->
                                            viewModel.removeVideoDownload(
                                                VideoPost(
                                                    id = item.videoId,
                                                    title = item.title,
                                                    channelName = item.channelName,
                                                    youtubeUrl = item.youtubeUrl,
                                                    youtubeVideoId = item.youtubeVideoId,
                                                )
                                            )
                                        },
                                        onQuickDownloadUrl = instantDownloadUrl,
                                        onQuickDownloadWithQuality = instantDownloadUrlWithQuality,
                                        onQuickDownloadOptionsUrl = openQuickDownloader,
                                        onQuickWatchUrl = openUrlDirectlyInApp,
                                        onDismissDownloadSlot = viewModel::dismissDownloadSlot,
                                        onPauseDownload = viewModel::pauseDownload,
                                        onResumeDownload = viewModel::resumeDownload,
                                        onPauseAllDownloads = viewModel::pauseAllDownloads,
                                        onResumeAllDownloads = viewModel::resumeAllDownloads,
                                        onOpenDownloadingItem = { dlItem ->
                                            val matched = allVideos.firstOrNull { it.id == dlItem.videoId }
                                                ?: if (dlItem.youtubeUrl.isNotBlank() && YouTubeLinkParser.parse(dlItem.youtubeUrl) != null) {
                                                    VideoPost(
                                                        id = dlItem.videoId,
                                                        channelName = dlItem.channelName.ifBlank { "Creator" },
                                                        youtubeUrl = dlItem.youtubeUrl,
                                                        youtubeVideoId = dlItem.youtubeVideoId,
                                                        thumbnailUrl = dlItem.thumbnailUrl,
                                                        title = dlItem.title,
                                                        category = "Downloads",
                                                        durationText = dlItem.durationText,
                                                    )
                                                } else null
                                            if (matched != null) {
                                                openVideoPlayer(matched, false)
                                            } else if (dlItem.youtubeUrl.isNotBlank()) {
                                                openUrlDirectlyInApp(dlItem.youtubeUrl)
                                            }
                                        },
                                        onOpenSponsoredAd = openNextSponsoredAd,
                                    )
                                }

                                MainTab.YOU -> {
                                    val myFollowersCount = remember(allChannels, currentUserId, isSignedIn) {
                                        if (!isSignedIn || currentUserId.isBlank()) {
                                            0L
                                        } else {
                                            allChannels.firstOrNull { it.id == currentUserId }?.subscribersCount
                                                ?: allChannels.firstOrNull {
                                                    it.ownerId == currentUserId && it.youtubeChannelId.isBlank()
                                                }?.subscribersCount
                                                ?: 0L
                                        }
                                    }
                                    val linkedYtChannels = remember(allChannels, currentUserId) {
                                        val mine = allChannels.filter {
                                            it.youtubeChannelId.isNotBlank() &&
                                                (it.ownerId == currentUserId || it.ownerId == com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID)
                                        }
                                        mine.ifEmpty { allChannels.filter { it.youtubeChannelId.isNotBlank() } }
                                    }
                                    YouScreen(
                                        currentUserId = currentUserId,
                                        userProfile = userProfile,
                                        videos = allVideos,
                                        libraryEntries = libraryEntries,
                                        downloadedItems = downloadedItems,
                                        onViewChannelClick = {
                                            openChannel(effectiveChannelOwnerId)
                                        },
                                        onSubmitLinkClick = {
                                            previousTabBeforePublish = MainTab.YOU
                                            publishInitialMode = PublishMode.LONG_VIDEO
                                            currentTab = MainTab.PUBLISH
                                        },
                                        onOpenWalletClick = {},
                                        onSwitchAccountClick = if (isSignedIn) onSignOut else { { onOpenAuthModal(null) } },
                                        onOpenPlaylist = { filter ->
                                            activePlaylistFilter = filter
                                            secondaryDestination = SecondaryDestination.LIBRARY_PLAYLIST
                                        },
                                        onHistoryVideoClick = onOpenVideoDefault,
                                        onOpenSettings = { secondaryDestination = SecondaryDestination.SETTINGS },
                                        onOpenSearch = onOpenSearchScreen,
                                        onOpenNotifications = onOpenNotificationsScreen,
                                        isSignedIn = isSignedIn,
                                        effectiveOwnerId = effectiveChannelOwnerId,
                                        myFollowersCount = myFollowersCount,
                                        onSignUpToEarnClick = {
                                            onOpenAuthModal("Sign in with Gmail, SIM, or TikTok to publish links & sync your channel")
                                        },
                                        onQuickDownloadUrl = instantDownloadUrl,
                                        onQuickDownloadWithQuality = instantDownloadUrlWithQuality,
                                        onQuickDownloadOptionsUrl = openQuickDownloader,
                                        onQuickWatchUrl = openUrlDirectlyInApp,
                                        onOpenSponsoredAd = openNextSponsoredAd,
                                        linkedYouTubeChannels = linkedYtChannels,
                                        onOpenChannelClick = openChannel,
                                        onSyncYouTubeChannelClick = { ytCh ->
                                            viewModel.syncAllLinkedYouTubeChannels(
                                                force = true,
                                                specificChannelId = ytCh.id,
                                            )
                                        },
                                        onConnectYouTubeChannelClick = {
                                            viewModel.clearPublishError()
                                            showLinkYouTubeDialog = true
                                        },
                                        isSyncingChannel = isSyncingChannel,
                                        onEditProfile = { name, handle, bio, avatarUrl, onDone ->
                                            viewModel.updateChannel(name, handle, bio, avatarUrl, onDone)
                                        },
                                    )
                                }

                                MainTab.PUBLISH -> Unit
                            }
                        }
                    }

                    // Secondary destinations overlay layer
                    if (currentTab != MainTab.PUBLISH && secondaryDestination != SecondaryDestination.NONE) {
                        OpaqueOverlayContainer {
                            when (secondaryDestination) {
                                SecondaryDestination.SEARCH -> {
                                    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
                                    SearchScreen(
                                        query = searchQuery,
                                        videos = allVideos,
                                        onQueryChange = viewModel::updateSearchQuery,
                                        onBack = {
                                            viewModel.recordSearchTerm(searchQuery)
                                            secondaryDestination = SecondaryDestination.NONE
                                        },
                                        onVideoClick = { picked ->
                                            viewModel.recordSearchTerm(searchQuery)
                                            onOpenVideoDefault(picked)
                                        },
                                        onChannelClick = openChannel,
                                        onMoreClick = onOpenMoreSheet,
                                        onDownloadClick = onOpenDownloadSheet,
                                        libraryEntries = libraryEntries,
                                        channels = allChannels,
                                        onLikeVideoClick = onToggleLikeVideo,
                                        onShareVideoClick = shareVideo,
                                        onSubscribeVideoClick = subscribeForVideo,
                                        onOpenSponsoredAd = openNextSponsoredAd,
                                    )
                                }

                                SecondaryDestination.NOTIFICATIONS -> {
                                    LaunchedEffect(allVideos.size) {
                                        viewModel.markNotificationsSeen(allVideos.map { it.id })
                                    }
                                    NotificationsScreen(
                                        videos = allVideos,
                                        onBack = { secondaryDestination = SecondaryDestination.NONE },
                                        onVideoClick = {
                                            secondaryDestination = SecondaryDestination.NONE
                                            openVideoPlayer(it, false)
                                        },
                                        onWalletClick = {},
                                    )
                                }

                                SecondaryDestination.CHANNEL -> {
                                    val postsState by viewModel.postsState.collectAsStateWithLifecycle()
                                    val allPosts = (postsState as? UiState.Success)?.data.orEmpty()
                                    val targetChannelId = activeChannelId ?: effectiveChannelOwnerId
                                    val targetChannel = remember(allChannels, allVideos, userProfile, targetChannelId, effectiveChannelOwnerId) {
                                        com.example.data.model.resolveChannelForKeys(allChannels, targetChannelId)
                                            ?: if (targetChannelId != effectiveChannelOwnerId) {
                                            allVideos.firstOrNull {
                                                it.channelId == targetChannelId || it.ownerId == targetChannelId
                                            }?.let { v ->
                                                ChannelProfile(
                                                    id = targetChannelId,
                                                    ownerId = v.ownerId.ifBlank { targetChannelId },
                                                    name = v.channelName.ifBlank { "Creator" },
                                                    handle = v.channelHandle.ifBlank { "@creator" },
                                                    avatarUrl = v.channelAvatarUrl,
                                                    publicChannel = true,
                                                )
                                            }
                                        } else {
                                            userProfile?.let { up ->
                                                ChannelProfile(
                                                    id = effectiveChannelOwnerId,
                                                    ownerId = effectiveChannelOwnerId,
                                                    name = up.displayName.ifBlank { "SnackLink Creator" },
                                                    handle = up.handle.ifBlank { "@creator" },
                                                    avatarUrl = up.photoUrl,
                                                    bio = up.bio,
                                                    publicChannel = true,
                                                )
                                            }
                                        }
                                    }
                                    val isTargetChannelSub = remember(libraryEntries, targetChannel, targetChannelId) {
                                        val cId = targetChannel?.id ?: targetChannelId
                                        val oId = targetChannel?.ownerId ?: targetChannelId
                                        libraryEntries.any {
                                            it.parsedType == LibraryEntryType.SUBSCRIPTION &&
                                                (it.targetId == cId || it.targetId == oId)
                                        }
                                    }
                                    val isTargetBellEnabled = remember(mutedBellChannelIds, targetChannel, targetChannelId) {
                                        val cId = targetChannel?.id ?: targetChannelId
                                        val oId = targetChannel?.ownerId ?: targetChannelId
                                        (cId.isBlank() || cId !in mutedBellChannelIds) &&
                                            (oId.isBlank() || oId !in mutedBellChannelIds)
                                    }
                                    LaunchedEffect(targetChannelId) {
                                        val now = System.currentTimeMillis()
                                        val recentlySynced = targetChannel != null &&
                                            targetChannel.lastSyncedAtMs > 0L &&
                                            (now - targetChannel.lastSyncedAtMs) < 600_000L
                                        if (!recentlySynced &&
                                            (targetChannel?.youtubeChannelId?.isNotBlank() == true ||
                                                targetChannel?.youtubeChannelUrl?.isNotBlank() == true)
                                        ) {
                                            viewModel.syncAllLinkedYouTubeChannels(
                                                force = false,
                                                specificChannelId = targetChannel.id,
                                            )
                                        }
                                    }
                                    ChannelScreen(
                                        currentUserId = effectiveChannelOwnerId,
                                        channel = targetChannel,
                                        videos = allVideos,
                                        posts = allPosts,
                                        libraryEntries = libraryEntries,
                                        initialTab = channelInitialTab,
                                        isSyncingChannel = isSyncingChannel,
                                        onSyncChannelClick = { ch ->
                                            viewModel.syncAllLinkedYouTubeChannels(
                                                force = true,
                                                specificChannelId = ch.id,
                                            )
                                        },
                                        onConnectYouTubeChannelClick = {
                                            viewModel.clearPublishError()
                                            showLinkYouTubeDialog = true
                                        },
                                        onBack = { secondaryDestination = SecondaryDestination.NONE },
                                        onVideoClick = onOpenVideoDefault,
                                        onMoreVideoClick = onOpenMoreSheet,
                                        onOpenAnalyticsWallet = { secondaryDestination = SecondaryDestination.SETTINGS },
                                        onUpdateChannel = { name, handle, bio, avatarUrl, onDone ->
                                            viewModel.updateChannel(name, handle, bio, avatarUrl, onDone)
                                        },
                                        onToggleSubscribe = { ch ->
                                            viewModel.toggleSubscribe(
                                                channelId = ch.id,
                                                channelName = ch.name,
                                                channelAvatarUrl = ch.avatarUrl,
                                                fallbackOwnerId = ch.ownerId,
                                            )
                                        },
                                        isBellEnabled = isTargetBellEnabled,
                                        onBellClick = { ch ->
                                            viewModel.toggleChannelBell(
                                                channelId = ch.id,
                                                channelName = ch.name,
                                                channelAvatarUrl = ch.avatarUrl,
                                                fallbackOwnerId = ch.ownerId,
                                                currentlySubscribed = isTargetChannelSub,
                                            )
                                        },
                                        onLikeVideoClick = onToggleLikeVideo,
                                        onShareVideoClick = shareVideo,
                                        onDownloadVideoClick = onOpenDownloadSheet,
                                        onQuickDownloadUrl = instantDownloadUrl,
                                        onQuickDownloadWithQuality = instantDownloadUrlWithQuality,
                                        onQuickDownloadOptionsUrl = openQuickDownloader,
                                        onQuickWatchUrl = openUrlDirectlyInApp,
                                        onOpenInAppVideoUrl = openUrlDirectlyInApp,
                                        onOpenSearch = onOpenSearchScreen,
                                        onCreatePostClick = {
                                            secondaryDestination = SecondaryDestination.NONE
                                            previousTabBeforePublish = MainTab.YOU
                                            publishInitialMode = PublishMode.POST
                                            currentTab = MainTab.PUBLISH
                                        },
                                        onOpenSponsoredAd = openNextSponsoredAd,
                                        onOpenSettings = { secondaryDestination = SecondaryDestination.SETTINGS },
                                    )
                                }

                                SecondaryDestination.WALLET -> {
                                    LaunchedEffect(Unit) {
                                        secondaryDestination = SecondaryDestination.NONE
                                    }
                                }

                                SecondaryDestination.SETTINGS -> {
                                    val mySubscribersCount = remember(allChannels, currentUserId, isSignedIn) {
                                        if (!isSignedIn || currentUserId.isBlank()) {
                                            0L
                                        } else {
                                            allChannels.firstOrNull { it.id == currentUserId }?.subscribersCount
                                                ?: allChannels.firstOrNull {
                                                    it.ownerId == currentUserId && it.youtubeChannelId.isBlank()
                                                }?.subscribersCount
                                                ?: 0L
                                        }
                                    }
                                    val linkedYtChannels = remember(allChannels, currentUserId) {
                                        val mine = allChannels.filter {
                                            it.youtubeChannelId.isNotBlank() &&
                                                (it.ownerId == currentUserId || it.ownerId == com.example.data.offline.LinkedChannelLocalStore.GUEST_OWNER_ID)
                                        }
                                        mine.ifEmpty { allChannels.filter { it.youtubeChannelId.isNotBlank() } }
                                    }
                                    SettingsScreen(
                                        userProfile = userProfile,
                                        onBack = { secondaryDestination = SecondaryDestination.NONE },
                                        onOpenWalletPayouts = {},
                                        onSwitchAccount = if (isSignedIn) onSignOut else { { onOpenAuthModal(null) } },
                                        onClearHistory = viewModel::clearHistory,
                                        onUpdatePreferences = viewModel::updatePreferences,
                                        onNotify = viewModel::emitMessage,
                                        isSignedIn = isSignedIn,
                                        mySubscribersCount = mySubscribersCount,
                                        linkedYouTubeChannels = linkedYtChannels,
                                        isSyncingChannel = isSyncingChannel,
                                        onConnectYouTubeChannelClick = {
                                            viewModel.clearPublishError()
                                            showLinkYouTubeDialog = true
                                        },
                                        onSyncYouTubeChannelClick = { ytCh ->
                                            viewModel.syncAllLinkedYouTubeChannels(
                                                force = true,
                                                specificChannelId = ytCh.id,
                                            )
                                        },
                                        onOpenChannelClick = openChannel,
                                        onQuickDownloadUrl = instantDownloadUrl,
                                        onQuickDownloadWithQuality = instantDownloadUrlWithQuality,
                                        onOpenQuickDownloader = openQuickDownloader,
                                        onQuickWatchUrl = openUrlDirectlyInApp,
                                        onOpenDownloads = openAllDownloadsFolder,
                                        onOpenTutorial = { showTutorialDialog = true },
                                        onOpenLiveTv = {
                                            secondaryDestination = SecondaryDestination.NONE
                                            currentTab = MainTab.LIVE_TV
                                        },
                                        onOpenSponsoredAd = openNextSponsoredAd,
                                        onOpenCommunityPost = {
                                            secondaryDestination = SecondaryDestination.NONE
                                            previousTabBeforePublish = currentTab
                                            publishInitialMode = PublishMode.POST
                                            currentTab = MainTab.PUBLISH
                                        },
                                        onOpenLikedVideos = {
                                            activePlaylistFilter = PlaylistFilter.LIKED
                                            secondaryDestination = SecondaryDestination.LIBRARY_PLAYLIST
                                        },
                                        onOpenSubscribedChannels = {
                                            activePlaylistFilter = PlaylistFilter.SUBSCRIPTIONS
                                            secondaryDestination = SecondaryDestination.LIBRARY_PLAYLIST
                                        },
                                        savedDefaultCreatorAdUrl = userDefaultCreatorAd.adUrl,
                                        savedDefaultCreatorAdTitle = userDefaultCreatorAd.adTitle,
                                        onSaveDefaultCreatorAd = viewModel::saveUserDefaultCreatorAd,
                                    )
                                }

                                SecondaryDestination.LIBRARY_PLAYLIST -> {
                                    if (activePlaylistFilter == PlaylistFilter.SAVED) {
                                        DownloadsFolderScreen(
                                            downloads = downloadedItems,
                                            activeDownloadsFlow = viewModel.activeDownloads,
                                            allVideos = allVideos,
                                            isOnline = isOnline,
                                            onBack = { secondaryDestination = SecondaryDestination.NONE },
                                            onPlayDownloaded = { video ->
                                                openVideoPlayer(video, true)
                                            },
                                            onOpenInDeviceStorage = openDownloadedInDeviceStorage,
                                            onDeleteDownload = { item ->
                                                viewModel.removeVideoDownload(
                                                    VideoPost(
                                                        id = item.videoId,
                                                        title = item.title,
                                                        channelName = item.channelName,
                                                        youtubeUrl = item.youtubeUrl,
                                                        youtubeVideoId = item.youtubeVideoId,
                                                    )
                                                )
                                            },
                                            onQuickDownloadUrl = instantDownloadUrl,
                                            onQuickDownloadWithQuality = instantDownloadUrlWithQuality,
                                            onQuickDownloadOptionsUrl = openQuickDownloader,
                                            onQuickWatchUrl = openUrlDirectlyInApp,
                                            onDismissDownloadSlot = viewModel::dismissDownloadSlot,
                                            onPauseDownload = viewModel::pauseDownload,
                                            onResumeDownload = viewModel::resumeDownload,
                                            onPauseAllDownloads = viewModel::pauseAllDownloads,
                                            onResumeAllDownloads = viewModel::resumeAllDownloads,
                                            onOpenDownloadingItem = { dlItem ->
                                                val matched = allVideos.firstOrNull { it.id == dlItem.videoId }
                                                    ?: if (dlItem.youtubeUrl.isNotBlank() && YouTubeLinkParser.parse(dlItem.youtubeUrl) != null) {
                                                        VideoPost(
                                                            id = dlItem.videoId,
                                                            channelName = dlItem.channelName.ifBlank { "Creator" },
                                                            youtubeUrl = dlItem.youtubeUrl,
                                                            youtubeVideoId = dlItem.youtubeVideoId,
                                                            thumbnailUrl = dlItem.thumbnailUrl,
                                                            title = dlItem.title,
                                                            category = "Downloads",
                                                            durationText = dlItem.durationText,
                                                        )
                                                    } else null
                                                if (matched != null) {
                                                    openVideoPlayer(matched, false)
                                                } else if (dlItem.youtubeUrl.isNotBlank()) {
                                                    openUrlDirectlyInApp(dlItem.youtubeUrl)
                                                }
                                            },
                                            onOpenSponsoredAd = openNextSponsoredAd,
                                        )
                                    } else {
                                        PlaylistDetailScreen(
                                            filter = activePlaylistFilter,
                                            currentUserId = effectiveChannelOwnerId,
                                            videos = allVideos,
                                            libraryEntries = libraryEntries,
                                            onBack = { secondaryDestination = SecondaryDestination.NONE },
                                            onVideoClick = onOpenVideoDefault,
                                            onChannelClick = openChannel,
                                            onMoreClick = onOpenMoreSheet,
                                            onDownloadClick = onOpenDownloadSheet,
                                            channels = allChannels,
                                            onLikeVideoClick = onToggleLikeVideo,
                                            onShareVideoClick = shareVideo,
                                            onSubscribeVideoClick = subscribeForVideo,
                                            onUnsubscribeChannelClick = { ch ->
                                                viewModel.toggleSubscribe(
                                                    channelId = ch.id,
                                                    channelName = ch.name,
                                                    channelAvatarUrl = ch.avatarUrl,
                                                    fallbackOwnerId = ch.ownerId,
                                                )
                                            },
                                            onOpenSponsoredAd = openNextSponsoredAd,
                                        )
                                    }
                                }

                                SecondaryDestination.NONE -> Unit
                            }
                        }
                    }

                    // Active VideoPlayer overlay layer (renders expanded sheet OR persistent bottom mini-bar)
                    if (activeVideo != null) {
                        val commentsState by viewModel.activeCommentsState.collectAsStateWithLifecycle()
                        val activeComments = (commentsState as? UiState.Success)?.data.orEmpty()
                        val related = remember(allVideos, activeVideo, watchedVideoIds) {
                            com.example.data.model.CategoryRecommendationEngine.rankRelatedVideosForPlayer(
                                currentVideo = activeVideo,
                                allVideos = allVideos,
                                watchedVideoIds = watchedVideoIds,
                            )
                        }
                        val playerPlaylist = remember(allVideos, activeVideo, watchedVideoIds) {
                            com.example.data.model.CategoryRecommendationEngine.buildCategoryPlaylist(
                                currentVideo = activeVideo,
                                allVideos = allVideos,
                                watchedVideoIds = watchedVideoIds,
                            )
                        }
                        val prevIdx = remember(playerPlaylist, activeVideo.id) {
                            resolveAdjacentTrackIndex(playerPlaylist, activeVideo.id, -1)
                        }
                        val nextIdx = remember(playerPlaylist, activeVideo.id) {
                            resolveAdjacentTrackIndex(playerPlaylist, activeVideo.id, +1)
                        }
                        val switchPlayerTrack: (VideoPost) -> Unit = { target ->
                            checkAdForNextVideo(target.id)
                            offlineFallbackVideo = target
                            preferLocalPlayback = downloadedItems.any { it.videoId == target.id && it.hasLocalVideoFile } && !isOnline
                            isPlayerMinimized = false
                            viewModel.openVideo(target)
                            if (audioState.isAudioMode) {
                                startBackgroundAudio(target, 0L)
                            }
                        }
                        val downloadedForActive = remember(downloadedItems, activeVideo.id, activeVideo.youtubeVideoId) {
                            viewModel.findExistingDownload(activeVideo)
                                ?: downloadedItems.firstOrNull { it.videoId == activeVideo.id }
                        }
                        VideoPlayerScreen(
                            video = activeVideo,
                            relatedVideos = related,
                            comments = activeComments,
                            channels = allChannels,
                            libraryEntries = libraryEntries,
                            downloadedItem = downloadedForActive,
                            activeDownloadsFlow = viewModel.activeDownloads,
                            isOnline = isOnline,
                            forceLocalPlayer = preferLocalPlayback,
                            onRetryConnectivity = viewModel::refreshNetworkState,
                            onBack = {
                                finalizeTrackedVideoSession()
                                isPlayerMinimized = false
                                viewModel.closeVideo()
                            },
                            onMinimize = { _ ->
                                isPlayerMinimized = true
                            },
                            isMinimized = isPlayerMinimized,
                            miniBarBottomPaddingDp = miniBarBottomPaddingDp,
                            onRestoreFromMini = {
                                isPlayerMinimized = false
                            },
                            onCloseMini = {
                                finalizeTrackedVideoSession()
                                isPlayerMinimized = false
                                viewModel.closeVideo()
                                if (audioState.isAudioMode) {
                                    StreamTubeAudioController.switchToVideoMode()
                                }
                            },
                            isAdOverlayVisible = activeAdUrl != null,
                            activeAdUrl = if (!isPlayerMinimized) activeAdUrl else null,
                            activeAdCreative = activeAdUrl?.let {
                                creatorAdCreativeByUrl[it] ?: adScheduler.resolveCreativeForUrl(it)
                            },
                            onDismissInPlayerAd = dismissCurrentAd,
                            onTriggerMidRollAd = triggerMidRollAd,
                            onWatchSecondsTick = { vidId, sec ->
                                trackedVideoId = vidId
                                trackedVideoSeconds = sec
                                if (sec >= AdScheduleController.ONE_MINUTE_VIDEO_SECONDS) {
                                    adScheduler.recordCompletedOrOneMinVideo(vidId)
                                }
                            },
                                onLikeClick = {
                                    viewModel.toggleLike(activeVideo)
                                },
                                onDislikeClick = {
                                    viewModel.toggleDislike(activeVideo)
                                },
                                onShareClick = { shareVideo(activeVideo) },
                                onWatchLaterClick = { viewModel.toggleWatchLater(activeVideo) },
                                onDownloadClick = { downloadSheetVideo = activeVideo },
                                onSubscribeClick = { ch ->
                                    val resolvedChannelId = ch?.id?.takeIf { it.isNotBlank() }
                                        ?: activeVideo.channelId.ifBlank { activeVideo.ownerId }
                                    viewModel.toggleSubscribe(
                                        channelId = resolvedChannelId,
                                        channelName = ch?.name ?: activeVideo.channelName,
                                        channelAvatarUrl = ch?.avatarUrl ?: activeVideo.channelAvatarUrl,
                                        fallbackOwnerId = activeVideo.ownerId,
                                    )
                                },
                                isBellEnabled = (activeVideo.channelId.isBlank() || activeVideo.channelId !in mutedBellChannelIds) &&
                                    (activeVideo.ownerId.isBlank() || activeVideo.ownerId !in mutedBellChannelIds),
                                onBellClick = { ch ->
                                    val resolvedChannelId = ch?.id?.takeIf { it.isNotBlank() }
                                        ?: activeVideo.channelId.ifBlank { activeVideo.ownerId }
                                    val isSub = libraryEntries.any {
                                        it.parsedType == LibraryEntryType.SUBSCRIPTION &&
                                            (it.targetId == resolvedChannelId ||
                                                it.targetId == activeVideo.channelId ||
                                                (activeVideo.ownerId.isNotBlank() && it.targetId == activeVideo.ownerId))
                                    }
                                    viewModel.toggleChannelBell(
                                        channelId = resolvedChannelId,
                                        channelName = ch?.name ?: activeVideo.channelName,
                                        channelAvatarUrl = ch?.avatarUrl ?: activeVideo.channelAvatarUrl,
                                        fallbackOwnerId = activeVideo.ownerId,
                                        currentlySubscribed = isSub,
                                    )
                                },
                                onChannelClick = { openChannel(it) },
                                onOpenComments = { showCommentsSheet = true },
                                onSelectRelatedVideo = switchPlayerTrack,
                                onMoreRelatedClick = onOpenMoreSheet,
                                onDownloadRelatedClick = onOpenDownloadSheet,
                                onReportWatchTier = { tier, pct ->
                                    if (tier == com.example.data.model.WatchTier.FULL) {
                                        adScheduler.recordCompletedOrOneMinVideo(activeVideo.id)
                                    }
                                    viewModel.reportVideoWatchProgress(activeVideo, tier, pct)
                                },
                                onLikeRelatedClick = onToggleLikeVideo,
                                onShareRelatedClick = shareVideo,
                                onSubscribeRelatedClick = subscribeForVideo,
                                isFullscreen = isPlayerFullscreen,
                                audioState = audioState,
                                onToggleAudioMode = { enableAudio ->
                                    if (enableAudio) {
                                        startBackgroundAudio(activeVideo, 0L)
                                    } else {
                                        StreamTubeAudioController.switchToVideoMode()
                                    }
                                },
                                onStartAudioAtPosition = { startPosMs ->
                                    startBackgroundAudio(activeVideo, startPosMs)
                                },
                                onAudioTogglePlayPause = {
                                    StreamTubeAudioController.togglePlayPause(context)
                                },
                                onAudioSeekTo = { posMs ->
                                    StreamTubeAudioController.seekTo(posMs)
                                },
                                onNextTrack = {
                                    if (nextIdx in playerPlaylist.indices) {
                                        switchPlayerTrack(playerPlaylist[nextIdx])
                                    } else {
                                        StreamTubeAudioController.skipToNext(context)
                                    }
                                },
                                onPreviousTrack = {
                                    if (prevIdx in playerPlaylist.indices) {
                                        switchPlayerTrack(playerPlaylist[prevIdx])
                                    } else {
                                        StreamTubeAudioController.skipToPrevious(context)
                                    }
                                },
                                canPlayNext = nextIdx >= 0,
                                canPlayPrevious = prevIdx >= 0,
                                onToggleFullscreen = {
                                    val next = !isPlayerFullscreen
                                    fullscreenPreference = next
                                    hadOrientationOverride = next
                                    (context as? Activity)?.requestedOrientation = if (next) {
                                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                    } else {
                                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                    }
                                },
                                onFullscreenChanged = { fullscreen ->
                                    if (fullscreen != isPlayerFullscreen) {
                                        fullscreenPreference = fullscreen
                                        hadOrientationOverride = fullscreen
                                        (context as? Activity)?.requestedOrientation = if (fullscreen) {
                                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                        } else {
                                            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                        }
                                    }
                                },
                                onPlaybackSnapshotChanged = { posMs, _, manualPaused ->
                                    latestPlaybackPosMs = posMs
                                    latestManuallyPaused = manualPaused
                                },
                                onOpenSponsoredAd = openNextSponsoredAd,
                                onOpenDownloads = openAllDownloadsFolder,
                                onOpenInAppVideoUrl = openUrlDirectlyInApp,
                                onDurationResolved = viewModel::reportResolvedVideoDuration,
                                onOpenCreatorAd = openCreatorAdForVideo,
                        )
                    }

                    // Legacy Live TV overlay removed; 4th tab opens Downloads Folder directly.

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth(),
                    ) {
                        AnimatedVisibility(
                            visible = activeVideo == null &&
                                audioState.isAudioMode &&
                                audioState.currentVideo != null,
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                        ) {
                            MiniBackgroundAudioBar(
                                audioState = audioState,
                                onReopenPlayer = {
                                    audioState.currentVideo?.let { current ->
                                        offlineFallbackVideo = current
                                        preferLocalPlayback = downloadedItems.any {
                                            it.videoId == current.id && it.hasLocalVideoFile
                                        } && !isOnline
                                        isPlayerMinimized = false
                                        viewModel.openVideo(current)
                                    }
                                },
                                onTogglePlayPause = {
                                    StreamTubeAudioController.togglePlayPause(context)
                                },
                                onNextTrack = {
                                    StreamTubeAudioController.skipToNext(context)
                                },
                                onCloseAudio = {
                                    StreamTubeAudioController.switchToVideoMode()
                                    if (isPlayerMinimized) {
                                        isPlayerMinimized = false
                                        viewModel.closeVideo()
                                    }
                                },
                            )
                        }
                        if (!showChromeBars && !isPlayerFullscreen && activeTvChannel == null) {
                            YouTubeOfflineBottomBar(
                                isOnline = isOnline,
                                onRetryConnectivity = viewModel::refreshNetworkState,
                            )
                        }
                    }
            }
        }
        if (isBottomDockVisibleNow && activeAdUrl != null) {
            key(activeAdUrl) {
                val activeCreatorCreative = creatorAdCreativeByUrl[activeAdUrl]
                LiveStreamingAdDock(
                    adUrl = activeAdUrl,
                    creative = activeCreatorCreative ?: adScheduler.resolveCreativeForUrl(activeAdUrl),
                    allowCreatorAdUrl = !isLiveTvScreenActive && activeCreatorCreative != null,
                    startExpanded = liveDockExpandNonce > 0,
                    halfScreenMode = isLiveTvScreenActive,
                    onDismiss = dismissCurrentAd,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .zIndex(20f),
                )
            }
        }
    }
    }

    optionsSheetVideo?.let { sheetVideo ->
        val isWatchLater = libraryEntries.any {
            it.parsedType == LibraryEntryType.WATCH_LATER && it.targetId == sheetVideo.id
        }
        val isSaved = libraryEntries.any {
            it.parsedType == LibraryEntryType.SAVED && it.targetId == sheetVideo.id
        }
        VideoOptionsSheet(
            video = sheetVideo,
            isOwner = sheetVideo.ownerId == effectiveChannelOwnerId,
            isWatchLater = isWatchLater,
            isSaved = isSaved || downloadedItems.any { it.videoId == sheetVideo.id },
            onDismiss = { optionsSheetVideo = null },
            onSaveWatchLater = { viewModel.toggleWatchLater(sheetVideo) },
            onSaveDownloads = { downloadSheetVideo = sheetVideo },
            onShare = { shareVideo(sheetVideo) },
            onOpenChannel = { openChannel(sheetVideo.channelId) },
            onDelete = { viewModel.deleteVideo(sheetVideo.id) },
        )
    }

    downloadSheetVideo?.let { targetVideo ->
        DownloadQualityBottomSheet(
            video = targetVideo,
            existingDownload = downloadedItems.firstOrNull { it.videoId == targetVideo.id },
            onDismiss = { downloadSheetVideo = null },
            onStartDownload = { quality ->
                startDownloadDirect(targetVideo, quality)
            },
            onRemoveDownload = {
                viewModel.removeVideoDownload(targetVideo)
            },
            onOpenDownloadsFolder = {
                viewModel.closeVideo()
                activePlaylistFilter = PlaylistFilter.SAVED
                secondaryDestination = SecondaryDestination.LIBRARY_PLAYLIST
            },
            onProbeQualities = viewModel::probeDownloadQualities,
            onOpenSponsoredAd = openNextSponsoredAd,
        )
    }

    if (showCommentsSheet) {
        val activeCommentsVideoId by viewModel.activeCommentsVideoId.collectAsStateWithLifecycle()
        val targetCommentsVideoId = activeCommentsVideoId
        if (targetCommentsVideoId != null) {
            val commentsState by viewModel.activeCommentsState.collectAsStateWithLifecycle()
            val activeComments = (commentsState as? UiState.Success)?.data.orEmpty()
            CommentsBottomSheet(
                comments = activeComments,
                onDismiss = { showCommentsSheet = false },
                onSendComment = { text ->
                    requireGmailAuth("Sign in with Gmail, SIM, or TikTok to post comments") {
                        viewModel.addComment(targetCommentsVideoId, text)
                    }
                },
            )
        }
    }

    // Legacy TV directory dialog removed; 4th tab opens Downloads Folder directly.

    if (showTutorialDialog) {
        TutorialGuideDialog(
            onDismiss = { showTutorialDialog = false },
            onOpenLiveTv = {
                viewModel.closeVideo()
                secondaryDestination = SecondaryDestination.NONE
                liveTvHubMode = 0
                currentTab = MainTab.LIVE_TV
            },
        )
    }

    if (showLinkYouTubeDialog) {
        LinkYouTubeChannelDialog(
            isSyncing = isSyncingChannel,
            errorMessage = publishError,
            savedDefaultCreatorAdUrl = userDefaultCreatorAd.adUrl,
            savedDefaultCreatorAdTitle = userDefaultCreatorAd.adTitle,
            onClearError = viewModel::clearPublishError,
            onDismiss = {
                viewModel.clearPublishError()
                showLinkYouTubeDialog = false
            },
            onLinkChannel = { channelUrlOrHandle, creatorAdUrl, creatorAdTitle ->
                viewModel.linkAndSyncYouTubeChannel(
                    channelUrlOrHandle = channelUrlOrHandle,
                    creatorAdUrl = creatorAdUrl,
                    creatorAdTitle = creatorAdTitle,
                ) { linkedChannel, _ ->
                    showLinkYouTubeDialog = false
                    channelInitialTab = 0
                    viewModel.setActiveChannel(linkedChannel.id)
                    currentTab = MainTab.YOU
                    secondaryDestination = SecondaryDestination.CHANNEL
                }
            },
        )
    }

    if (showQuickPasteLinkDialog) {
        var pastedInput by remember { mutableStateOf("") }
        var pasteError by remember { mutableStateOf<String?>(null) }
        val resolveValidUrl: () -> String? = {
            val cleaned = SocialMediaLinkHelper.extractOrCleanUrl(pastedInput)
            if (cleaned.isNotBlank() && SocialMediaLinkHelper.isValidHttpUrl(cleaned)) {
                cleaned
            } else {
                pasteError = "Please paste a valid YouTube, Shorts, TikTok, Instagram, Facebook, X, or MP4 link."
                null
            }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showQuickPasteLinkDialog = false },
            containerColor = com.example.ui.theme.YtSurface,
            titleContentColor = com.example.ui.theme.YtTextPrimary,
            textContentColor = com.example.ui.theme.YtTextSecondary,
            title = {
                androidx.compose.material3.Text(
                    text = "Paste Video Link",
                    style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                    color = com.example.ui.theme.YtTextPrimary,
                )
            },
            text = {
                Column {
                    androidx.compose.material3.Text(
                        text = "Supports YouTube, Shorts, TikTok, Instagram, Facebook, X & direct MP4 links.",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = com.example.ui.theme.YtTextSecondary,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = pastedInput,
                        onValueChange = {
                            pastedInput = it
                            pasteError = null
                        },
                        singleLine = true,
                        label = { androidx.compose.material3.Text("Video URL") },
                        placeholder = { androidx.compose.material3.Text("https://...") },
                        isError = pasteError != null,
                        supportingText = pasteError?.let { msg ->
                            { androidx.compose.material3.Text(msg) }
                        },
                        trailingIcon = {
                            androidx.compose.material3.IconButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    val clipText = cm?.primaryClip
                                        ?.takeIf { it.itemCount > 0 }
                                        ?.getItemAt(0)
                                        ?.coerceToText(context)
                                        ?.toString()
                                        ?.trim()
                                        .orEmpty()
                                    if (clipText.isNotEmpty()) {
                                        pastedInput = clipText
                                        pasteError = null
                                    } else {
                                        pasteError = "Clipboard is empty."
                                    }
                                },
                                modifier = Modifier.testTag("quick_paste_clipboard_button"),
                            ) {
                                androidx.compose.material3.Icon(
                                    imageVector = Icons.Filled.ContentPaste,
                                    contentDescription = "Paste from clipboard",
                                    tint = com.example.ui.theme.YtTextPrimary,
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_paste_link_input"),
                    )
                }
            },
            confirmButton = {
                androidx.compose.foundation.layout.Row(
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            val validUrl = resolveValidUrl() ?: return@OutlinedButton
                            showQuickPasteLinkDialog = false
                            openUrlDirectlyInApp(validUrl)
                        },
                        modifier = Modifier.testTag("quick_paste_watch_button"),
                    ) {
                        androidx.compose.material3.Text("Watch")
                    }
                    androidx.compose.material3.Button(
                        onClick = {
                            val validUrl = resolveValidUrl() ?: return@Button
                            showQuickPasteLinkDialog = false
                            openQuickDownloader(validUrl)
                        },
                        modifier = Modifier.testTag("quick_paste_download_button"),
                    ) {
                        androidx.compose.material3.Text("Download MP4")
                    }
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { showQuickPasteLinkDialog = false },
                    modifier = Modifier.testTag("quick_paste_cancel_button"),
                ) {
                    androidx.compose.material3.Text("Cancel")
                }
            },
        )
    }

    val activeSheetUrl = pendingSharedUrl ?: manualDownloaderUrl
    if (!activeSheetUrl.isNullOrBlank()) {
        val dismissSheet = {
            if (pendingSharedUrl != null) onConsumeSharedUrl()
            manualDownloaderUrl = null
        }
        ShareReceiverDownloadSheet(
            sharedUrl = activeSheetUrl,
            onDismiss = dismissSheet,
            onDownloadNow = { video, quality ->
                startDownloadDirect(video, quality)
                dismissSheet()
            },
            onPublishToProfile = { canonicalUrl, title, thumbUrl, duration, cat, videoType ->
                dismissSheet()
                viewModel.publishVideo(
                    youtubeUrl = canonicalUrl,
                    title = title,
                    description = "",
                    category = cat,
                    durationText = duration,
                    videoType = videoType,
                    thumbnailUrl = thumbUrl,
                ) { _ ->
                    viewModel.closeVideo()
                    viewModel.setActiveChannel(effectiveChannelOwnerId)
                    currentTab = MainTab.YOU
                    secondaryDestination = SecondaryDestination.CHANNEL
                }
            },
            onProbeQualities = viewModel::probeDownloadQualities,
            onOpenSponsoredAd = openNextSponsoredAd,
            onWatchInApp = { targetVideo ->
                dismissSheet()
                checkAdForNextVideo(targetVideo.id)
                offlineFallbackVideo = targetVideo
                preferLocalPlayback = false
                isPlayerMinimized = false
                viewModel.openVideo(targetVideo)
            },
        )
    }

    if (activeAdUrl != null &&
        !isLiveStreamingAdContext &&
        !isLiveTvScreenActive &&
        !isInPlayerAdHandledByVideoScreen
    ) {
        key(activeAdUrl) {
            val activeCreatorCreative = creatorAdCreativeByUrl[activeAdUrl]
            SponsoredAdOverlayDialog(
                adUrl = activeAdUrl,
                creative = activeCreatorCreative ?: adScheduler.resolveCreativeForUrl(activeAdUrl),
                allowCreatorAdUrl = activeCreatorCreative != null,
                onDismiss = dismissCurrentAd,
            )
        }
    }
}

internal fun resolveAdQueueOnTrigger(
    currentQueue: List<String>,
    incomingUrls: List<String>,
    replaceExisting: Boolean,
): List<String> {
    val valid = incomingUrls.filter { AdScheduleController.isSafeWebNavigationUrl(it) }.distinct()
    if (valid.isEmpty()) return currentQueue
    if (replaceExisting) {
        val remaining = currentQueue.filterNot { it in valid }
        return valid + remaining
    }
    return if (currentQueue.isEmpty()) valid else currentQueue
}

fun shouldAutoRedirectToDownloadsWhenOffline(
    isOnline: Boolean,
    isAlreadyInDownloadsFolder: Boolean,
    hasHandledCurrentOfflineEpisode: Boolean,
    isPlayingLocalMediaInForeground: Boolean,
): Boolean = !isOnline &&
    !isAlreadyInDownloadsFolder &&
    !hasHandledCurrentOfflineEpisode &&
    !isPlayingLocalMediaInForeground

@Composable
private fun OpaqueOverlayContainer(
    content: @Composable () -> Unit,
) {
    val blockerInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(YtBackground)
            .clickable(
                interactionSource = blockerInteraction,
                indication = null,
                onClick = {},
            ),
    ) {
        content()
    }
}

@Composable
private fun MiniBackgroundAudioBar(
    audioState: AudioPlayerUiState,
    onReopenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextTrack: () -> Unit,
    onCloseAudio: () -> Unit,
) {
    val track = audioState.currentVideo ?: return
    Surface(
        color = YtSurface,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onReopenPlayer)
            .testTag("mini_audio_player_bar"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = YtDivider, thickness = 0.5.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (track.thumbnailUrl.isNotBlank()) {
                    AsyncImage(
                        model = track.thumbnailUrl,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(YtRed),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Headphones,
                            contentDescription = "Audio",
                            tint = Color.White,
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = YtTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            audioState.errorMessage != null -> audioState.errorMessage
                            audioState.isPreparing -> "Loading background audio..."
                            audioState.isPlaying -> "Audio Playing • Screen-Off Ready"
                            else -> "Audio Paused • ${track.channelName}"
                        },
                        color = YtTextSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_audio_play_pause_button"),
                ) {
                    Icon(
                        imageVector = if (audioState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (audioState.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                    )
                }

                if (audioState.hasNext) {
                    IconButton(
                        onClick = onNextTrack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini_audio_next_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.SkipNext,
                            contentDescription = "Next Audio",
                            tint = Color.White,
                        )
                    }
                }

                IconButton(
                    onClick = onCloseAudio,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_audio_close_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Stop Audio",
                        tint = YtTextSecondary,
                    )
                }
            }
        }
    }
}

package com.farshidrezaei.ccloudplus.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import kotlin.math.abs
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.Forward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.farshidrezaei.ccloudplus.data.model.SubtitleSettings
import com.farshidrezaei.ccloudplus.data.model.VideoPlayerSettings
import com.farshidrezaei.ccloudplus.data.model.FontSettings
import com.farshidrezaei.ccloudplus.data.model.WatchedEpisode
import com.farshidrezaei.ccloudplus.core.utils.StorageUtils
import com.farshidrezaei.ccloudplus.core.theme.CCloudColors
import com.farshidrezaei.ccloudplus.core.theme.DarkColorPalette
import com.farshidrezaei.ccloudplus.core.theme.FontManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Extension function to set subtitle text size on PlayerView
fun PlayerView.setSubtitleTextSize(spSize: Float) {
    // Convert sp to pixels
    val displayMetrics = context.resources.displayMetrics
    val pixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, spSize, displayMetrics)
    
    // Set the subtitle text size
    subtitleView?.setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, pixels)
}

// Extension function to set subtitle colors and font
fun PlayerView.setSubtitleColors(settings: SubtitleSettings, typeface: Typeface? = null) {
    // Create a custom CaptionStyleCompat with the typeface
    // Use transparent background as default
    val style = CaptionStyleCompat(
        settings.textColor,
        android.graphics.Color.TRANSPARENT, // Always use transparent background
        settings.borderColor,
        CaptionStyleCompat.EDGE_TYPE_OUTLINE,
        settings.borderColor,
        typeface
    )
    subtitleView?.setStyle(style)
    
    // Note: ExoPlayer's subtitle rendering has limited support for custom fonts.
    // The font may not be applied to all subtitle formats or on all Android versions.
    // This is a known limitation of ExoPlayer's subtitle rendering system.
}

class VideoPlayerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_VIDEO_URL = "video_url"
        const val EXTRA_SERIES_ID = "series_id"
        const val EXTRA_SEASON_ID = "season_id"
        const val EXTRA_EPISODE_ID = "episode_id"
        const val REQUEST_WRITE_SETTINGS = 1001
        
        fun start(context: Context, videoUrl: String) {
            val intent = Intent(context, VideoPlayerActivity::class.java).apply {
                putExtra(EXTRA_VIDEO_URL, videoUrl)
            }
            context.startActivity(intent)
        }
        
        fun startWithEpisodeInfo(context: Context, videoUrl: String, seriesId: Int, seasonId: Int, episodeId: Int) {
            val intent = Intent(context, VideoPlayerActivity::class.java).apply {
                putExtra(EXTRA_VIDEO_URL, videoUrl)
                putExtra(EXTRA_SERIES_ID, seriesId)
                putExtra(EXTRA_SEASON_ID, seasonId)
                putExtra(EXTRA_EPISODE_ID, episodeId)
            }
            context.startActivity(intent)
        }
    }
    
    private var exoPlayer: ExoPlayer? = null
    private var videoUrl: String? = null
    private var seriesId: Int? = null
    private var seasonId: Int? = null
    private var episodeId: Int? = null
    private var playerInitialized = false
    private var isActivityResumed = false
    private var hasMarkedAsWatched = false
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Set fullscreen landscape mode
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        
        // Enable immersive full-screen mode
        enableFullScreenMode()
        
        // Keep screen on while in video player
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        
        videoUrl = intent.getStringExtra(EXTRA_VIDEO_URL) ?: intent.getStringExtra("video_url")
        val videoTitle = intent.getStringExtra("video_title") ?: ""
        val mediaId = intent.getIntExtra("media_id", 0)
        val mediaType = intent.getStringExtra("media_type") ?: "movie"
        val mediaPoster = intent.getStringExtra("media_poster") ?: ""
        val seekTo = intent.getLongExtra("seek_to", 0L)
        seriesId = intent.getIntExtra(EXTRA_SERIES_ID, -1).takeIf { it != -1 }
        seasonId = intent.getIntExtra(EXTRA_SEASON_ID, -1).takeIf { it != -1 }
        episodeId = intent.getIntExtra(EXTRA_EPISODE_ID, -1).takeIf { it != -1 }
        
        if (videoUrl != null) {
            setContent {
                VideoPlayerScreen(
                    videoUrl = videoUrl!!,
                    videoTitle = videoTitle,
                    mediaId = mediaId,
                    mediaType = mediaType,
                    mediaPoster = mediaPoster,
                    seekTo = seekTo,
                    seriesId = seriesId,
                    seasonId = seasonId,
                    episodeId = episodeId,
                    onBack = this::finish
                ) { player ->
                    exoPlayer = player
                    playerInitialized = true
                }
            }
        } else {
            finish()
        }
    }
    
    // Handle TV remote control key events
    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        try {
            exoPlayer?.let { player ->
                when (keyCode) {
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER -> {
                        player.playWhenReady = !player.playWhenReady
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                        player.playWhenReady = true
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        player.playWhenReady = false
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                        val newPosition = (player.currentPosition - 10000).coerceAtLeast(0L) // Rewind 10 seconds
                        player.seekTo(newPosition)
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        val newPosition = (player.currentPosition + 10000).coerceAtMost(player.duration) // Forward 10 seconds
                        player.seekTo(newPosition)
                        return true
                    }
                    android.view.KeyEvent.KEYCODE_BACK -> {
                        finish()
                        return true
                    }
                }
            }
        } catch (e: Exception) {
            // Ignore key event errors
        }
        return super.onKeyDown(keyCode, event)
    }
    
    private fun enableFullScreenMode() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                // For Android 11 and above
                window.insetsController?.let { controller ->
                    controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                    controller.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                // For Android 4.4 to Android 10
                @Suppress("DEPRECATION")
                window.decorView.systemUiVisibility = (
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
            } else {
                // For even older versions
                @Suppress("DEPRECATION")
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            }
        } catch (e: Exception) {
            // Fallback to basic fullscreen if there's an issue
            try {
                @Suppress("DEPRECATION")
                window.addFlags(android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN)
            } catch (e2: Exception) {
                // Ignore fullscreen errors
            }
        }
    }
    
    override fun onDestroy() {
        super.onDestroy()
        try {
            exoPlayer?.release()
        } catch (e: Exception) {
            // Ignore any exceptions during release
        }
        exoPlayer = null
        playerInitialized = false
        
        // Remove keep screen on flag to conserve battery
        try {
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } catch (e: Exception) {
            // Ignore flag clear errors
        }
    }
    
    override fun onResume() {
        super.onResume()
        isActivityResumed = true
        // Re-enable full-screen mode when resuming
        try {
            enableFullScreenMode()
        } catch (e: Exception) {
            // Ignore fullscreen errors
        }
        
        // Player will remain paused until user manually starts it
        try {
            if (playerInitialized && exoPlayer != null) {
                // Keep player paused - let user manually start playback
                exoPlayer?.playWhenReady = false
            }
        } catch (e: Exception) {
            // Ignore player state errors
        }
    }
    
    override fun onPause() {
        super.onPause()
        isActivityResumed = false
        
        // Stop player completely when activity pauses (app switch or screen off)
        try {
            if (playerInitialized && exoPlayer != null) {
                exoPlayer?.playWhenReady = false
                // Note: currentPosition is managed in the Composable scope
                // Player will remain paused until user manually starts it
            }
        } catch (e: Exception) {
            // Ignore player stop errors
        }
    }
}

@Composable
fun VideoPlayerScreen(
    videoUrl: String,
    videoTitle: String = "",
    mediaId: Int = 0,
    mediaType: String = "movie",
    mediaPoster: String = "",
    seekTo: Long = 0L,
    seriesId: Int?,
    seasonId: Int?,
    episodeId: Int?,
    onBack: () -> Unit,
    onPlayerReady: (ExoPlayer) -> Unit
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(true) }
    var currentPosition by remember { mutableStateOf(0L) }
    var bufferedPosition by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var showControls by remember { mutableStateOf(true) }
    var isSeeking by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var isRetrying by remember { mutableStateOf(false) }
    var retryPosition by remember { mutableStateOf(0L) }
    var isNetworkAvailable by remember {
        mutableStateOf(
            try {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
                val network = cm.activeNetwork
                val caps = cm.getNetworkCapabilities(network)
                caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            } catch (e: Exception) {
                true
            }
        )
    }
    var showForwardIndicator by remember { mutableStateOf(false) }
    var showRewindIndicator by remember { mutableStateOf(false) }
    var wasPlayingBeforeSeek by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableStateOf(1.0f) }
    var showSpeedDropdown by remember { mutableStateOf(false) }
    var playerInitialized by remember { mutableStateOf(false) }
    var hasMarkedAsWatched by remember { mutableStateOf(false) }
    var hasResumedSeek by remember { mutableStateOf(false) }
    var resizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    
    // Track selection state
    var showTrackSelectionDialog by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var trackSelector by remember { mutableStateOf<DefaultTrackSelector?>(null) }
    
    // Predefined playback speed options
    val speedOptions = remember {
        listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f, 3.5f)
    }
    
    // Load font settings
    val fontSettings = remember(context) {
        try {
            StorageUtils.loadFontSettings(context)
        } catch (e: Exception) {
            com.farshidrezaei.ccloudplus.data.model.FontSettings.DEFAULT
        }
    }
    
    // Load custom font typeface
    val customTypeface = remember(fontSettings.fontType) {
        try {
            when (fontSettings.fontType) {
                com.farshidrezaei.ccloudplus.data.model.FontType.DEFAULT -> null
                com.farshidrezaei.ccloudplus.data.model.FontType.VAZIRMATN -> {
                    try {
                        // Load the Vazirmatn font from assets
                        Typeface.createFromAsset(context.assets, "font/vazirmatn_regular.ttf")
                    } catch (e: Exception) {
                        null
                    }
                }
            }
        } catch (e: Exception) {
            null
        }
    }
    
    // Load video player settings (without affecting playback speed)
    val videoPlayerSettings = remember(context) {
        try {
            StorageUtils.loadVideoPlayerSettings(context)
        } catch (e: Exception) {
            com.farshidrezaei.ccloudplus.data.model.VideoPlayerSettings.DEFAULT
        }
    }
    
    // Load subtitle settings
    val subtitleSettings = remember(context) {
        try {
            StorageUtils.loadSubtitleSettings(context)
        } catch (e: Exception) {
            SubtitleSettings.getDefaultSettings(context)
        }
    }
    
    val exoPlayer = remember(context) {
        try {
            // Create track selector for track selection
            val selector = DefaultTrackSelector(context)
            trackSelector = selector
            
            ExoPlayerManager.createOptimizedPlayer(context, selector).apply {
                    try {
                        setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
                        prepare()
                        // If we're retrying, seek to the current position
                        if (isRetrying && currentPosition > 0) {
                            seekTo(currentPosition)
                        }
                        playWhenReady = isPlaying // Start with current play state
                        // Set initial playback speed
                        setPlaybackSpeed(playbackSpeed)
                    } catch (e: Exception) {
                        // Don't show error, just mark as retrying
                        isRetrying = true
                        isBuffering = true
                    }
                }
        } catch (e: Exception) {
            // Don't show error, just mark as retrying
            isRetrying = true
            null
        }
    }
    
    // Listen to track changes
    val trackListener = remember(exoPlayer) {
        object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                currentTracks = tracks
            }
        }
    }
    
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null) return@LaunchedEffect
        
        try {
            exoPlayer.addListener(trackListener)
        } catch (e: Exception) {
            // Ignore listener errors
        }
    }
    
    LaunchedEffect(duration) {
        if (!hasResumedSeek && seekTo > 0 && duration > 0) {
            hasResumedSeek = true
            exoPlayer?.seekTo(seekTo)
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                exoPlayer?.let { p ->
                    val pos = p.currentPosition
                    val dur = p.duration
                    if (mediaId > 0 && dur > 0) {
                        StorageUtils.savePlaybackPosition(
                            context, mediaId, mediaType, videoTitle, mediaPoster, videoUrl,
                            pos, dur, seriesId ?: 0, seasonId ?: 0, episodeId ?: 0
                        )
                    }
                }
                exoPlayer?.removeListener(trackListener)
            } catch (e: Exception) {
                // Ignore listener removal errors
            }
        }
    }

    // Periodic continue watching progress saver
    LaunchedEffect(isPlaying, exoPlayer) {
        while (isPlaying) {
            delay(5000)
            exoPlayer?.let { p ->
                val pos = p.currentPosition
                val dur = p.duration
                if (mediaId > 0 && dur > 0) {
                    StorageUtils.savePlaybackPosition(
                        context, mediaId, mediaType, videoTitle, mediaPoster, videoUrl,
                        pos, dur, seriesId ?: 0, seasonId ?: 0, episodeId ?: 0
                    )
                }
            }
        }
    }
    
    // Notify activity of player reference
    LaunchedEffect(Unit) {
        try {
            exoPlayer?.let { onPlayerReady(it) }
            playerInitialized = true
        } catch (e: Exception) {
            // Ignore callback errors
        }
    }
    
    // Update player state and mark episode as watched
    LaunchedEffect(isPlaying, exoPlayer) {
        try {
            exoPlayer?.playWhenReady = isPlaying
            
            // Mark episode as watched when playback starts (only once)
            if (isPlaying && !hasMarkedAsWatched && seriesId != null && seasonId != null && episodeId != null) {
                try {
                    val watchedEpisode = WatchedEpisode(
                        seriesId = seriesId!!,
                        seasonId = seasonId!!,
                        episodeId = episodeId!!
                    )
                    StorageUtils.saveWatchedEpisode(context, watchedEpisode)
                    hasMarkedAsWatched = true
                } catch (e: Exception) {
                    // Ignore storage errors
                }
            }
        } catch (e: Exception) {
            // Ignore player state errors
        }
    }
    
    // Update playback speed when it changes
    LaunchedEffect(playbackSpeed, exoPlayer) {
        try {
            exoPlayer?.setPlaybackSpeed(playbackSpeed)
        } catch (e: Exception) {
            // Ignore playback speed errors
        }
    }
    
    // Monitor network connectivity for automatic seamless recovery
    DisposableEffect(context) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                isNetworkAvailable = true
            }

            override fun onLost(network: Network) {
                val active = cm?.activeNetwork
                val caps = cm?.getNetworkCapabilities(active)
                isNetworkAvailable = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            }
        }
        try {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(request, callback)
        } catch (e: Exception) {
            // Ignore registration errors
        }
        onDispose {
            try {
                cm?.unregisterNetworkCallback(callback)
            } catch (e: Exception) {
                // Ignore unregistration errors
            }
        }
    }

    // Automatically retry playback when network is available and player errored
    LaunchedEffect(isRetrying, isNetworkAvailable, exoPlayer) {
        if (!isRetrying || exoPlayer == null) return@LaunchedEffect
        while (isRetrying) {
            if (isNetworkAvailable) {
                try {
                    val resumePos = maxOf(retryPosition, currentPosition)
                    exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
                    exoPlayer.prepare()
                    if (resumePos > 0) {
                        exoPlayer.seekTo(resumePos)
                    }
                    exoPlayer.playWhenReady = isPlaying
                    // Wait before next attempt if it doesn't reach STATE_READY
                    delay(3000)
                } catch (e: Exception) {
                    delay(3000)
                }
            } else {
                // Wait until network becomes available (LaunchedEffect restarts on change)
                delay(1000)
            }
        }
    }

    // Listen to player events and handle cleanup
    val playerListener = remember(exoPlayer) {
        object : Player.Listener {
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // Keep user/system play intent in sync without overwriting it during buffering
                if (!isSeeking && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    isPlaying = playWhenReady
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                try {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            isBuffering = true
                        }
                        Player.STATE_READY -> {
                            isBuffering = false
                            isRetrying = false
                            playerError = null
                            duration = exoPlayer?.duration ?: 0L
                            exoPlayer?.playWhenReady = isPlaying
                        }
                        Player.STATE_ENDED -> {
                            isBuffering = false
                            isPlaying = false
                        }
                        Player.STATE_IDLE -> {
                            isBuffering = isRetrying
                        }
                    }
                } catch (e: Exception) {
                    // Ignore state errors
                }
            }
            
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                try {
                    if (!isSeeking) {
                        currentPosition = exoPlayer?.currentPosition ?: 0L
                    }
                } catch (e: Exception) {
                    // Ignore position errors
                }
            }
            
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // Enter loading/retrying state without pausing user intent (isPlaying stays intact)
                retryPosition = maxOf(currentPosition, exoPlayer?.currentPosition ?: 0L)
                isRetrying = true
                isBuffering = true
                playerError = error.message
            }
        }
    }
    
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null) return@LaunchedEffect
        
        try {
            exoPlayer.addListener(playerListener)
        } catch (e: Exception) {
            // Ignore listener errors
        }
    }
    
    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                exoPlayer?.removeListener(playerListener)
            } catch (e: Exception) {
                // Ignore listener removal errors
            }
        }
    }
    
    // Periodically update the current position and buffered position for real-time progress tracking
    LaunchedEffect(exoPlayer) {
        if (exoPlayer == null) return@LaunchedEffect
        
        try {
            while (true) {
                delay(100) // Update every 100ms for smooth progress tracking
                try {
                    exoPlayer?.let { player ->
                        bufferedPosition = player.bufferedPosition.coerceAtLeast(0L)
                        if (isPlaying && !isSeeking && player.isPlaying) {
                            currentPosition = player.currentPosition
                            duration = player.duration
                        }
                    }
                } catch (e: Exception) {
                    // Ignore position/duration errors
                }
            }
        } catch (e: Exception) {
            // Ignore coroutine errors
        }
    }
    
    // Hide controls after a delay
    LaunchedEffect(showControls, isPlaying) {
        try {
            if (showControls && isPlaying) {
                delay(3000) // Hide controls after 3 seconds
                showControls = false
            }
        } catch (e: Exception) {
            // Ignore delay errors
        }
    }
    
    // Hide forward/rewind indicators after a delay
    LaunchedEffect(showForwardIndicator) {
        try {
            if (showForwardIndicator) {
                delay(500) // Hide after 500ms
                showForwardIndicator = false
            }
        } catch (e: Exception) {
            // Ignore delay errors
        }
    }
    
    LaunchedEffect(showRewindIndicator) {
        try {
            if (showRewindIndicator) {
                delay(500) // Hide after 500ms
                showRewindIndicator = false
            }
        } catch (e: Exception) {
            // Ignore delay errors
        }
    }
    
    // Clean up player
    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                exoPlayer?.release()
            } catch (e: Exception) {
                // Ignore release errors
            }
        }
    }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                try {
                    detectTapGestures(
                        onDoubleTap = { offset -> 
                            // Calculate if the tap is on the left or right side
                            val screenWidth = size.width
                            val tapX = offset.x
                            
                            // Store the playing state before seeking
                            wasPlayingBeforeSeek = isPlaying
                            isSeeking = true
                            
                            if (tapX < screenWidth / 2) {
                                // Left side - rewind specified seconds
                                try {
                                    exoPlayer?.let { player ->
                                        val seekTimeMs = videoPlayerSettings.seekTimeSeconds * 1000L
                                        val newPosition = (player.currentPosition - seekTimeMs).coerceAtLeast(0L)
                                        player.seekTo(newPosition)
                                        currentPosition = newPosition
                                        showRewindIndicator = true
                                        // Keep the player playing during seeking if it was playing before
                                        if (wasPlayingBeforeSeek) {
                                            player.playWhenReady = true
                                        }
                                    }
                                } catch (e: Exception) {
                                    // Ignore seek errors
                                }
                            } else {
                                // Right side - forward specified seconds
                                try {
                                    exoPlayer?.let { player ->
                                        val seekTimeMs = videoPlayerSettings.seekTimeSeconds * 1000L
                                        val newPosition = (player.currentPosition + seekTimeMs).coerceAtMost(player.duration)
                                        player.seekTo(newPosition)
                                        currentPosition = newPosition
                                        showForwardIndicator = true
                                        // Keep the player playing during seeking if it was playing before
                                        if (wasPlayingBeforeSeek) {
                                            player.playWhenReady = true
                                        }
                                    }
                                } catch (e: Exception) {
                                    // Ignore seek errors
                                }
                            }
                            
                            // Reset seeking state after a short delay using a coroutine scope
                            CoroutineScope(Dispatchers.Main).launch {
                                try {
                                    delay(500) // Reset after 500ms
                                    isSeeking = false
                                    // Restore the playing state after seeking is finished
                                    try {
                                        exoPlayer?.playWhenReady = wasPlayingBeforeSeek
                                        // Update isPlaying state to match the player's actual state
                                        isPlaying = wasPlayingBeforeSeek
                                    } catch (e: Exception) {
                                        // Ignore errors
                                    }
                                } catch (e: Exception) {
                                    // Ignore delay errors
                                }
                            }
                        },
                        onTap = {
                            showControls = !showControls
                            // Reset the auto-hide timer when controls are shown
                            if (showControls && isPlaying) {
                                // The LaunchedEffect above will handle the auto-hide
                            }
                        }
                    )
                } catch (e: Exception) {
                    // Ignore gesture detection errors
                }
            }
    ) {
        // Check if player is initialized
        if (exoPlayer == null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Initializing player...",
                    color = Color.White,
                    modifier = Modifier.padding(16.dp)
                )
            }
            return@Box
        }
        
        // Video player
        AndroidView(
            factory = { ctx ->
                try {
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false // We're using our own controls
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        // Make the player view fill the entire screen
                        this.resizeMode = resizeMode
                        
                        // Apply subtitle settings to the player view
                        // Set subtitle styling with custom font
                        setSubtitleTextSize(subtitleSettings.textSize)
                        setSubtitleColors(subtitleSettings, customTypeface)
                    }
                } catch (e: Exception) {
                    // Return a simple view if PlayerView fails to initialize
                    View(ctx).apply {
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
            update = { playerView ->
                try {
                    if (playerView is PlayerView) {
                        playerView.resizeMode = resizeMode
                        playerView.setSubtitleTextSize(subtitleSettings.textSize)
                        playerView.setSubtitleColors(subtitleSettings, customTypeface)
                    }
                } catch (e: Exception) {
                    // Ignore update errors
                }
            }
        )
        
        // Rewind indicator
        if (showRewindIndicator) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "Rewind ${videoPlayerSettings.seekTimeSeconds} seconds",
                        tint = Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        text = "${videoPlayerSettings.seekTimeSeconds}s",
                        color = Color.White,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        
        // Forward indicator
        if (showForwardIndicator) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Forward,
                        contentDescription = "Forward ${videoPlayerSettings.seekTimeSeconds} seconds",
                        tint = Color.White,
                        modifier = Modifier.size(64.dp)
                    )
                    Text(
                        text = "${videoPlayerSettings.seekTimeSeconds}s",
                        color = Color.White,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        
        // Buffering / reconnecting loading indicator when controls are hidden
        if (!showControls && (isBuffering || isRetrying)) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .background(
                            color = CCloudColors.BackgroundOled.copy(alpha = 0.7f),
                            shape = androidx.compose.foundation.shape.CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = CCloudColors.AccentRed,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
        }

        // Custom controls overlay
        if (showControls) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(CCloudColors.BackgroundOled.copy(alpha = 0.5f))
            ) {
                // Top bar with back button, video title and settings
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                color = Color.Black.copy(alpha = 0.7f),
                                shape = androidx.compose.foundation.shape.CircleShape
                            )
                            .align(Alignment.CenterStart)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }

                    if (videoTitle.isNotBlank()) {
                        Text(
                            text = videoTitle,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 56.dp)
                        )
                    }

                    // Settings button in top right corner
                    IconButton(
                        onClick = { showTrackSelectionDialog = true },
                        modifier = Modifier
                            .size(44.dp)
                            .background(
                                color = Color.Black.copy(alpha = 0.7f),
                                shape = androidx.compose.foundation.shape.CircleShape
                            )
                            .align(Alignment.CenterEnd)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = Color.White
                        )
                    }
                }

                // Middle 10s Rewind - Play/Pause - 10s Forward controls
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(40.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Rewind 10s
                        IconButton(
                            onClick = {
                                exoPlayer?.let { p ->
                                    val newPos = (p.currentPosition - 10000L).coerceAtLeast(0L)
                                    p.seekTo(newPos)
                                    currentPosition = newPos
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = androidx.compose.foundation.shape.CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay,
                                contentDescription = "Rewind 10s",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        // Play / Pause / Buffering in signature CCloud+ Red
                        IconButton(
                            onClick = { isPlaying = !isPlaying },
                            modifier = Modifier
                                .size(64.dp)
                                .background(
                                    color = CCloudColors.AccentRed,
                                    shape = androidx.compose.foundation.shape.CircleShape
                                )
                        ) {
                            if (isBuffering || isRetrying) {
                                CircularProgressIndicator(
                                    color = DarkColorPalette.textPrimary,
                                    strokeWidth = 3.dp,
                                    modifier = Modifier.size(32.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = DarkColorPalette.textPrimary,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }

                        // Forward 10s
                        IconButton(
                            onClick = {
                                exoPlayer?.let { p ->
                                    val newPos = (p.currentPosition + 10000L).coerceAtMost(duration)
                                    p.seekTo(newPos)
                                    currentPosition = newPos
                                }
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .background(
                                    color = Color.Black.copy(alpha = 0.6f),
                                    shape = androidx.compose.foundation.shape.CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward,
                                contentDescription = "Forward 10s",
                                tint = Color.White,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CCloudColors.BackgroundOled.copy(alpha = 0.75f))
                        .padding(16.dp)
                ) {
                    // Progress slider with buffered/cached track & retry animation
                    if (isRetrying) {
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            color = CCloudColors.AccentRed,
                            trackColor = DarkColorPalette.textPrimary.copy(alpha = 0.2f)
                        )
                    } else {
                        val bufferedFraction = if (duration > 0) {
                            (bufferedPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            // Unbuffered & buffered track layer aligned with Slider track
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(DarkColorPalette.textPrimary.copy(alpha = 0.2f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(bufferedFraction)
                                        .height(4.dp)
                                        .background(DarkColorPalette.textPrimary.copy(alpha = 0.45f))
                                )
                            }

                            Slider(
                                value = if (duration > 0) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f,
                                onValueChange = { progress ->
                                    if (!isSeeking) {
                                        wasPlayingBeforeSeek = isPlaying
                                    }
                                    isSeeking = true
                                    val newPosition = (progress * duration).toLong()
                                    try {
                                        exoPlayer?.seekTo(newPosition)
                                        currentPosition = newPosition
                                        if (wasPlayingBeforeSeek) {
                                            exoPlayer?.playWhenReady = true
                                        }
                                    } catch (e: Exception) {
                                        // Ignore seek errors
                                    }
                                },
                                onValueChangeFinished = {
                                    isSeeking = false
                                    try {
                                        exoPlayer?.playWhenReady = wasPlayingBeforeSeek
                                        isPlaying = wasPlayingBeforeSeek
                                    } catch (e: Exception) {
                                        // Ignore errors
                                    }
                                },
                                colors = androidx.compose.material3.SliderDefaults.colors(
                                    thumbColor = CCloudColors.AccentRed,
                                    activeTrackColor = CCloudColors.AccentRed,
                                    inactiveTrackColor = Color.Transparent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    
                    // Time and controls row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatTime(currentPosition),
                            color = DarkColorPalette.textPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontManager.loadFontFamily(context, fontSettings.fontType)
                        )
                        
                        Spacer(modifier = Modifier.weight(1f))
                        
                        // Retry button when there's an error
                        if (isRetrying) {
                            Text(
                                text = "Retrying...",
                                color = CCloudColors.AccentRed,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .clickable { 
                                        // Manual retry
                                        try {
                                            exoPlayer?.let { player ->
                                                val resumePos = maxOf(retryPosition, currentPosition)
                                                isBuffering = true
                                                player.setMediaItem(MediaItem.fromUri(Uri.parse(videoUrl)))
                                                player.prepare()
                                                if (resumePos > 0) {
                                                    player.seekTo(resumePos)
                                                }
                                                player.playWhenReady = isPlaying
                                            }
                                        } catch (e: Exception) {
                                            // If manual retry fails, keep isRetrying true
                                        }
                                    }
                                    .padding(horizontal = 8.dp)
                            )
                        }
                        
                        // Video speed controls
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(CCloudColors.SurfaceDark.copy(alpha = 0.85f))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Box {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clickable { showSpeedDropdown = true }
                                        .padding(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Speed,
                                        contentDescription = "Playback speed",
                                        tint = DarkColorPalette.textPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    
                                    Text(
                                        text = String.format("%.2fx", playbackSpeed),
                                        color = DarkColorPalette.textPrimary,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                        fontFamily = FontManager.loadFontFamily(context, fontSettings.fontType)
                                    )
                                }
                                
                                DropdownMenu(
                                    expanded = showSpeedDropdown,
                                    onDismissRequest = { showSpeedDropdown = false },
                                    modifier = Modifier.background(CCloudColors.SurfaceDark)
                                ) {
                                    speedOptions.forEach { speed ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = String.format("%.2fx", speed),
                                                    color = if (speed == playbackSpeed) CCloudColors.AccentRed else DarkColorPalette.textPrimary,
                                                    fontFamily = FontManager.loadFontFamily(context, fontSettings.fontType)
                                                )
                                            },
                                            onClick = {
                                                playbackSpeed = speed
                                                showSpeedDropdown = false
                                            }
                                        )
                                    }
                                }
                            }
                            
                            Spacer(modifier = Modifier.width(4.dp))
                            
                            // Normal speed button
                            Text(
                                text = "Normal",
                                color = if (playbackSpeed == 1.0f) CCloudColors.AccentRed else DarkColorPalette.textPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (playbackSpeed == 1.0f) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .clickable { playbackSpeed = 1.0f }
                                    .padding(4.dp),
                                fontFamily = FontManager.loadFontFamily(context, fontSettings.fontType)
                            )
                        }
                        
                        // Aspect Ratio button
                        val aspectLabel = when (resizeMode) {
                            AspectRatioFrameLayout.RESIZE_MODE_FIT -> "تناسب"
                            AspectRatioFrameLayout.RESIZE_MODE_FILL -> "کشش"
                            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "زوم"
                            else -> "تناسب"
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(CCloudColors.SurfaceDark.copy(alpha = 0.85f))
                                .clickable {
                                    resizeMode = when (resizeMode) {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                                        AspectRatioFrameLayout.RESIZE_MODE_FILL -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                        else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = aspectLabel,
                                color = DarkColorPalette.textPrimary,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Text(
                            text = formatTime(duration),
                            color = DarkColorPalette.textPrimary,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontManager.loadFontFamily(context, fontSettings.fontType)
                        )
                    }
                }
            }
        }
        
        // Track selection dialog
        if (showTrackSelectionDialog) {
            TrackSelectionDialog(
                tracks = currentTracks,
                trackSelector = trackSelector,
                onDismiss = { showTrackSelectionDialog = false }
            )
        }
    }
}

@Composable
fun TrackSelectionDialog(
    tracks: Tracks,
    trackSelector: DefaultTrackSelector?,
    onDismiss: () -> Unit
) {
    val audioTrackGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
    }
    
    val textTrackGroups = remember(tracks) {
        tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
    }
    
    // State for dropdown menus
    var showAudioDropdown by remember { mutableStateOf(false) }
    var showSubtitleDropdown by remember { mutableStateOf(false) }
    
    // Current selections
    val currentAudioSelection = remember(audioTrackGroups) {
        audioTrackGroups.firstOrNull { it.isSelected }?.let { group ->
            (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let { index ->
                val format = group.getTrackFormat(index)
                format.language?.let { 
                    if (it.isNotEmpty()) it else format.label ?: "Track $index"
                } ?: format.label ?: "Track $index"
            }
        } ?: "None"
    }
    
    val currentSubtitleSelection = remember(textTrackGroups) {
        textTrackGroups.firstOrNull { it.isSelected }?.let { group ->
            (0 until group.length).firstOrNull { group.isTrackSelected(it) }?.let { index ->
                val format = group.getTrackFormat(index)
                format.language?.let { 
                    if (it.isNotEmpty()) it else format.label ?: "Subtitle $index"
                } ?: format.label ?: "Subtitle $index"
            }
        } ?: "None"
    }
    
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CCloudColors.SurfaceDark,
        titleContentColor = DarkColorPalette.textPrimary,
        textContentColor = DarkColorPalette.textPrimary,
        title = {
            Text(
                text = "Track Selection",
                style = MaterialTheme.typography.headlineSmall,
                color = DarkColorPalette.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                // Audio track selection
                if (audioTrackGroups.isNotEmpty()) {
                    Text(
                        text = "Audio Tracks",
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkColorPalette.textPrimary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    
                    // Audio dropdown
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAudioDropdown = true }
                            .background(
                                color = CCloudColors.BackgroundOled,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = currentAudioSelection,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DarkColorPalette.textPrimary
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Expand audio tracks",
                                tint = DarkColorPalette.textPrimary
                            )
                        }
                        
                        DropdownMenu(
                            expanded = showAudioDropdown,
                            onDismissRequest = { showAudioDropdown = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CCloudColors.SurfaceDark)
                        ) {
                            // None option
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "None",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DarkColorPalette.textPrimary
                                    )
                                },
                                onClick = {
                                    trackSelector?.setParameters(
                                        trackSelector.buildUponParameters()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                                    )
                                    showAudioDropdown = false
                                }
                            )
                            
                            // Audio track options
                            audioTrackGroups.forEachIndexed { groupIndex, trackGroup ->
                                for (i in 0 until trackGroup.length) {
                                    val format = trackGroup.getTrackFormat(i)
                                    val trackName = format.language?.let { 
                                        if (it.isNotEmpty()) it else format.label ?: "Track ${groupIndex + 1}.${i + 1}"
                                    } ?: format.label ?: "Track ${groupIndex + 1}.${i + 1}"
                                    
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = trackName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = DarkColorPalette.textPrimary
                                            )
                                        },
                                        onClick = {
                                            trackSelector?.setParameters(
                                                trackSelector.buildUponParameters()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(trackGroup.mediaTrackGroup, i)
                                                    )
                                            )
                                            showAudioDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                
                // Subtitle track selection
                if (textTrackGroups.isNotEmpty()) {
                    Text(
                        text = "Subtitles",
                        style = MaterialTheme.typography.titleMedium,
                        color = DarkColorPalette.textPrimary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                    
                    // Subtitle dropdown
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showSubtitleDropdown = true }
                            .background(
                                color = CCloudColors.BackgroundOled,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = currentSubtitleSelection,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DarkColorPalette.textPrimary
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = "Expand subtitle tracks",
                                tint = DarkColorPalette.textPrimary
                            )
                        }
                        
                        DropdownMenu(
                            expanded = showSubtitleDropdown,
                            onDismissRequest = { showSubtitleDropdown = false },
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(CCloudColors.SurfaceDark)
                        ) {
                            // None option
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "None",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = DarkColorPalette.textPrimary
                                    )
                                },
                                onClick = {
                                    trackSelector?.setParameters(
                                        trackSelector.buildUponParameters()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    )
                                    showSubtitleDropdown = false
                                }
                            )
                            
                            // Subtitle track options
                            textTrackGroups.forEachIndexed { groupIndex, trackGroup ->
                                for (i in 0 until trackGroup.length) {
                                    val format = trackGroup.getTrackFormat(i)
                                    val trackName = format.language?.let { 
                                        if (it.isNotEmpty()) it else format.label ?: "Subtitle ${groupIndex + 1}.${i + 1}"
                                    } ?: format.label ?: "Subtitle ${groupIndex + 1}.${i + 1}"
                                    
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = trackName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = DarkColorPalette.textPrimary
                                            )
                                        },
                                        onClick = {
                                            trackSelector?.setParameters(
                                                trackSelector.buildUponParameters()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(trackGroup.mediaTrackGroup, i)
                                                    )
                                            )
                                            showSubtitleDropdown = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "No subtitles available",
                        style = MaterialTheme.typography.bodyMedium,
                        color = DarkColorPalette.textSecondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = CCloudColors.AccentRed)
            }
        }
    )
}

fun formatTime(milliseconds: Long): String {
    val seconds = (milliseconds / 1000).toInt()
    val minutes = seconds / 60
    val remainingSeconds = seconds % 60
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, remainingMinutes, remainingSeconds)
    } else {
        String.format("%02d:%02d", remainingMinutes, remainingSeconds)
    }
}
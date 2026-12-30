package com.applemusicoffline.app.ui.components

import android.media.MediaPlayer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.AcrCloudConfig
import com.applemusicoffline.app.data.AudioClipTrimmer
import com.applemusicoffline.app.data.AudioWaveformProfile
import com.applemusicoffline.app.data.ExportedClip
import com.applemusicoffline.app.data.RecognitionSite
import com.applemusicoffline.app.data.Song
import com.applemusicoffline.app.data.formatMillis
import com.applemusicoffline.app.ui.theme.AppleCard
import com.applemusicoffline.app.ui.theme.AppleCardElevated
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleSeparator
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import kotlinx.coroutines.delay

/**
 * Manual Check Sheet (opened directly below AI Check in the ⋮ 3-dot menu):
 * 1. Quick Targeted Language Change (e.g., "Not Telugu — change ONLY language to Tamil!")
 * 2. Pick any of the 3 web recognition sites (AHA Music, SongFinder.gg, Music Identifier)
 *    to launch the video-editor-style clip trimmer & paste back the result for AI metadata formatting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualCheckSheet(
    song: Song,
    onApplyLanguageOnly: (String) -> Unit,
    onSelectSite: (RecognitionSite) -> Unit,
    onDismiss: () -> Unit
) {
    val languages = listOf("Tamil", "Telugu", "Hindi", "Malayalam", "Kannada", "English")
    var customNote by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = AppleCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Manual Check", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text(
                "\"${song.title}\" · Current: ${song.genre}",
                color = AppleTextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            // 1. Targeted Language-Only Change (touches ONLY language/genre — preserves title/artist/cover!)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Language, null, tint = AppleRed, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "CHANGE LANGUAGE ONLY",
                    color = AppleTextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.take(3).forEach { lang ->
                    LanguageChip(lang, Modifier.weight(1f)) { onApplyLanguageOnly(lang) }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.drop(3).forEach { lang ->
                    LanguageChip(lang, Modifier.weight(1f)) { onApplyLanguageOnly(lang) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = customNote,
                    onValueChange = { customNote = it },
                    label = { Text("Or specify language (e.g. Marathi)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    enabled = customNote.isNotBlank(),
                    onClick = { onApplyLanguageOnly(customNote.trim()) }
                ) {
                    Text("Apply", color = if (customNote.isNotBlank()) AppleRed else AppleTextSecondary, fontWeight = FontWeight.Bold)
                }
            }

            HorizontalDivider(color = AppleSeparator.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))

            // 2. Three Music Recognition Websites with Video-Editor-Style Clip Trimmer
            Text(
                "IDENTIFY A CLIP ONLINE",
                color = AppleTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )
            Text(
                "Pick a website to open the clip trimmer. Auto-finds the loudest vocal/chorus part, lets you skip & play to preview, exports the clip, and lets AI clean & save the returned metadata.",
                color = AppleTextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )

            RecognitionSite.entries.filter { it.isExternalSite }.forEach { site ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(AppleCardElevated)
                        .clickable { onSelectSite(site) }
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(site.displayName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            "${site.recommendedClipSec}s clip",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(AppleRed.copy(alpha = 0.28f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(site.features, color = AppleTextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                    Text(site.supportedFormats, color = Color.White.copy(alpha = 0.45f), fontSize = 10.5.sp, modifier = Modifier.padding(top = 2.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LanguageChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(AppleCardElevated)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Video-Editor-Style Audio Clip Trimmer:
 * - Visual 60-bar waveform profile
 * - Auto-detects the loudest vocal/chorus peak window
 * - Drag anywhere on the timeline to move the trim window
 * - Skip -5s / Play-Pause / Skip +5s preview inside the trimmed window
 * - Exports real clip to Downloads/MusicClips/ & FileProvider, opens the recognition website,
 *   and offers a Paste Result box so AI extracts & saves clean metadata immediately!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioClipTrimmerSheet(
    song: Song,
    site: RecognitionSite,
    exportedClip: ExportedClip?,
    isExporting: Boolean,
    isIdentifyingClip: Boolean,
    isParsingPasted: Boolean,
    acrCloudConfig: AcrCloudConfig,
    hasGeminiKey: Boolean,
    selectedGeminiModel: String = com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO,
    availableGeminiModels: List<String> = com.applemusicoffline.app.data.SmartMetadataScanner.FREE_GEMINI_MODELS,
    onSelectGeminiModel: (String) -> Unit = {},
    deepAiHintsSummary: String = "",
    initialLanguageHint: String = "",
    initialStartMs: Long? = null,
    errorBanner: String? = null,
    onPauseMainPlayer: () -> Unit,
    onSaveAcrConfig: (host: String, accessKey: String, accessSecret: String) -> Unit,
    onExportClipOnly: (startMs: Long, endMs: Long) -> Unit,
    onIdentifyWithAcr: (startMs: Long, endMs: Long, languageHint: String) -> Unit,
    onIdentifyWithGemini: (startMs: Long, endMs: Long, languageHint: String) -> Unit,
    onExportAndOpenSite: (startMs: Long, endMs: Long) -> Unit,
    onShareClip: (ExportedClip) -> Unit,
    onOpenSiteAgain: () -> Unit,
    onParseAndSavePastedText: (pastedText: String, languageHint: String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val durMs = song.durationMs.coerceAtLeast(15_000L)
    var clipLenSec by remember { mutableIntStateOf(site.recommendedClipSec) }
    var startMs by remember { mutableLongStateOf(0L) }
    var waveform by remember { mutableStateOf<AudioWaveformProfile?>(null) }
    var isAnalyzing by remember { mutableStateOf(true) }

    // Dedicated preview MediaPlayer (plays selected window from original song)
    var previewPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var currentPreviewMs by remember { mutableLongStateOf(0L) }

    // Dedicated test player for the actual EXPORTED clip file (proves 100% playability!)
    var exportedPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var isExportedPlaying by remember { mutableStateOf(false) }
    var exportedPlayError by remember { mutableStateOf<String?>(null) }

    // Direct ACRCloud credentials panel (stored locally in SharedPreferences, never hardcoded!)
    var showAcrSetup by remember { mutableStateOf(false) }
    var acrHostDraft by remember(acrCloudConfig.host) { mutableStateOf(acrCloudConfig.host) }
    var acrKeyDraft by remember(acrCloudConfig.accessKey) { mutableStateOf(acrCloudConfig.accessKey) }
    var acrSecretDraft by remember(acrCloudConfig.accessSecret) { mutableStateOf(acrCloudConfig.accessSecret) }

    // Paste result section & Deep AI model picker
    var pastedResult by remember { mutableStateOf("") }
    var languageHint by remember(song.id, initialLanguageHint) { mutableStateOf(initialLanguageHint) }
    var showModelPicker by remember { mutableStateOf(false) }

    val endMs = (startMs + clipLenSec * 1000L).coerceAtMost(durMs)
    var appliedInitialStart by remember(song.id, initialStartMs) { mutableStateOf(false) }

    LaunchedEffect(song.id, clipLenSec) {
        onPauseMainPlayer()
        isAnalyzing = true
        val profile = AudioClipTrimmer.analyzeWaveformAndPeak(context, song, clipLenSec)
        waveform = profile
        val maxStart = (durMs - clipLenSec * 1000L).coerceAtLeast(0L)
        if (!appliedInitialStart) {
            appliedInitialStart = true
            val preferredStart = if (initialStartMs != null && initialStartMs > 0L) {
                initialStartMs.coerceIn(0L, maxStart)
            } else {
                profile.peakStartMs.coerceIn(0L, maxStart)
            }
            startMs = preferredStart
            currentPreviewMs = preferredStart
        } else {
            startMs = startMs.coerceIn(0L, maxStart)
            currentPreviewMs = startMs
        }
        isAnalyzing = false
    }

    // Track preview playback inside [startMs, endMs]
    LaunchedEffect(isPreviewPlaying, startMs, endMs) {
        while (isPreviewPlaying) {
            val mp = previewPlayer
            if (mp != null && mp.isPlaying) {
                val pos = mp.currentPosition.toLong()
                currentPreviewMs = pos
                if (pos >= endMs) {
                    mp.seekTo(startMs.toInt())
                }
            }
            delay(120L)
        }
    }

    DisposableEffect(song.uri) {
        val mp = runCatching {
            MediaPlayer().apply {
                setDataSource(context, song.uri)
                prepare()
            }
        }.getOrNull()
        previewPlayer = mp
        onDispose {
            runCatching { mp?.stop() }
            runCatching { mp?.release() }
            previewPlayer = null
        }
    }

    DisposableEffect(exportedClip?.file?.absolutePath) {
        exportedPlayError = null
        isExportedPlaying = false
        onDispose {
            runCatching { exportedPlayer?.stop() }
            runCatching { exportedPlayer?.release() }
            exportedPlayer = null
        }
    }

    fun stopExportedPlayer() {
        runCatching { exportedPlayer?.stop() }
        runCatching { exportedPlayer?.release() }
        exportedPlayer = null
        isExportedPlaying = false
    }

    fun toggleExportedTestPlay(clip: ExportedClip) {
        onPauseMainPlayer()
        if (isPreviewPlaying) {
            runCatching { previewPlayer?.pause() }
            isPreviewPlaying = false
        }
        if (isExportedPlaying) {
            stopExportedPlayer()
            return
        }
        exportedPlayError = null
        runCatching {
            val mp = MediaPlayer().apply {
                setDataSource(clip.file.absolutePath)
                setOnCompletionListener {
                    isExportedPlaying = false
                    stopExportedPlayer()
                }
                setOnErrorListener { _, what, extra ->
                    exportedPlayError = "Playback error ($what/$extra)"
                    isExportedPlaying = false
                    true
                }
                prepare()
                start()
            }
            exportedPlayer = mp
            isExportedPlaying = true
        }.onFailure { ex ->
            exportedPlayError = ex.message ?: "Could not play exported clip"
            isExportedPlaying = false
        }
    }

    fun togglePreview() {
        val mp = previewPlayer ?: return
        onPauseMainPlayer()
        stopExportedPlayer()
        if (mp.isPlaying) {
            mp.pause()
            isPreviewPlaying = false
        } else {
            mp.seekTo(startMs.toInt())
            mp.start()
            isPreviewPlaying = true
        }
    }

    fun shiftWindow(deltaMs: Long) {
        val maxStart = (durMs - clipLenSec * 1000L).coerceAtLeast(0L)
        startMs = (startMs + deltaMs).coerceIn(0L, maxStart)
        currentPreviewMs = startMs
        previewPlayer?.seekTo(startMs.toInt())
    }

    val openedAtMs = remember { System.currentTimeMillis() }
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { target ->
            // Prevent accidental dismiss from stray touches while the sheet is still sliding up
            if (target == androidx.compose.material3.SheetValue.Hidden) {
                System.currentTimeMillis() - openedAtMs > 450L
            } else true
        }
    )

    ModalBottomSheet(
        onDismissRequest = {
            if (System.currentTimeMillis() - openedAtMs > 450L) {
                runCatching { previewPlayer?.pause() }
                stopExportedPlayer()
                onDismiss()
            }
        },
        sheetState = sheetState,
        containerColor = AppleCard
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (site == RecognitionSite.DEEP_AI) Icons.Rounded.AutoAwesome else Icons.Rounded.GraphicEq,
                    null,
                    tint = AppleRed,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (site == RecognitionSite.DEEP_AI) "Trim Clip for Deep AI" else "Trim Clip for ${site.displayName}",
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        buildString {
                            append(song.title)
                            if (site == RecognitionSite.DEEP_AI && deepAiHintsSummary.isNotBlank()) {
                                append(" · $deepAiHintsSummary")
                            }
                        },
                        color = AppleTextSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Active Gemini model badge & quick switcher for Deep AI!
            if (site == RecognitionSite.DEEP_AI) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(AppleCardElevated)
                            .clickable { showModelPicker = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = AppleRed, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (selectedGeminiModel == com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO) {
                                "Model: Auto (Free Models)"
                            } else {
                                "Model: $selectedGeminiModel"
                            },
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Rounded.ArrowDropDown, null, tint = AppleTextSecondary, modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = showModelPicker,
                        onDismissRequest = { showModelPicker = false },
                        containerColor = AppleCardElevated
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Auto (Try Free Models)",
                                    color = if (selectedGeminiModel == com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO) AppleRed else Color.White
                                )
                            },
                            onClick = {
                                showModelPicker = false
                                onSelectGeminiModel(com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO)
                            }
                        )
                        availableGeminiModels.forEach { m ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        m,
                                        color = if (selectedGeminiModel == m) AppleRed else Color.White,
                                        fontWeight = if (selectedGeminiModel == m) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    showModelPicker = false
                                    onSelectGeminiModel(m)
                                }
                            )
                        }
                    }
                }
            }

            // Clip length selector pills (10s / 15s / 20s / 30s)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(10, 15, 20, 30).forEach { sec ->
                    val active = clipLenSec == sec
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) AppleRed else AppleCardElevated)
                            .clickable {
                                clipLenSec = sec
                                val maxStart = (durMs - sec * 1000L).coerceAtLeast(0L)
                                if (startMs > maxStart) startMs = maxStart
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("${sec}s", color = Color.White, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }

            // Visual Video-Editor-Style Waveform Scrubber!
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF101014))
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val bars = waveform?.bars
                if (isAnalyzing || bars == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = AppleRed, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Finding loudest vocal section…", color = AppleTextSecondary, fontSize = 12.5.sp)
                    }
                } else {
                    val startFrac = (startMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                    val endFrac = (endMs.toFloat() / durMs.toFloat()).coerceIn(startFrac, 1f)
                    val playFrac = (currentPreviewMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .pointerInput(durMs, clipLenSec) {
                                detectTapGestures { offset ->
                                    val centerFrac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val maxStart = (durMs - clipLenSec * 1000L).coerceAtLeast(0L)
                                    startMs = ((centerFrac * durMs) - (clipLenSec * 500L)).toLong().coerceIn(0L, maxStart)
                                    currentPreviewMs = startMs
                                    previewPlayer?.seekTo(startMs.toInt())
                                }
                            }
                            .pointerInput(durMs, clipLenSec) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    val centerFrac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val maxStart = (durMs - clipLenSec * 1000L).coerceAtLeast(0L)
                                    startMs = ((centerFrac * durMs) - (clipLenSec * 500L)).toLong().coerceIn(0L, maxStart)
                                    currentPreviewMs = startMs
                                    previewPlayer?.seekTo(startMs.toInt())
                                }
                            }
                    ) {
                        val barCount = bars.size
                        val slotW = size.width / barCount
                        val barW = (slotW * 0.58f).coerceAtLeast(2f)

                        // Highlighted selected trim window background
                        drawRoundRect(
                            color = AppleRed.copy(alpha = 0.22f),
                            topLeft = Offset(startFrac * size.width, 0f),
                            size = Size(((endFrac - startFrac) * size.width).coerceAtLeast(8f), size.height),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        bars.forEachIndexed { idx, amp ->
                            val frac = idx.toFloat() / barCount
                            val inWindow = frac in startFrac..endFrac
                            val h = (amp * size.height).coerceAtLeast(6f)
                            drawRoundRect(
                                color = if (inWindow) Color.White else Color.White.copy(alpha = 0.26f),
                                topLeft = Offset(idx * slotW + (slotW - barW) / 2f, (size.height - h) / 2f),
                                size = Size(barW, h),
                                cornerRadius = CornerRadius(3f, 3f)
                            )
                        }
                        // Live playhead cursor
                        val px = playFrac * size.width
                        drawLine(
                            color = AppleRed,
                            start = Offset(px, 0f),
                            end = Offset(px, size.height),
                            strokeWidth = 3f
                        )
                    }
                }
            }

            // Range readout + Auto-Find Peak shortcut
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${formatMillis(startMs)} – ${formatMillis(endMs)}  (${clipLenSec}s)",
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (initialStartMs != null && initialStartMs > 0L) {
                    Text(
                        "Paused @ ${formatMillis(initialStartMs)}",
                        color = Color(0xFF5AC8FA),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                val maxStart = (durMs - clipLenSec * 1000L).coerceAtLeast(0L)
                                val clamped = initialStartMs.coerceIn(0L, maxStart)
                                startMs = clamped
                                currentPreviewMs = clamped
                                previewPlayer?.seekTo(clamped.toInt())
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Text(
                    "Auto-Peak",
                    color = AppleRed,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            waveform?.peakStartMs?.let {
                                startMs = it
                                currentPreviewMs = it
                                previewPlayer?.seekTo(it.toInt())
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Skip & Play controls (-5s | Play/Pause | +5s)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppleCardElevated)
                        .clickable { shiftWindow(-5_000L) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.FastRewind, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("-5s", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .background(AppleRed)
                        .clickable { togglePreview() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (isPreviewPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        "Play clip preview",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.width(16.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppleCardElevated)
                        .clickable { shiftWindow(5_000L) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("+5s", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Rounded.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Multi-line clue box shown ONLY for Deep AI
            if (site == RecognitionSite.DEEP_AI) {
                OutlinedTextField(
                    value = languageHint,
                    onValueChange = { languageHint = it },
                    label = { Text("Clues for AI (movie, actor, singer, language…)") },
                    placeholder = { Text("e.g. From Leo movie, Vijay actor, Tamil, Anirudh music") },
                    singleLine = false,
                    maxLines = 3,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = AppleRed,
                        unfocusedBorderColor = AppleSeparator
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Prominent inline alert (e.g. AI model quota / rate limit reached!)
            if (!errorBanner.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF422814))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = Color(0xFFFFB74D),
                        modifier = Modifier.size(18.dp).padding(top = 1.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = errorBanner,
                        color = Color(0xFFFFD180),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (site == RecognitionSite.DEEP_AI) {
                if (!hasGeminiKey) {
                    Text(
                        "Add your free Gemini API key in Home → ✨ Smart AI Scan to analyze clips with Deep AI.",
                        color = Color(0xFFFFB74D),
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                } else {
                    Text(
                        "Drag the waveform to pick the clearest vocal part (e.g. chorus), preview with Play, then tap OK to let Deep AI analyze only this trimmed clip.",
                        color = AppleTextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (hasGeminiKey) AppleRed else AppleCardElevated)
                        .clickable(enabled = !isIdentifyingClip && !isExporting) {
                            runCatching { previewPlayer?.pause() }
                            isPreviewPlaying = false
                            stopExportedPlayer()
                            onIdentifyWithGemini(startMs, endMs, languageHint.trim())
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isIdentifyingClip) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(9.dp))
                            Text("Trimming & Analyzing with Deep AI…", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (hasGeminiKey) "OK · Analyze with Deep AI" else "Needs Free Gemini API Key",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            } else {
                val shortSiteLabel = when (site) {
                    RecognitionSite.AHA_MUSIC -> "Open AHA"
                    RecognitionSite.SONGFINDER -> "Open SongFinder"
                    RecognitionSite.MUSIC_IDENTIFIER -> "Open Music Identifier"
                    else -> "Open ${site.displayName}"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(AppleRed)
                        .clickable(enabled = !isExporting) {
                            runCatching { previewPlayer?.pause() }
                            isPreviewPlaying = false
                            stopExportedPlayer()
                            onExportAndOpenSite(startMs, endMs)
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isExporting) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(9.dp))
                            Text("Preparing clip…", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.OpenInBrowser, null, tint = Color.White, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                shortSiteLabel,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

            if (exportedClip != null) {
                val extLabel = exportedClip.file.extension.uppercase().ifBlank { "AUDIO" }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppleCardElevated)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Verified, null, tint = Color(0xFF4CD964), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Verified playable: ${formatMillis(exportedClip.durationMs)} · $extLabel",
                            color = Color(0xFF4CD964),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "Saved: ${exportedClip.savedLocationHint}",
                        color = Color(0xFF4BA3FF),
                        fontSize = 11.5.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    exportedPlayError?.let { err ->
                        Text(err, color = AppleRed, fontSize = 11.5.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallChipBtn(
                            icon = if (isExportedPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            label = if (isExportedPlaying) "Stop Test" else "Test Play Clip",
                            onClick = { toggleExportedTestPlay(exportedClip) },
                            modifier = Modifier.weight(1.1f)
                        )
                        SmallChipBtn(Icons.Rounded.Share, "Share", { onShareClip(exportedClip) }, Modifier.weight(0.8f))
                        SmallChipBtn(Icons.Rounded.OpenInBrowser, "Open Site", onOpenSiteAgain, Modifier.weight(0.9f))
                    }
                }
            }

            HorizontalDivider(color = AppleSeparator.copy(alpha = 0.5f))

            // Paste result copied from AHA Music / SongFinder / Music Identifier -> AI writes metadata!
            Text(
                "OR PASTE WEBSITE RESULT → AI WRITES METADATA",
                color = AppleTextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.7.sp
            )
            OutlinedTextField(
                value = pastedResult,
                onValueChange = { pastedResult = it },
                label = { Text("Paste song title / artist / album / link here") },
                placeholder = { Text("e.g. Aaluma Doluma - Anirudh Ravichander, Vedalam") },
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = AppleRed,
                    unfocusedBorderColor = AppleSeparator
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (pastedResult.isNotBlank()) AppleRed else AppleCardElevated)
                    .clickable(enabled = pastedResult.isNotBlank() && !isParsingPasted) {
                        onParseAndSavePastedText(pastedResult, languageHint)
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isParsingPasted) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Analyze & Save Metadata", color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun SmallChipBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

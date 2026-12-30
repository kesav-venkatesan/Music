package com.applemusicoffline.app.ui.components

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.applemusicoffline.app.data.MultilingualVoiceSearch
import com.applemusicoffline.app.ui.theme.AppleRed
import com.applemusicoffline.app.ui.theme.AppleTextSecondary
import kotlinx.coroutines.launch

/**
 * Compact Apple Music–style multilingual Voice Search Mic button:
 *  - Tap: opens speech recognition in the active language (or Auto/en-IN) and converts ANY
 *    spoken language (Tamil, Telugu, Malayalam, Kannada, Hindi, English) into clean English spelling!
 *  - Long-press: picks a specific spoken language directly from a sleek dark menu.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoiceSearchMicButton(
    activeLanguageHint: String = "Auto",
    preferredProfileLanguage: String = "",
    geminiApiKey: String = "",
    selectedGeminiModel: String = com.applemusicoffline.app.data.SmartMetadataScanner.MODEL_AUTO,
    onResultQuery: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isConverting by remember { mutableStateOf(false) }
    var showLangMenu by remember { mutableStateOf(false) }
    var overrideLang by remember { mutableStateOf<String?>(null) }
    val effectiveLang = overrideLang ?: activeLanguageHint

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val spoken = MultilingualVoiceSearch.extractBestSpokenText(res.data)
            if (!spoken.isNullOrBlank()) {
                isConverting = true
                scope.launch {
                    val englishQuery = MultilingualVoiceSearch.toCleanEnglishQuery(
                        spokenText = spoken,
                        geminiApiKey = geminiApiKey,
                        selectedModel = selectedGeminiModel,
                        languageHint = effectiveLang
                    )
                    isConverting = false
                    if (englishQuery.isNotBlank()) {
                        onResultQuery(englishQuery)
                        Toast.makeText(context, "🎤 \"$englishQuery\"", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    fun launchVoice(langLabel: String) {
        val intent = MultilingualVoiceSearch.buildSpeechIntent(
            languageLabel = langLabel,
            preferredProfileLanguage = preferredProfileLanguage
        )
        runCatching {
            speechLauncher.launch(intent)
        }.onFailure {
            Toast.makeText(context, "Voice search is not available on this device", Toast.LENGTH_SHORT).show()
        }
    }

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .combinedClickable(
                    enabled = !isConverting,
                    onClick = { launchVoice(effectiveLang) },
                    onLongClick = { showLangMenu = true }
                ),
            contentAlignment = Alignment.Center
        ) {
            if (isConverting) {
                CircularProgressIndicator(
                    color = AppleRed,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = "Voice search (hold for language)",
                    tint = if (overrideLang != null) AppleRed else AppleTextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        DropdownMenu(
            expanded = showLangMenu,
            onDismissRequest = { showLangMenu = false },
            modifier = Modifier.background(Color(0xFF1E1E24))
        ) {
            MultilingualVoiceSearch.LANGUAGE_OPTIONS.forEach { opt ->
                val selected = effectiveLang.equals(opt.label, ignoreCase = true) ||
                    (opt.label == "Auto" && (effectiveLang.equals("All", true) || effectiveLang.isBlank()))
                DropdownMenuItem(
                    text = {
                        Text(
                            if (opt.label == "Auto") "Auto (Any language → English)" else "${opt.label} → English",
                            color = if (selected) AppleRed else Color.White,
                            fontSize = 13.5.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    },
                    trailingIcon = if (selected) {
                        { Icon(Icons.Rounded.Check, null, tint = AppleRed, modifier = Modifier.size(16.dp)) }
                    } else null,
                    onClick = {
                        overrideLang = opt.label
                        showLangMenu = false
                        launchVoice(opt.label)
                    }
                )
            }
        }
    }
}

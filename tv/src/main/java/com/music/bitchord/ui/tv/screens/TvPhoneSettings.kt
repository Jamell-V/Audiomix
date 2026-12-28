package com.music.bitchord.ui.tv.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.music.bitchord.ui.MainViewModel
import com.music.bitchord.ui.screens.EqualizerPresetPage
import com.music.bitchord.ui.screens.EqualizerScreen
import com.music.bitchord.ui.screens.SettingsCategory
import com.music.bitchord.ui.screens.SettingsChoiceKind
import com.music.bitchord.ui.screens.SettingsChoicePage
import com.music.bitchord.ui.screens.SettingsInk
import com.music.bitchord.ui.screens.SettingsScreen
import com.music.bitchord.ui.screens.SourcesScreen

/** What the right-hand side of Settings is showing. */
private sealed interface Pane {
    data class Section(val category: SettingsCategory) : Pane
    data class Choice(val choice: SettingsChoiceKind, val from: Pane) : Pane
    data object Equalizer : Pane
    data object Presets : Pane
    data object Sources : Pane
    data object Television : Pane
}

/**
 * The phone's own Settings, side by side: its categories on the left, the chosen
 * one on the right. What only a television has sits behind "TV options".
 */
@Composable
fun TvPhoneSettings(
    viewModel: MainViewModel,
    onOpenAccount: () -> Unit,
    television: @Composable () -> Unit,
) {
    val signedIn by viewModel.signedIn.collectAsState()
    val account by viewModel.account.collectAsState()
    var pane by remember { mutableStateOf<Pane>(Pane.Section(SettingsCategory.PLAYBACK)) }
    BackHandler(enabled = pane is Pane.Choice || pane is Pane.Presets) {
        pane = (pane as? Pane.Choice)?.from ?: Pane.Equalizer
    }
    val padding = PaddingValues(top = 20.dp, bottom = 40.dp)

    @Composable
    fun Page(section: SettingsCategory?) = SettingsInk {
        SettingsScreen(
            section = section,
            onOpenSection = { pane = Pane.Section(it) },
            onOpenChoice = { pane = Pane.Choice(it, pane) },
            windowWidth = 400.dp,
            signedIn = signedIn,
            account = account,
            onSignIn = onOpenAccount,
            onSignOut = onOpenAccount,
            onSwitchAccount = onOpenAccount,
            onAccountScrobbling = onOpenAccount,
            onEqualizer = { pane = Pane.Equalizer },
            onOpenReplay = { TvExtras.replay = true },
            onLyricsSources = { TvExtras.picker = TvPicker.LYRICS },
            onTranslationLanguage = { TvExtras.picker = TvPicker.TRANSLATION },
            onSources = { pane = Pane.Sources },
            onSpotifyCanvasAuth = {},
            onAppLanguage = { TvExtras.picker = TvPicker.LANGUAGE },
            onEditSignatureApi = {},
            onConfirmBitPerfect = {},
            onConfirmFixedVolume = {},
            contentPadding = padding,
        )
    }

    CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides com.music.bitchord.beta.TvRing) {
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(0.44f).fillMaxHeight()) {
                Text(
                    "TV options",
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(start = 16.dp, end = 16.dp, top = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f))
                        .clickable { pane = Pane.Television }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
                Box(Modifier.weight(1f)) { Page(null) }
            }
            Box(Modifier.weight(0.56f).fillMaxHeight()) {
                when (val at = pane) {
                    is Pane.Section -> androidx.compose.runtime.key(at.category) { Page(at.category) }
                    is Pane.Choice -> SettingsInk {
                        SettingsChoicePage(
                            choice = at.choice,
                            onChosen = { pane = at.from },
                            onConfirmBitPerfect = {},
                            contentPadding = padding,
                        )
                    }
                    Pane.Equalizer -> EqualizerScreen(contentPadding = padding, onOpenPresets = { pane = Pane.Presets })
                    Pane.Presets -> EqualizerPresetPage(onChosen = { pane = Pane.Equalizer }, contentPadding = padding)
                    Pane.Sources -> SourcesScreen(contentPadding = padding, onEditSource = {}, onChooseSourceQuality = {}, onEditWebDav = {}, onEditSmb = {}, onConfirmJioSaavn = {})
                    Pane.Television -> television()
                }
            }
        }
    }
}

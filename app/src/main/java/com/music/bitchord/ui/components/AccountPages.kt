package com.music.bitchord.ui.components

import com.music.bitchord.ui.prismPage
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.auth.GoogleAccountSession
import com.music.bitchord.ui.MainViewModel

/** Audiomix: "Switch or add account" and "Sign out", each a page of its own. */
object AccountPages {
    const val NONE = 0
    const val SWITCH = 1
    const val SIGN_OUT = 2
    var open by mutableIntStateOf(NONE)
}

@Composable
fun AccountPagesHost(viewModel: MainViewModel, onAddAccount: () -> Unit) {
    val page = AccountPages.open
    if (page == AccountPages.NONE) return
    val accounts by viewModel.googleAccounts.collectAsStateWithLifecycle()
    val activeId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeProfile by viewModel.activeProfileId.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    fun close() { AccountPages.open = AccountPages.NONE }
    BackHandler { close() }
    // What is being asked about: an account, or null for all of them.
    var asking by remember { mutableStateOf(false) }
    var leaving by remember { mutableStateOf<GoogleAccountSession?>(null) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        // Taps stop here, not on what is underneath.
        Box(Modifier.fillMaxSize().prismPage(MaterialTheme.colorScheme.background).clickable(interactionSource = null, indication = null) {}) {
            Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                IconButton(onClick = ::close, modifier = Modifier.padding(8.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
                Text(
                    if (page == AccountPages.SWITCH) "Accounts" else "Sign out",
                    fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                Text(
                    if (page == AccountPages.SWITCH) "All of these stay signed in. Tap one to use it."
                    else "Choose what to sign out of. You will be asked before anything happens.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                )
                // Switching offers every profile; signing out goes by whole accounts.
                accounts.flatMap { session ->
                    val main = session.profiles.firstOrNull { it.profileId == session.activeProfileId } ?: session.profiles.firstOrNull()
                    if (page == AccountPages.SWITCH && session.profiles.isNotEmpty()) session.profiles.map { session to it }
                    else listOf(session to main)
                }.forEach { (session, profile) ->
                    val active = session.accountId == activeId && profile?.profileId == activeProfile
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(26.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable {
                                if (page == AccountPages.SIGN_OUT) {
                                    leaving = session
                                    asking = true
                                } else if (profile != null) {
                                    viewModel.selectProfile(session.accountId, profile.profileId)
                                    close()
                                }
                            }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            profile?.avatar, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(profile?.name?.ifBlank { null } ?: session.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            val line = profile?.handle?.ifBlank { null } ?: session.email
                            Text(line, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (page == AccountPages.SIGN_OUT) Text("Sign out", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        else if (active) Icon(Icons.Rounded.Check, "In use", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                // A sign-in from before accounts were listed has no row above.
                if (accounts.isEmpty() && signedIn) Text(account?.name.orEmpty(), modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                if (page == AccountPages.SWITCH) {
                    PageButton("Add another account") {
                        close()
                        onAddAccount()
                    }
                } else if (signedIn) {
                    PageButton(if (accounts.size > 1) "Sign out of all accounts" else "Sign out") {
                        leaving = null
                        asking = true
                    }
                }
                Spacer(Modifier.size(32.dp))
            }
        }
    }

    if (asking) {
        val who = leaving
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text("Sign out?") },
            text = {
                Text(
                    when {
                        who != null -> "You will be signed out of ${who.name.ifBlank { who.email }} on this phone."
                        accounts.size > 1 -> "You will be signed out of all ${accounts.size} accounts on this phone."
                        else -> "You will be signed out of your account on this phone."
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    if (who != null) viewModel.removeAccount(who.accountId) else viewModel.signOutAll()
                    close()
                }) { Text("Sign out") }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PageButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer).clickable(onClick = onClick).padding(16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

package com.shelterpro.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shelterpro.model.AppInfo
import com.shelterpro.ui.theme.*
import com.shelterpro.viewmodel.MainViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsScreen(vm: MainViewModel) {
    val state by vm.state.collectAsState()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var showSystemApps by remember { mutableStateOf(false) }

    val apps = state.mainApps.filter { it.label.contains(query, ignoreCase = true) }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {

        TopAppBar(
            title = { Text("Your Apps", fontWeight = FontWeight.Bold) },
            actions = {
                IconButton(onClick = { showSystemApps = !showSystemApps }) {
                    Icon(
                        if (showSystemApps) Icons.Filled.Apps else Icons.Filled.PhoneAndroid,
                        "Toggle view",
                        tint = if (showSystemApps) ShelterBlue else MaterialTheme.colorScheme.onSurface
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background
            )
        )

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            placeholder = { Text("Search apps to clone…") },
            leadingIcon = { Icon(Icons.Filled.Search, null) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Clear, null)
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ShelterBlue,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline
            )
        )

        // Instruction banner
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(10.dp),
            colors = CardDefaults.cardColors(containerColor = ShelterBlue.copy(0.1f))
        ) {
            Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Info, null, tint = ShelterBlue, modifier = Modifier.size(18.dp))
                Text(
                    "Tap ⊕ to clone an app into your isolated work profile",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(apps, key = { it.packageName }) { app ->
                val inShelter = vm.isInShelter(app.packageName)
                AppCloneItem(
                    app = app,
                    isInShelter = inShelter,
                    onClone = { installAppInWorkProfile(context, app.packageName) },
                    onOpenInMain = {
                        context.packageManager.getLaunchIntentForPackage(app.packageName)
                            ?.let { context.startActivity(it) }
                    }
                )
            }
            item { Spacer(Modifier.height(80.dp)) }
        }
    }
}

@Composable
fun AppCloneItem(
    app: AppInfo,
    isInShelter: Boolean,
    onClone: () -> Unit,
    onOpenInMain: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isInShelter)
                ShelterBlue.copy(0.08f) else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // App initial badge
            Surface(
                modifier = Modifier.size(46.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        app.label.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    app.label,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    app.packageName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isInShelter) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = LiveGreen.copy(0.15f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, null,
                            tint = LiveGreen, modifier = Modifier.size(14.dp))
                        Text("In Shelter",
                            style = MaterialTheme.typography.labelSmall,
                            color = LiveGreen)
                    }
                }
            } else {
                FilledTonalIconButton(
                    onClick = onClone,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = ShelterBlue.copy(0.18f),
                        contentColor = ShelterBlue
                    )
                ) {
                    Icon(Icons.Filled.AddCircle, "Clone to Shelter")
                }
            }
        }
    }
}

/**
 * Triggers the Play Store / package installer to install the given package
 * inside the work profile. Android routes the install to the active profile.
 */
private fun installAppInWorkProfile(context: Context, packageName: String) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        data = Uri.parse("market://details?id=$packageName")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }.onFailure {
        // Fallback to web Play Store
        val web = Intent(Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$packageName"))
        runCatching { context.startActivity(web) }
    }
}

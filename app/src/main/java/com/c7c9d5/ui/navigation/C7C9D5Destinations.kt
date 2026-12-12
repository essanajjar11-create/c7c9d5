package com.c7c9d5.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.ui.graphics.vector.ImageVector

enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    DASHBOARD("dashboard", "Dashboard", Icons.Rounded.Dashboard),
    PROFILES("profiles", "Profiles", Icons.Rounded.FolderCopy),
    PAIRING("pairing", "Pairing", Icons.Rounded.QrCodeScanner),
    REPORTS("reports", "Reports", Icons.Rounded.Assessment),
}

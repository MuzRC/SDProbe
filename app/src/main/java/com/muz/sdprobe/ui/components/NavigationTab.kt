package com.muz.sdprobe.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.ui.graphics.vector.ImageVector

enum class NavigationTab(
    val label: String,
    val icon: ImageVector
) {
    INFO("Info", Icons.Rounded.SdCard),
    TEST("Uji", Icons.Rounded.Speed),
    AUDIT("Audit", Icons.Rounded.FolderCopy),
    FORMAT("Cuci", Icons.Rounded.CleaningServices)
}

package io.github.pylypenko99.anitube.ui.account

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Login
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.pylypenko99.anitube.data.CatalogLayout
import io.github.pylypenko99.anitube.data.Session
import io.github.pylypenko99.anitube.data.SiteConstants
import io.github.pylypenko99.anitube.data.ThemeMode
import io.github.pylypenko99.anitube.ui.openInBrowser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(
    session: Session?,
    autoplay: Boolean,
    useExternalPlayer: Boolean,
    themeMode: ThemeMode,
    catalogLayout: CatalogLayout,
    notificationsEnabled: Boolean,
    onToggleAutoplay: (Boolean) -> Unit,
    onToggleExternalPlayer: (Boolean) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectCatalogLayout: (CatalogLayout) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onExportHistoryJson: () -> String,
    onImportHistoryJson: (String) -> Int,
    onLoginClick: () -> Unit,
    onLogoutClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        onToggleNotifications(granted)
        if (!granted) {
            Toast.makeText(context, "Дозвіл на сповіщення не надано", Toast.LENGTH_SHORT).show()
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(onExportHistoryJson().toByteArray(Charsets.UTF_8))
            } ?: error("Не вдалося відкрити файл")
        }.onSuccess {
            Toast.makeText(context, "Історію експортовано", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(context, "Помилка експорту: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Не вдалося прочитати файл")
            onImportHistoryJson(text)
        }.onSuccess { count ->
            Toast.makeText(context, "Імпортовано записів: $count", Toast.LENGTH_SHORT).show()
        }.onFailure { err ->
            Toast.makeText(context, "Некоректний файл історії: ${err.message}", Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = session?.label() ?: "Гість",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = if (session != null) {
                            "Вхід на anitube.in.ua виконано"
                        } else {
                            "Увійдіть, щоб бачити приватні списки та закладки"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (session == null) {
                Button(
                    onClick = {
                        onDismiss()
                        onLoginClick()
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Login, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Увійти на anitube.in.ua")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            openInBrowser(context, session.profile ?: SiteConstants.BASE)
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Профіль")
                    }
                    OutlinedButton(
                        onClick = {
                            onLogoutClick()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Вийти")
                    }
                }
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Тема", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    ThemeMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = themeMode == mode,
                            onClick = { onSelectThemeMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = ThemeMode.entries.size,
                            ),
                            label = {
                                Text(
                                    text = mode.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Вигляд каталогу", style = MaterialTheme.typography.titleSmall)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    CatalogLayout.entries.forEachIndexed { idx, layout ->
                        SegmentedButton(
                            selected = catalogLayout == layout,
                            onClick = { onSelectCatalogLayout(layout) },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = idx,
                                count = CatalogLayout.entries.size,
                            ),
                            label = { Text(layout.label) },
                        )
                    }
                }
            }

            SettingSwitchRow(
                title = "Автопродовження серій",
                subtitle = "Автоматично переходити до наступної серії після завершення",
                checked = autoplay,
                onCheckedChange = onToggleAutoplay,
            )

            SettingSwitchRow(
                title = "Сторонній плеєр",
                subtitle = "Відкривати відео у VLC, MX Player, mpv тощо",
                checked = useExternalPlayer,
                onCheckedChange = onToggleExternalPlayer,
            )

            SettingSwitchRow(
                title = "Сповіщення про нові серії",
                subtitle = "Перевіряти закладки «Дивлюся» кожні 6 годин",
                checked = notificationsEnabled,
                onCheckedChange = { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val granted = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) == PackageManager.PERMISSION_GRANTED
                        if (granted) {
                            onToggleNotifications(true)
                        } else {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    } else {
                        onToggleNotifications(enable)
                    }
                },
            )

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Історія перегляду (сумісна з anitube-tui-zig)",
                    style = MaterialTheme.typography.titleSmall,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { exportLauncher.launch("anitube-history.json") },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.FileUpload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Експорт")
                    }
                    OutlinedButton(
                        onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Outlined.FileDownload, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Імпорт")
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@file:Suppress("DEPRECATION")

package com.ammar.tvtracker.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ammar.tvtracker.core.ui.theme.CinematiqueColors
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) viewModel.exportData(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importData(uri)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            val message = when (event) {
                is SettingsEvent.ExportSuccess -> "تم تصدير البيانات بنجاح"
                is SettingsEvent.ExportFailed -> "فشل تصدير البيانات: ${event.error}"
                is SettingsEvent.ImportSuccess -> "تم استيراد البيانات بنجاح"
                is SettingsEvent.ImportFailed -> "فشل استيراد البيانات: ${event.error}"
                is SettingsEvent.ClearCacheSuccess -> "تم مسح البيانات المؤقتة"
                is SettingsEvent.ClearCacheFailed -> "فشل مسح البيانات المؤقتة: ${event.error}"
                is SettingsEvent.SyncBackupSuccess -> "تم رفع البيانات بنجاح"
                is SettingsEvent.SyncBackupFailed -> "فشل رفع البيانات: ${event.error}"
                is SettingsEvent.SyncRestoreSuccess -> "تم استرجاع البيانات بنجاح"
                is SettingsEvent.SyncRestoreFailed -> "فشل استرجاع البيانات: ${event.error}"
                is SettingsEvent.SyncRegisterSuccess -> "تم إنشاء الحساب: ${event.username}"
                is SettingsEvent.SyncRegisterFailed -> "فشل إنشاء الحساب: ${event.error}"
                is SettingsEvent.SyncLoginSuccess -> "تم تسجيل الدخول: ${event.username}"
                is SettingsEvent.SyncLoginWrongPassword -> "كلمة المرور غير صحيحة"
                is SettingsEvent.SyncLoginFailed -> "فشل تسجيل الدخول: ${event.error}"
                is SettingsEvent.SyncLogoutSuccess -> "تم تسجيل الخروج"
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    val isSyncing by viewModel.isSyncing.collectAsState()
    val syncUsername by viewModel.syncUsername.collectAsState()
    val isSyncAuthenticated by viewModel.isSyncAuthenticated.collectAsState()
    var showRegisterDialog by remember { mutableStateOf(false) }
    var showLoginDialog by remember { mutableStateOf(false) }
    var showRestoreDialog by remember { mutableStateOf(false) }
    var regUsername by remember { mutableStateOf("") }
    var regPassword by remember { mutableStateOf("") }
    var loginUsername by remember { mutableStateOf("") }
    var loginPassword by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("الإعدادات") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            SettingsSection(
                title = "المظهر",
                icon = Icons.Default.Palette,
            ) {
                SwitchSetting(
                    label = "الوضع المظلم",
                    icon = Icons.Default.DarkMode,
                    checked = settings.isDarkMode,
                    onCheckedChange = viewModel::setDarkMode,
                )
                SwitchSetting(
                    label = "الرسوم المتحركة",
                    icon = Icons.Default.Animation,
                    checked = settings.animationsEnabled,
                    onCheckedChange = viewModel::setAnimationsEnabled,
                )
            }
            Spacer(Modifier.height(16.dp))

            SettingsSection(
                title = "اللغة والنصوص",
                icon = Icons.Default.Language,
            ) {
                ToggleSetting(
                    label = "لغة الملصقات",
                    icon = Icons.Default.Image,
                    options = listOf("ar" to "العربية", "en" to "English"),
                    selected = settings.posterLanguage,
                    onSelect = viewModel::setPosterLanguage,
                )
                Spacer(Modifier.height(8.dp))
                ToggleSetting(
                    label = "لغة العناوين",
                    icon = Icons.Default.TextFields,
                    options = listOf("ar" to "العربية", "en" to "English"),
                    selected = settings.titleLanguage,
                    onSelect = viewModel::setTitleLanguage,
                )
            }
            Spacer(Modifier.height(16.dp))

            SettingsSection(
                title = "مقياس التقييم",
                icon = Icons.Default.Star,
            ) {
                ToggleSetting(
                    label = "مقياس التقييم",
                    icon = Icons.Default.StarBorder,
                    options = listOf(5 to "5 نجوم", 10 to "10 نقاط"),
                    selected = settings.ratingScale,
                    onSelect = viewModel::setRatingScale,
                )
            }
            Spacer(Modifier.height(16.dp))

            SettingsSection(
                title = "البيانات والنسخ",
                icon = Icons.Default.Cloud,
            ) {
                ActionSetting(
                    label = "تصدير ملف البيانات",
                    icon = Icons.Default.FileUpload,
                    subtitle = "تصدير جميع البيانات إلى ملف",
                    onClick = { exportLauncher.launch("tvtracker_backup.json") },
                )
                ActionSetting(
                    label = "استيراد البيانات",
                    icon = Icons.Default.FileDownload,
                    subtitle = "استيراد الملف من جهازك",
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                )
                ActionSetting(
                    label = "مسح البيانات المؤقتة",
                    icon = Icons.Default.DeleteSweep,
                    subtitle = "مسح جميع البيانات الوسيطة المخزنة",
                    onClick = { viewModel.clearCache() },
                )
            }
            Spacer(Modifier.height(16.dp))

            SettingsSection(
                title = "المزامنة (السحابة)",
                icon = Icons.Default.CloudSync,
            ) {
                if (isSyncAuthenticated && syncUsername != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Default.AccountCircle,
                            contentDescription = null,
                            modifier = Modifier.size(40.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = syncUsername ?: "---",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "أنت مسجل الدخول حالياً",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    ActionSetting(
                        label = "رفع بيانات...",
                        icon = Icons.Default.CloudUpload,
                        subtitle = "رفع البيانات إلى السحابة",
                        onClick = { viewModel.syncBackup() },
                        enabled = !isSyncing,
                    )
                    ActionSetting(
                        label = "تنزيل البيانات",
                        icon = Icons.Default.CloudDownload,
                        subtitle = "استرجاع آخر نسخة من السحابة",
                        onClick = { showRestoreDialog = true },
                        enabled = !isSyncing,
                    )
                    ActionSetting(
                        label = "تسجيل الخروج",
                        icon = Icons.Default.Logout,
                        subtitle = "تسجيل الخروج من حساب السحابة",
                        onClick = { viewModel.syncLogout() },
                    )
                } else {
                    Text(
                        text = "أنت غير متصل بالسحابة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                    ActionSetting(
                        label = "إنشاء حساب",
                        icon = Icons.Default.PersonAdd,
                        subtitle = "إنشاء حساب جديد للسحابة",
                        onClick = { showRegisterDialog = true },
                    )
                    ActionSetting(
                        label = "تسجيل الدخول",
                        icon = Icons.Default.Login,
                        subtitle = "تسجيل الدخول إلى حساب السحابة",
                        onClick = { showLoginDialog = true },
                    )
                }
            }
            Spacer(Modifier.height(32.dp))

            SettingsSection(
                title = "حول",
                icon = Icons.Default.Info,
            ) {
                Text(
                    text = "TV Tracker\nالإصدار 1.0",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(32.dp))
        }
    }

    if (showRegisterDialog) {
        AlertDialog(
            onDismissRequest = { showRegisterDialog = false },
            title = { Text("إنشاء حساب") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = regUsername,
                        onValueChange = { regUsername = it },
                        label = { Text("اسم المستخدم") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = regPassword,
                        onValueChange = { regPassword = it },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (regUsername.isNotBlank() && regPassword.isNotBlank()) {
                            viewModel.syncRegister(regUsername.trim(), regPassword.trim())
                            showRegisterDialog = false
                        }
                    },
                    enabled = regUsername.isNotBlank() && regPassword.isNotBlank(),
                ) { Text("إنشاء") }
            },
            dismissButton = {
                TextButton(onClick = { showRegisterDialog = false }) { Text("إلغاء") }
            },
        )
    }

    if (showLoginDialog) {
        AlertDialog(
            onDismissRequest = { showLoginDialog = false },
            title = { Text("تسجيل الدخول") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = loginUsername,
                        onValueChange = { loginUsername = it },
                        label = { Text("اسم المستخدم") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = loginPassword,
                        onValueChange = { loginPassword = it },
                        label = { Text("كلمة المرور") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (loginUsername.isNotBlank() && loginPassword.isNotBlank()) {
                            viewModel.syncLogin(loginUsername.trim(), loginPassword.trim())
                            showLoginDialog = false
                        }
                    },
                    enabled = loginUsername.isNotBlank() && loginPassword.isNotBlank(),
                ) { Text("دخول") }
            },
            dismissButton = {
                TextButton(onClick = { showLoginDialog = false }) { Text("إلغاء") }
            },
        )
    }

    if (showRestoreDialog) {
        AlertDialog(
            onDismissRequest = { showRestoreDialog = false },
            title = { Text("تنزيل البيانات") },
            text = { Text("هل أنت متأكد من استرجاع آخر نسخة من السحابة؟ سيتم استبدال البيانات المحلية.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.syncRestore()
                        showRestoreDialog = false
                    },
                ) { Text("استرجاع") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreDialog = false }) { Text("إلغاء") }
            },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = CinematiqueColors.SmokedGlass,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(4.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = CinematiqueSpacing.md, vertical = CinematiqueSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = CinematiqueColors.ActiveAccent,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = CinematiqueColors.ActiveAccent,
                )
            }
            content()
        }
    }
}

@Composable
private fun SwitchSetting(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = CinematiqueSpacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = CinematiqueColors.SlateSilver,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = CinematiqueColors.ActiveAccent,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = CinematiqueColors.ActiveAccent,
                checkedTrackColor = CinematiqueColors.ActiveAccent.copy(alpha = 0.3f),
                uncheckedThumbColor = CinematiqueColors.SlateSilver,
                uncheckedTrackColor = CinematiqueColors.InteractiveGray,
            ),
        )
    }
}

@Composable
private fun <T> ToggleSetting(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = CinematiqueColors.SlateSilver,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = CinematiqueColors.ActiveAccent,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) {
            options.forEach { (value, labelText) ->
                val isSelected = value == selected
                TextButton(
                    onClick = { onSelect(value) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (isSelected) CinematiqueColors.ActiveAccent
                        else CinematiqueColors.SlateSilver,
                    ),
                ) {
                    Text(
                        text = labelText,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionSetting(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = if (enabled) CinematiqueColors.SlateSilver
            else CinematiqueColors.SlateSilver.copy(alpha = 0.4f),
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = CinematiqueColors.ActiveAccent,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = CinematiqueColors.SlateSilver,
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(18.dp),
        )
    }
}

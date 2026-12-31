package com.maximus.shop

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.maximus.shop.data.GroceryDictionary
import com.maximus.shop.data.ShopRepository
import com.maximus.shop.model.Aisle
import com.maximus.shop.model.HistoryTrip
import com.maximus.shop.model.ShopItem
import com.maximus.shop.model.ShopState
import com.maximus.shop.parser.ShoppingParser
import com.maximus.shop.receipt.ParsedReceipt
import com.maximus.shop.receipt.ReceiptScanner
import com.maximus.shop.service.WhatsAppListenerService
import com.maximus.shop.update.AppUpdater
import com.maximus.shop.update.RulesManager
import com.maximus.shop.update.UpdateCheckResult
import com.maximus.shop.update.UpdateInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val BgDeep = Color(0xFF060A12)
private val SurfaceCard = Color(0xFF101827)
private val SurfaceElevated = Color(0xFF152035)
private val SurfaceChecked = Color(0xFF0B111C)
private val Hairline = Color(0xFF1E2D45)
private val Emerald = Color(0xFF10B981)
private val EmeraldBright = Color(0xFF34D399)
private val EmeraldDim = Color(0xFF064E3B)
private val Amber = Color(0xFFF59E0B)
private val Sky = Color(0xFF38BDF8)
private val Rose = Color(0xFFF43F5E)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextSecondary = Color(0xFF94A3B8)
private val TextDim = Color(0xFF64748B)

class MainActivity : ComponentActivity() {

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShopRepository.init(this)
        RulesManager.loadCached(this)
        handleIncomingShare(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestNotifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            val state by ShopRepository.state.collectAsState()
            LaunchedEffect(state.keepScreenOn) {
                if (state.keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            MaximusShopTheme {
                MaximusShopApp(state = state)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingShare(intent)
    }

    private fun handleIncomingShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
            if (sharedText.isNotBlank()) {
                val parsed = ShoppingParser.parseItems(sharedText, requireHeuristic = false)
                if (parsed.isNotEmpty()) {
                    val added = ShopRepository.addItems(
                        context = this,
                        names = parsed,
                        source = "Поделиться",
                        markAsNew = true
                    )
                    Toast.makeText(this, "Добавлено пунктов: $added", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}

@Composable
private fun MaximusShopTheme(content: @Composable () -> Unit) {
    val scheme = darkColorScheme(
        primary = Emerald,
        secondary = Sky,
        background = BgDeep,
        surface = SurfaceCard,
        onPrimary = Color(0xFF042F2E),
        onBackground = TextPrimary,
        onSurface = TextPrimary,
        outline = Hairline
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

private fun formatShekel(amount: Double): String {
    val clean = if (amount % 1.0 == 0.0) String.format(Locale.US, "%.0f", amount)
    else String.format(Locale.US, "%.2f", amount)
    return "₪$clean"
}

private fun isNotificationAccessEnabled(context: Context): Boolean {
    val cn = ComponentName(context, WhatsAppListenerService::class.java).flattenToString()
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    return !flat.isNullOrBlank() && flat.contains(cn)
}

private fun isBatteryOptimizationIgnored(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun requestIgnoreBatteryOptimization(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Exception) {
        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(fallback)
    }
}

private fun openNotificationAccessSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private fun sendMissingToWhatsApp(context: Context, missingItems: List<ShopItem>) {
    val text = "Нет в наличии, уточни пожалуйста:\n" + missingItems.joinToString("\n") {
        val q = if (it.quantity > 1) " ×${it.quantity}" else ""
        "• ${it.name}$q"
    }
    sendTextToWhatsApp(context, text)
}

private fun sendTextToWhatsApp(context: Context, text: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        setPackage("com.whatsapp")
    }
    try {
        context.startActivity(sendIntent)
    } catch (_: Exception) {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                },
                "Отправить в WhatsApp"
            )
        )
    }
}

private fun sharePhotoToWhatsApp(context: Context, photoUri: Uri, caption: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, photoUri)
        putExtra(Intent.EXTRA_TEXT, caption)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setPackage("com.whatsapp")
    }
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        context.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/jpeg"
                    putExtra(Intent.EXTRA_STREAM, photoUri)
                    putExtra(Intent.EXTRA_TEXT, caption)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Отправить фото полки"
            )
        )
    }
}

private fun createTempPhotoFile(context: Context, folder: String, prefix: String): Pair<File, Uri> {
    val baseDir = if (folder == "receipts") context.filesDir else context.cacheDir
    val dir = File(baseDir, folder).apply { mkdirs() }
    val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    return file to uri
}

@Composable
private fun MaximusShopApp(state: ShopState) {
    val context = LocalContext.current
    var currentTab by remember { mutableIntStateOf(0) }
    var listenerEnabled by remember { mutableStateOf(isNotificationAccessEnabled(context)) }
    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    LaunchedEffect(Unit) {
        RulesManager.syncFromGitHub(context)
        val check = AppUpdater.checkForUpdate()
        if (check is UpdateCheckResult.Available) {
            availableUpdate = check.info
        }
    }

    LaunchedEffect(currentTab) {
        listenerEnabled = isNotificationAccessEnabled(context)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDeep)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(Emerald, Color(0xFF059669)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.ShoppingCart,
                            contentDescription = null,
                            tint = Color(0xFF042F2E),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f, fill = false).padding(end = 8.dp)) {
                        Text(
                            text = "MAXIMUS SHOP",
                            fontWeight = FontWeight.Black,
                            fontSize = 16.sp,
                            maxLines = 1,
                            letterSpacing = 0.5.sp,
                            color = TextPrimary
                        )
                        Text(
                            text = "v${BuildConfig.VERSION_NAME} • Умный список",
                            fontSize = 11.sp,
                            color = TextDim
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (listenerEnabled) Emerald.copy(alpha = 0.14f) else Rose.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, if (listenerEnabled) Emerald.copy(alpha = 0.45f) else Rose.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                openNotificationAccessSettings(context)
                                listenerEnabled = isNotificationAccessEnabled(context)
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (listenerEnabled) EmeraldBright else Rose)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (listenerEnabled) "WA ON" else "WA OFF",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (listenerEnabled) EmeraldBright else Rose
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (state.keepScreenOn) Amber.copy(alpha = 0.14f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (state.keepScreenOn) Amber.copy(alpha = 0.45f) else Hairline),
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { ShopRepository.setKeepScreenOn(context, !state.keepScreenOn) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (state.keepScreenOn) Icons.Default.WbSunny else Icons.Default.Bedtime,
                                contentDescription = "Экран",
                                tint = if (state.keepScreenOn) Amber else TextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when (currentTab) {
                    0 -> ShoppingListTab(
                        state = state,
                        listenerEnabled = listenerEnabled,
                        availableUpdate = availableUpdate,
                        onOpenUpdate = { currentTab = 2 },
                        onOpenListenerSettings = { openNotificationAccessSettings(context) }
                    )
                    1 -> HistoryTab(state = state)
                    2 -> SettingsTab(
                        state = state,
                        listenerEnabled = listenerEnabled,
                        initialUpdate = availableUpdate,
                        onUpdateFound = { availableUpdate = it },
                        onRefreshStatus = { listenerEnabled = isNotificationAccessEnabled(context) }
                    )
                }
            }
        }

        // Solid Floating Pill Bottom Navigation Bar
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .fillMaxWidth()
                .height(66.dp),
            shape = RoundedCornerShape(30.dp),
            color = Color(0xFF11192A),
            border = BorderStroke(1.dp, Hairline),
            shadowElevation = 14.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FloatingNavItem(
                    label = "Список",
                    icon = Icons.Default.ShoppingCart,
                    selected = currentTab == 0,
                    hasDot = state.items.any { !it.isChecked },
                    dotColor = Emerald,
                    onClick = { currentTab = 0 }
                )
                FloatingNavItem(
                    label = "История",
                    icon = Icons.Default.History,
                    selected = currentTab == 1,
                    hasDot = false,
                    dotColor = Sky,
                    onClick = { currentTab = 1 }
                )
                FloatingNavItem(
                    label = "Настройки",
                    icon = Icons.Default.Tune,
                    selected = currentTab == 2,
                    hasDot = availableUpdate != null,
                    dotColor = Amber,
                    onClick = { currentTab = 2 }
                )
            }
        }
    }
}

@Composable
private fun FloatingNavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    hasDot: Boolean,
    dotColor: Color,
    onClick: () -> Unit
) {
    val bg by animateColorAsState(
        targetValue = if (selected) Emerald.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = tween(220),
        label = "navBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) EmeraldBright else TextSecondary,
        animationSpec = tween(220),
        label = "navColor"
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(21.dp))
            if (hasDot && !selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 5.dp, y = (-4).dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
        AnimatedVisibility(visible = selected) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = contentColor, maxLines = 1)
        }
    }
}

@Composable
private fun ShoppingListTab(
    state: ShopState,
    listenerEnabled: Boolean,
    availableUpdate: UpdateInfo?,
    onOpenUpdate: () -> Unit,
    onOpenListenerSettings: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var inputText by remember { mutableStateOf("") }
    var lastDeletedItem by remember { mutableStateOf<ShopItem?>(null) }
    var showFinishDialog by remember { mutableStateOf(false) }

    // Shelf photo camera (#12)
    var pendingShelfItem by remember { mutableStateOf<ShopItem?>(null) }
    var pendingShelfUri by remember { mutableStateOf<Uri?>(null) }
    val shelfCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val uri = pendingShelfUri
        val item = pendingShelfItem
        if (ok && uri != null && item != null) {
            sharePhotoToWhatsApp(context, uri, "${item.name}: такой подойдёт?")
        }
        pendingShelfUri = null
        pendingShelfItem = null
    }

    LaunchedEffect(lastDeletedItem) {
        if (lastDeletedItem != null) {
            delay(4500L)
            lastDeletedItem = null
        }
    }

    val unchecked = remember(state.items) { state.items.filter { !it.isChecked } }
    val checked = remember(state.items) { state.items.filter { it.isChecked } }
    val missing = remember(unchecked) { unchecked.filter { it.isMissing } }
    val frequentItems = remember(state.history, state.items) { ShopRepository.getFrequentItems(state, limit = 8) }
    val cartTotal = remember(checked) { checked.mapNotNull { it.price?.times(it.quantity) }.sum() }
    val listTotal = remember(state.items) { state.items.mapNotNull { it.price?.times(it.quantity) }.sum() }
    val hasAnyPrice = remember(state.items) { state.items.any { it.price != null } }
    val total = state.items.size
    val progressTarget = if (total == 0) 0f else checked.size.toFloat() / total.toFloat()
    val progress by animateFloatAsState(progressTarget, animationSpec = tween(350), label = "prog")
    val hasNew = state.items.any { it.isNew && !it.isChecked }

    fun submitInput() {
        val parsed = ShoppingParser.parseItems(inputText, requireHeuristic = false)
        if (parsed.isNotEmpty()) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            ShopRepository.addItems(context, parsed, source = "Вручную", markAsNew = false)
            inputText = ""
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (availableUpdate != null) {
                item(key = "upd_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Sky.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Sky.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenUpdate() }
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = Sky)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Доступно обновление v${availableUpdate.versionName}", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TextPrimary)
                                Text("Нажми, чтобы обновить прямо из программы", fontSize = 11.sp, color = TextSecondary)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Sky)
                        }
                    }
                }
            }

            if (!listenerEnabled) {
                item(key = "wa_banner") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Amber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Amber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenListenerSettings() }
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = Amber)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Включи перехват WhatsApp", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = TextPrimary)
                                Text("Разреши доступ к уведомлениям для авто-списков", fontSize = 12.sp, color = TextSecondary)
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Amber)
                        }
                    }
                }
            }

            // Hero Progress Card
            item(key = "hero_card") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFF132238), Color(0xFF0E1D2F), Color(0xFF0B2426))))
                        .border(1.dp, Color(0xFF213853), RoundedCornerShape(22.dp))
                        .padding(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = if (total == 0) "Список чист" else "Осталось купить: ${unchecked.size}",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = TextPrimary
                                )
                                val subtitle = if (state.lastInterceptInfo.isNotBlank()) "WhatsApp • ${state.lastInterceptInfo}"
                                else "Слушаю: ${state.contacts.joinToString(", ")}"
                                Spacer(Modifier.height(2.dp))
                                Text(subtitle, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Emerald.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, Emerald.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = if (total == 0) "0%" else "${(progressTarget * 100).toInt()}%",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Black,
                                    color = EmeraldBright,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Color(0xFF1B2B41))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(progress)
                                    .clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(Emerald, EmeraldBright)))
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = if (hasAnyPrice) "Корзина: ${checked.size}/$total • ${formatShekel(cartTotal)} (весь ${formatShekel(listTotal)})"
                                else "В корзине: ${checked.size} из $total",
                                fontSize = 11.sp,
                                color = if (hasAnyPrice) EmeraldBright else TextSecondary
                            )
                            if (missing.isNotEmpty()) {
                                Text("Уточнить: ${missing.size}", fontSize = 11.sp, color = Amber, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Quick Add Bar
            item(key = "quick_add") {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = {
                            Text("Добавить товар или список...", fontSize = 14.sp, color = TextDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = SurfaceCard,
                            unfocusedContainerColor = SurfaceCard,
                            focusedBorderColor = Emerald,
                            unfocusedBorderColor = Hairline
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { submitInput() })
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(listOf(Emerald, Color(0xFF059669))))
                            .clickable { submitInput() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Добавить", tint = Color(0xFF042F2E), modifier = Modifier.size(26.dp))
                    }
                }
            }

            // Action chips
            item(key = "chip_row") {
                LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ActionPill(
                            text = if (state.groupByAisle) "По отделам" else "Списком",
                            icon = if (state.groupByAisle) Icons.Default.Category else Icons.AutoMirrored.Filled.List,
                            active = state.groupByAisle,
                            accent = Sky,
                            onClick = { ShopRepository.setGroupByAisle(context, !state.groupByAisle) }
                        )
                    }
                    if (missing.isNotEmpty()) {
                        item {
                            ActionPill(
                                text = "Уточнить (${missing.size})",
                                icon = Icons.AutoMirrored.Filled.Send,
                                active = true,
                                accent = Amber,
                                onClick = { sendMissingToWhatsApp(context, missing) }
                            )
                        }
                    }
                    if (hasNew) {
                        item {
                            ActionPill(
                                text = "Сброс «Новое»",
                                icon = Icons.Default.DoneAll,
                                active = false,
                                accent = EmeraldBright,
                                onClick = { ShopRepository.clearNewBadges(context) }
                            )
                        }
                    }
                }
            }

            if (frequentItems.isNotEmpty()) {
                item(key = "frequent_row") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Частые покупки • нажми чтобы добавить", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = TextDim, modifier = Modifier.padding(start = 4.dp))
                        LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(frequentItems, key = { "freq_$it" }) { name ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = SurfaceElevated,
                                    border = BorderStroke(1.dp, Hairline),
                                    modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        ShopRepository.addItems(context, listOf(name), source = "Частые", markAsNew = false)
                                    }
                                ) {
                                    Text("+ $name", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextPrimary, maxLines = 1, modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp))
                                }
                            }
                        }
                    }
                }
            }

            if (state.items.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = SurfaceCard,
                        border = BorderStroke(1.dp, Hairline)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 34.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier.size(66.dp).clip(CircleShape).background(Emerald.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.ShoppingBasket, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(32.dp))
                            }
                            Spacer(Modifier.height(14.dp))
                            Text("Жду список от ${state.contacts.firstOrNull() ?: "контакта"}", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrimary)
                            Spacer(Modifier.height(6.dp))
                            Text("Когда в WhatsApp прилетит сообщение со списком — оно автоматически появится здесь по отделам.", fontSize = 13.sp, color = TextSecondary)
                        }
                    }
                }
            } else {
                if (state.groupByAisle) {
                    val grouped = unchecked.groupBy { it.aisle }
                    state.aisleOrder.forEach { aisle ->
                        val aisleItems = grouped[aisle].orEmpty()
                        if (aisleItems.isNotEmpty()) {
                            item(key = "hdr_${aisle.name}") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp, start = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(aisle.emoji, fontSize = 15.sp)
                                    Text(aisle.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Sky, letterSpacing = 0.3.sp)
                                    Surface(shape = CircleShape, color = Sky.copy(alpha = 0.14f)) {
                                        Text("${aisleItems.size}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Sky, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                                    }
                                }
                            }
                            items(aisleItems, key = { it.id }) { item ->
                                ShoppingItemCard(
                                    item = item,
                                    onDelete = { lastDeletedItem = ShopRepository.removeItem(context, item.id) },
                                    onTakeShelfPhoto = {
                                        val (_, uri) = createTempPhotoFile(context, "photos", "shelf")
                                        pendingShelfItem = item
                                        pendingShelfUri = uri
                                        shelfCameraLauncher.launch(uri)
                                    }
                                )
                            }
                        }
                    }
                } else {
                    items(unchecked, key = { it.id }) { item ->
                        ShoppingItemCard(
                            item = item,
                            onDelete = { lastDeletedItem = ShopRepository.removeItem(context, item.id) },
                            onTakeShelfPhoto = {
                                val (_, uri) = createTempPhotoFile(context, "photos", "shelf")
                                pendingShelfItem = item
                                pendingShelfUri = uri
                                shelfCameraLauncher.launch(uri)
                            }
                        )
                    }
                }

                if (checked.isNotEmpty()) {
                    item(key = "checked_hdr") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("В корзине", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = EmeraldBright)
                                Surface(shape = CircleShape, color = Emerald.copy(alpha = 0.16f)) {
                                    Text("${checked.size}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EmeraldBright, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                }
                            }
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (unchecked.isNotEmpty()) {
                                        showFinishDialog = true
                                    } else {
                                        ShopRepository.finishShopping(context)
                                        Toast.makeText(context, "Покупки сохранены в историю", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Emerald),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF042F2E), modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Завершить", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF042F2E))
                            }
                        }
                    }
                    items(checked, key = { it.id }) { item ->
                        ShoppingItemCard(
                            item = item,
                            onDelete = { lastDeletedItem = ShopRepository.removeItem(context, item.id) },
                            onTakeShelfPhoto = { }
                        )
                    }
                }
            }
        }

        // Undo Bar (#13)
        AnimatedVisibility(
            visible = lastDeletedItem != null,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, bottom = 90.dp)
        ) {
            val deleted = lastDeletedItem
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF1F2937),
                border = BorderStroke(1.dp, Emerald.copy(alpha = 0.5f)),
                shadowElevation = 10.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Удалено: ${deleted?.name.orEmpty()}",
                        fontSize = 13.sp,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        if (deleted != null) ShopRepository.restoreItem(context, deleted)
                        lastDeletedItem = null
                    }) {
                        Text("ВЕРНУТЬ", fontWeight = FontWeight.Black, color = EmeraldBright, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    // Pre-finish dialog (#15) when unchecked items remain
    if (showFinishDialog) {
        AlertDialog(
            onDismissRequest = { showFinishDialog = false },
            containerColor = SurfaceCard,
            title = { Text("Осталось некупленных: ${unchecked.size}", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Text(
                    "Неотмеченные товары: ${unchecked.take(5).joinToString(", ") { it.name }}" +
                        if (unchecked.size > 5) " и ещё ${unchecked.size - 5}" else "",
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald),
                    onClick = {
                        ShopRepository.finishShopping(context)
                        showFinishDialog = false
                        Toast.makeText(context, "Купленное сохранено, остаток оставлен на потом", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Сохранить и оставить", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val text = "Осталось уточнить/не взял:\n" + unchecked.joinToString("\n") { "• ${it.name}" }
                        sendTextToWhatsApp(context, text)
                        showFinishDialog = false
                    }) {
                        Text("Спросить в WA", color = Amber)
                    }
                    TextButton(onClick = { showFinishDialog = false }) {
                        Text("Отмена", color = TextSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun ActionPill(text: String, icon: ImageVector, active: Boolean, accent: Color, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) accent.copy(alpha = 0.16f) else SurfaceCard,
        border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.55f) else Hairline),
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = if (active) accent else TextSecondary, modifier = Modifier.size(15.dp))
            Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (active) accent else TextPrimary, maxLines = 1, softWrap = false)
        }
    }
}

@Composable
private fun ShoppingItemCard(
    item: ShopItem,
    onDelete: () -> Unit,
    onTakeShelfPhoto: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showEditDialog by remember { mutableStateOf(false) }
    var showHebrew by remember { mutableStateOf(false) }
    val hebrewHint = remember(item.name) { GroceryDictionary.translateToHebrew(item.name) }

    val bg by animateColorAsState(
        targetValue = when {
            item.isChecked -> SurfaceChecked
            item.isMissing -> Amber.copy(alpha = 0.12f)
            else -> SurfaceCard
        },
        animationSpec = tween(200),
        label = "cardBg"
    )
    val border by animateColorAsState(
        targetValue = when {
            item.isMissing -> Amber.copy(alpha = 0.75f)
            item.isNew && !item.isChecked -> Emerald.copy(alpha = 0.65f)
            item.isChecked -> Color(0xFF141E2F)
            else -> Hairline
        },
        animationSpec = tween(200),
        label = "cardBorder"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                ShopRepository.toggleChecked(context, item.id)
            }
    ) {
        Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (item.isChecked) Brush.linearGradient(listOf(Emerald, EmeraldBright))
                            else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .border(
                            width = 2.dp,
                            color = when {
                                item.isChecked -> EmeraldBright
                                item.isMissing -> Amber
                                else -> Color(0xFF334155)
                            },
                            shape = RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.isChecked) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF042F2E), modifier = Modifier.size(19.dp))
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = item.name,
                            fontSize = 16.sp,
                            fontWeight = if (item.isChecked) FontWeight.Normal else FontWeight.SemiBold,
                            color = if (item.isChecked) TextDim else TextPrimary,
                            textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (item.isNew && !item.isChecked) {
                            Spacer(Modifier.width(7.dp))
                            Surface(
                                color = Emerald.copy(alpha = 0.2f),
                                border = BorderStroke(1.dp, Emerald.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(7.dp)
                            ) {
                                Text("НОВОЕ", fontSize = 9.sp, fontWeight = FontWeight.Black, color = EmeraldBright, modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp))
                            }
                        }
                    }

                    if (item.note.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(item.note, fontSize = 12.sp, color = Sky, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }

                    if (showHebrew && hebrewHint != null) {
                        Spacer(Modifier.height(3.dp))
                        Text("עב: $hebrewHint", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = EmeraldBright)
                    }
                }

                if (!item.isChecked) {
                    IconButton(
                        onClick = { ShopRepository.toggleMissing(context, item.id) },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = "Нет в наличии", tint = if (item.isMissing) Amber else TextDim, modifier = Modifier.size(19.dp))
                    }
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Удалить", tint = TextDim.copy(alpha = 0.7f), modifier = Modifier.size(17.dp))
                }
            }

            // Compact bottom action strip: Qty -/+ (#8), Price/Note, Hebrew (#17), Shelf photo (#12)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 42.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Quantity stepper (- 1 +)
                Surface(shape = RoundedCornerShape(9.dp), color = BgDeep, border = BorderStroke(1.dp, Hairline)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "−",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            modifier = Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                ShopRepository.updateQuantity(context, item.id, -1)
                            }.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                        Text(
                            text = "${item.quantity}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 3.dp)
                        )
                        Text(
                            text = "+",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = EmeraldBright,
                            modifier = Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                ShopRepository.updateQuantity(context, item.id, 1)
                            }.padding(horizontal = 9.dp, vertical = 2.dp)
                        )
                    }
                }

                // Price + note editor
                Surface(
                    shape = RoundedCornerShape(9.dp),
                    color = if (item.price != null) Emerald.copy(alpha = 0.14f) else SurfaceElevated,
                    border = BorderStroke(1.dp, if (item.price != null) Emerald.copy(alpha = 0.45f) else Hairline),
                    modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable { showEditDialog = true }
                ) {
                    Text(
                        text = if (item.price != null) formatShekel(item.price * item.quantity) else "+ ₪ / зам.",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (item.price != null) EmeraldBright else TextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Hebrew 1-tap lookup (#17)
                if (hebrewHint != null) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = if (showHebrew) Sky.copy(alpha = 0.2f) else SurfaceElevated,
                        border = BorderStroke(1.dp, if (showHebrew) Sky.copy(alpha = 0.55f) else Hairline),
                        modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable { showHebrew = !showHebrew }
                    ) {
                        Text("עב", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (showHebrew) Sky else TextSecondary, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }

                // Shelf photo shortcut (#12) when marked missing
                if (item.isMissing && !item.isChecked) {
                    Surface(
                        shape = RoundedCornerShape(9.dp),
                        color = Amber.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, Amber.copy(alpha = 0.55f)),
                        modifier = Modifier.clip(RoundedCornerShape(9.dp)).clickable { onTakeShelfPhoto() }
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = Amber, modifier = Modifier.size(13.dp))
                            Text("Фото", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Amber)
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        var priceText by remember(item.id) {
            mutableStateOf(
                if (item.price != null) {
                    if (item.price % 1.0 == 0.0) String.format(Locale.US, "%.0f", item.price)
                    else String.format(Locale.US, "%.2f", item.price)
                } else ""
            )
        }
        var noteText by remember(item.id) { mutableStateOf(item.note) }

        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            containerColor = SurfaceCard,
            title = { Text(item.name, fontWeight = FontWeight.Bold, color = TextPrimary, fontSize = 17.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it.replace(",", ".") },
                        label = { Text("Цена за 1 шт. в ₪") },
                        placeholder = { Text("Например: 12.90") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Заметка (какой брать)") },
                        placeholder = { Text("Например: без лактозы, 2%") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald),
                    onClick = {
                        val parsed = priceText.trim().toDoubleOrNull()
                        ShopRepository.updateItemMeta(context, item.id, parsed, noteText)
                        showEditDialog = false
                    }
                ) {
                    Text("Сохранить", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Отмена", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun HistoryTab(state: ShopState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy • HH:mm", Locale.getDefault()) }

    var pendingReceiptFile by remember { mutableStateOf<File?>(null) }
    var pendingReceiptUri by remember { mutableStateOf<Uri?>(null) }
    var isScanning by remember { mutableStateOf(false) }
    var scannedResult by remember { mutableStateOf<Pair<ParsedReceipt, String>?>(null) }

    val receiptCameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { ok ->
        val file = pendingReceiptFile
        val uri = pendingReceiptUri
        if (ok && file != null && uri != null) {
            scope.launch {
                isScanning = true
                val parsed = ReceiptScanner.scanReceipt(context, uri)
                isScanning = false
                scannedResult = parsed to file.absolutePath
            }
        }
    }

    val receiptGalleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isScanning = true
                val parsed = ReceiptScanner.scanReceipt(context, uri)
                isScanning = false
                scannedResult = parsed to ""
            }
        }
    }

    // Monthly stats (#14)
    val nowCal = Calendar.getInstance()
    val thisMonthTrips = remember(state.history) {
        state.history.filter { trip ->
            val c = Calendar.getInstance().apply { timeInMillis = trip.completedAt }
            c.get(Calendar.YEAR) == nowCal.get(Calendar.YEAR) && c.get(Calendar.MONTH) == nowCal.get(Calendar.MONTH)
        }
    }
    val monthTotal = thisMonthTrips.mapNotNull { it.totalPrice }.sum()
    val monthSaved = thisMonthTrips.mapNotNull { it.discountSaved }.sum()
    val storeTotals = remember(thisMonthTrips) {
        thisMonthTrips
            .filter { it.storeName.isNotBlank() && it.totalPrice != null }
            .groupBy { it.storeName }
            .mapValues { (_, list) -> list.sumOf { it.totalPrice ?: 0.0 } }
            .entries.sortedByDescending { it.value }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Monthly spending & receipt scanner card
        item(key = "stats_card") {
            Surface(
                color = SurfaceCard,
                border = BorderStroke(1.dp, Hairline),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Статистика и чеки (этот месяц)", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrimary)
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("Потрачено", fontSize = 11.sp, color = TextDim)
                            Text(formatShekel(monthTotal), fontSize = 22.sp, fontWeight = FontWeight.Black, color = EmeraldBright)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Сэкономлено (скидки)", fontSize = 11.sp, color = TextDim)
                            Text(formatShekel(monthSaved), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Amber)
                        }
                    }

                    if (storeTotals.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        storeTotals.take(4).forEach { (store, sum) ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(store, fontSize = 12.sp, color = TextSecondary)
                                Text(formatShekel(sum), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Sky)
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val (file, uri) = createTempPhotoFile(context, "receipts", "receipt")
                                pendingReceiptFile = file
                                pendingReceiptUri = uri
                                receiptCameraLauncher.launch(uri)
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald)
                        ) {
                            Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = Color(0xFF042F2E), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isScanning) "Читаю..." else "Сфотать чек", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { receiptGalleryLauncher.launch("image/*") },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Hairline)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, tint = Sky, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (state.history.isEmpty()) {
            item {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    Text("История покупок пока пуста", color = TextSecondary, fontSize = 14.sp)
                }
            }
        } else {
            items(state.history, key = { it.id }) { trip: HistoryTrip ->
                Surface(
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, Hairline),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                Text(fmt.format(Date(trip.completedAt)), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Sky)
                                if (trip.totalPrice != null) {
                                    Surface(shape = CircleShape, color = Emerald.copy(alpha = 0.16f)) {
                                        Text(formatShekel(trip.totalPrice), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = EmeraldBright, modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp))
                                    }
                                }
                                if (trip.discountSaved != null && trip.discountSaved > 0.0) {
                                    Surface(shape = CircleShape, color = Amber.copy(alpha = 0.16f)) {
                                        Text("-${formatShekel(trip.discountSaved)}", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Amber, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                                    }
                                }
                            }
                            IconButton(onClick = { ShopRepository.deleteHistoryTrip(context, trip.id) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = TextDim)
                            }
                        }
                        if (trip.storeName.isNotBlank()) {
                            Text(trip.storeName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.padding(top = 4.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        trip.items.forEach { itemName ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        ShopRepository.addItems(context, listOf(itemName.substringBefore(" ×")), "Из истории", markAsNew = false)
                                        Toast.makeText(context, "Возвращено: $itemName", Toast.LENGTH_SHORT).show()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("• $itemName", fontSize = 14.sp, color = TextPrimary)
                                if (!itemName.startsWith("Чек") && !itemName.startsWith("Фото")) {
                                    Text("+ Вернуть", fontSize = 12.sp, color = EmeraldBright, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Confirm scanned receipt dialog
    val scanPair = scannedResult
    if (scanPair != null) {
        val (parsed, photoPath) = scanPair
        var storeText by remember(scanPair) { mutableStateOf(parsed.detectedStore) }
        var totalText by remember(scanPair) {
            mutableStateOf(parsed.detectedTotal?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
        }
        var discText by remember(scanPair) {
            mutableStateOf(parsed.detectedDiscount?.let { String.format(Locale.US, "%.2f", it) }.orEmpty())
        }

        AlertDialog(
            onDismissRequest = { scannedResult = null },
            containerColor = SurfaceCard,
            title = { Text("Отчёт по чеку", fontWeight = FontWeight.Bold, color = TextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = storeText,
                        onValueChange = { storeText = it },
                        label = { Text("Супермаркет") },
                        placeholder = { Text("Shufersal, Rami Levy...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.knownStores.take(6)) { st ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceElevated,
                                border = BorderStroke(1.dp, Hairline),
                                modifier = Modifier.clickable { storeText = st }
                            ) {
                                Text(st.substringBefore(" /"), fontSize = 11.sp, color = Sky, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                            }
                        }
                    }
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { totalText = it.replace(",", ".") },
                        label = { Text("Итого по чеку (₪)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = discText,
                        onValueChange = { discText = it.replace(",", ".") },
                        label = { Text("Скидка / экономия (₪)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (parsed.candidateAmounts.isNotEmpty()) {
                        Text(
                            "Найденные суммы: ${parsed.candidateAmounts.joinToString(", ") { formatShekel(it) }}",
                            fontSize = 11.sp,
                            color = TextDim
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald),
                    onClick = {
                        ShopRepository.addReceiptRecord(
                            context = context,
                            storeName = storeText,
                            totalPrice = totalText.trim().toDoubleOrNull(),
                            discountSaved = discText.trim().toDoubleOrNull(),
                            photoPath = photoPath
                        )
                        scannedResult = null
                        Toast.makeText(context, "Чек сохранён в статистику", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    Text("Сохранить чек", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { scannedResult = null }) {
                    Text("Отмена", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun SettingsTab(
    state: ShopState,
    listenerEnabled: Boolean,
    initialUpdate: UpdateInfo?,
    onUpdateFound: (UpdateInfo?) -> Unit,
    onRefreshStatus: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var newContact by remember { mutableStateOf("") }
    var testMessage by remember { mutableStateOf("Зай, купи пожалуйста молоко, 2 огурца, сыр и хлеб") }
    var testPreview by remember { mutableStateOf<List<String>>(emptyList()) }
    var batteryIgnored by remember { mutableStateOf(isBatteryOptimizationIgnored(context)) }

    var updateStatus by remember { mutableStateOf(if (initialUpdate != null) "Доступна версия v${initialUpdate.versionName}" else "Текущая версия: v${BuildConfig.VERSION_NAME}") }
    var pendingUpdate by remember { mutableStateOf(initialUpdate) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(-1) }
    var rulesStatus by remember { mutableStateOf(RulesManager.loadCached(context)) }
    var rulesSyncMsg by remember { mutableStateOf("") }
    var isSyncingRules by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Updater + OTA rules
        item {
            Surface(
                color = SurfaceCard,
                border = BorderStroke(1.dp, if (pendingUpdate != null) Sky.copy(alpha = 0.55f) else Hairline),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(Sky.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.SystemUpdate, contentDescription = null, tint = Sky)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Обновление приложения", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                            Text(updateStatus, fontSize = 12.sp, color = if (pendingUpdate != null) Sky else TextSecondary)
                        }
                    }

                    if (downloadProgress in 0..100) {
                        Spacer(Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress / 100f },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape),
                            color = Sky,
                            trackColor = Color(0xFF1B2B41)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text("Загрузка APK: $downloadProgress%", fontSize = 11.sp, color = TextSecondary)
                    }

                    Spacer(Modifier.height(12.dp))
                    if (pendingUpdate != null && downloadProgress < 0) {
                        Button(
                            onClick = {
                                val info = pendingUpdate ?: return@Button
                                scope.launch {
                                    downloadProgress = 0
                                    updateStatus = "Скачиваю v${info.versionName}..."
                                    val res = AppUpdater.downloadApk(context, info.apkUrl) { pct -> downloadProgress = pct }
                                    downloadProgress = -1
                                    res.onSuccess { file ->
                                        updateStatus = "Запускаю установку v${info.versionName}..."
                                        if (!AppUpdater.installApk(context, file)) {
                                            updateStatus = "Разреши установку для MAXIMUS SHOP и нажми ещё раз"
                                        }
                                    }.onFailure { err ->
                                        updateStatus = "Ошибка: ${err.message ?: "не удалось скачать"}"
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Sky)
                        ) {
                            Text("Скачать и установить v${pendingUpdate!!.versionName}", color = Color(0xFF082F49), fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            enabled = !isCheckingUpdate && downloadProgress < 0,
                            onClick = {
                                scope.launch {
                                    isCheckingUpdate = true
                                    updateStatus = "Проверяю обновления..."
                                    when (val res = AppUpdater.checkForUpdate()) {
                                        is UpdateCheckResult.Available -> {
                                            pendingUpdate = res.info
                                            onUpdateFound(res.info)
                                            updateStatus = "Доступна новая версия v${res.info.versionName}"
                                        }
                                        is UpdateCheckResult.UpToDate -> {
                                            pendingUpdate = null
                                            onUpdateFound(null)
                                            updateStatus = "У тебя последняя версия (v${res.currentVersion})"
                                        }
                                        is UpdateCheckResult.Error -> updateStatus = res.message
                                    }
                                    isCheckingUpdate = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SurfaceElevated)
                        ) {
                            Text(if (isCheckingUpdate) "Проверяю..." else "Проверить обновление", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        enabled = !isSyncingRules,
                        onClick = {
                            scope.launch {
                                isSyncingRules = true
                                rulesSyncMsg = "Обновляю rules.json..."
                                val res = RulesManager.syncFromGitHub(context)
                                res.onSuccess { st ->
                                    rulesStatus = st
                                    rulesSyncMsg = "Правила v${st.version} • стоп-слов: ${st.stopWordsCount}"
                                }.onFailure { rulesSyncMsg = "Не удалось обновить правила" }
                                isSyncingRules = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Emerald.copy(alpha = 0.45f))
                    ) {
                        Text(if (isSyncingRules) "Обновляю правила..." else "Обновить правила (OTA)", color = EmeraldBright, fontWeight = FontWeight.SemiBold)
                    }
                    val otaInfo = if (rulesSyncMsg.isNotBlank()) rulesSyncMsg
                    else if (rulesStatus.version > 0) "Правила v${rulesStatus.version} • стоп-слов: ${rulesStatus.stopWordsCount}"
                    else "Быстрые обновления слов и отделов без переустановки APK"
                    Spacer(Modifier.height(6.dp))
                    Text(otaInfo, fontSize = 11.sp, color = TextDim)
                }
            }
        }

        // 1. WhatsApp listener + Samsung battery protection
        item {
            Surface(
                color = SurfaceCard,
                border = BorderStroke(1.dp, if (listenerEnabled) Emerald.copy(alpha = 0.35f) else Rose.copy(alpha = 0.35f)),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(if (listenerEnabled) Emerald.copy(alpha = 0.16f) else Rose.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = if (listenerEnabled) EmeraldBright else Rose)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Перехват WhatsApp", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                            Text(
                                text = if (listenerEnabled) "Активен — списки ловятся сами" else "Выключен — нужен доступ к уведомлениям",
                                fontSize = 12.sp,
                                color = if (listenerEnabled) EmeraldBright else Rose
                            )
                        }
                    }

                    if (state.lastInterceptInfo.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(color = BgDeep, shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Hairline), modifier = Modifier.fillMaxWidth()) {
                            Text("Последний перехват: ${state.lastInterceptInfo}", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { openNotificationAccessSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald)
                    ) {
                        Text("Открыть настройки доступа", color = Color(0xFF042F2E), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            onRefreshStatus()
                            batteryIgnored = isBatteryOptimizationIgnored(context)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Hairline)
                    ) {
                        Text("Проверить статус", color = TextPrimary, maxLines = 1)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            requestIgnoreBatteryOptimization(context)
                            batteryIgnored = isBatteryOptimizationIgnored(context)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, if (batteryIgnored) Emerald.copy(alpha = 0.45f) else Amber.copy(alpha = 0.55f))
                    ) {
                        Text(
                            if (batteryIgnored) "Батарея: без ограничений ✓" else "Не усыплять в фоне (Samsung)",
                            color = if (batteryIgnored) EmeraldBright else Amber,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 2. Custom Aisle Ordering (#5)
        item {
            Surface(color = SurfaceCard, border = BorderStroke(1.dp, Hairline), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Порядок отделов в магазине", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    Text("Выставь порядок рядов, как ходишь по супермаркету", fontSize = 12.sp, color = TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    state.aisleOrder.forEachIndexed { idx, aisle ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgDeep)
                                .border(1.dp, Hairline, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("${idx + 1}. ${aisle.emoji} ${aisle.title}", fontSize = 13.sp, color = TextPrimary)
                            Row {
                                IconButton(
                                    enabled = idx > 0,
                                    onClick = { ShopRepository.moveAisle(context, aisle, up = true) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Вверх", tint = if (idx > 0) Sky else TextDim)
                                }
                                IconButton(
                                    enabled = idx < state.aisleOrder.lastIndex,
                                    onClick = { ShopRepository.moveAisle(context, aisle, up = false) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Вниз", tint = if (idx < state.aisleOrder.lastIndex) Sky else TextDim)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Trusted contacts
        item {
            Surface(color = SurfaceCard, border = BorderStroke(1.dp, Hairline), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Доверенные контакты", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text("Имя как в WhatsApp (регистр и эмодзи не важны)", fontSize = 12.sp, color = TextSecondary)
                    Spacer(Modifier.height(12.dp))

                    state.contacts.forEach { contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(BgDeep)
                                .border(1.dp, Hairline, RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(modifier = Modifier.size(28.dp).clip(CircleShape).background(EmeraldDim), contentAlignment = Alignment.Center) {
                                    Text(contact.firstOrNull()?.uppercase() ?: "?", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = EmeraldBright)
                                }
                                Text(contact, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            }
                            if (state.contacts.size > 1) {
                                IconButton(onClick = { ShopRepository.removeContact(context, contact) }, modifier = Modifier.size(28.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "Удалить", tint = Rose, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newContact,
                            onValueChange = { newContact = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Имя контакта...", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = BgDeep,
                                unfocusedContainerColor = BgDeep,
                                focusedBorderColor = Emerald,
                                unfocusedBorderColor = Hairline
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(Emerald).clickable {
                                if (newContact.isNotBlank()) {
                                    ShopRepository.addContact(context, newContact)
                                    newContact = ""
                                }
                            },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Добавить", tint = Color(0xFF042F2E))
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Ловить также в группах WhatsApp", fontSize = 13.sp, color = TextPrimary, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Switch(checked = state.allowGroups, onCheckedChange = { ShopRepository.setAllowGroups(context, it) })
                    }
                }
            }
        }

        // 4. Parser tester
        item {
            Surface(color = SurfaceCard, border = BorderStroke(1.dp, Hairline), shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Тест разбора сообщения", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = testMessage,
                        onValueChange = { testMessage = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = BgDeep,
                            unfocusedContainerColor = BgDeep,
                            focusedBorderColor = Sky,
                            unfocusedBorderColor = Hairline
                        )
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { testPreview = ShoppingParser.parseItems(testMessage, requireHeuristic = true) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Sky)
                        ) {
                            Text("Проверить", color = Color(0xFF082F49), fontWeight = FontWeight.Bold)
                        }
                        if (testPreview.isNotEmpty()) {
                            OutlinedButton(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Emerald.copy(alpha = 0.5f)),
                                onClick = {
                                    ShopRepository.addItems(context, testPreview, source = state.contacts.firstOrNull() ?: "зайка", markAsNew = true)
                                    Toast.makeText(context, "Отправлено в список", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("В список", color = EmeraldBright)
                            }
                        }
                    }
                    if (testPreview.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        testPreview.forEach { p ->
                            val a = ShoppingParser.detectAisle(p)
                            Text("${a.emoji}  $p", fontSize = 13.sp, color = EmeraldBright, modifier = Modifier.padding(vertical = 2.dp))
                        }
                    }
                }
            }
        }

        // 5. Clear list
        item {
            OutlinedButton(
                onClick = {
                    ShopRepository.clearAllItems(context)
                    Toast.makeText(context, "Список очищен", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, Rose.copy(alpha = 0.45f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Rose)
            ) {
                Text("Очистить текущий список", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

package com.maximus.shop

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.maximus.shop.data.ShopRepository
import com.maximus.shop.model.Aisle
import com.maximus.shop.model.HistoryTrip
import com.maximus.shop.model.ShopItem
import com.maximus.shop.model.ShopState
import com.maximus.shop.parser.ShoppingParser
import com.maximus.shop.service.WhatsAppListenerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BgDark = Color(0xFF0B1120)
private val CardDark = Color(0xFF151F32)
private val CardChecked = Color(0xFF101827)
private val AccentGreen = Color(0xFF10B981)
private val AccentAmber = Color(0xFFF59E0B)
private val AccentBlue = Color(0xFF38BDF8)
private val DangerRed = Color(0xFFEF4444)
private val TextMain = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFF94A3B8)

class MainActivity : ComponentActivity() {

    private val requestNotifPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* handled passively */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShopRepository.init(this)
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
        primary = AccentGreen,
        secondary = AccentBlue,
        background = BgDark,
        surface = CardDark,
        onPrimary = Color.Black,
        onBackground = TextMain,
        onSurface = TextMain
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

private fun isNotificationAccessEnabled(context: Context): Boolean {
    val cn = ComponentName(context, WhatsAppListenerService::class.java).flattenToString()
    val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
    return !flat.isNullOrBlank() && flat.contains(cn)
}

private fun openNotificationAccessSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(intent)
}

private fun sendMissingToWhatsApp(context: Context, missingItems: List<ShopItem>) {
    val text = "Нет в наличии, уточни пожалуйста:\n" + missingItems.joinToString("\n") { "• ${it.name}" }
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        setPackage("com.whatsapp")
    }
    try {
        context.startActivity(sendIntent)
    } catch (_: Exception) {
        val fallback = Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            },
            "Отправить список отсутствующих"
        )
        context.startActivity(fallback)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaximusShopApp(state: ShopState) {
    val context = LocalContext.current
    var currentTab by remember { mutableIntStateOf(0) }
    var listenerEnabled by remember { mutableStateOf(isNotificationAccessEnabled(context)) }

    // Refresh listener status when switching tabs
    LaunchedEffect(currentTab) {
        listenerEnabled = isNotificationAccessEnabled(context)
    }

    Scaffold(
        containerColor = BgDark,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BgDark),
                title = {
                    Column {
                        Text(
                            text = "MAXIMUS SHOP",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp,
                            color = TextMain
                        )
                        val activeCount = state.items.count { !it.isChecked }
                        val doneCount = state.items.count { it.isChecked }
                        Text(
                            text = if (state.items.isEmpty()) "Список пуст" else "Осталось: $activeCount • В корзине: $doneCount",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                },
                actions = {
                    // Notification access pill
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (listenerEnabled) AccentGreen.copy(alpha = 0.18f) else DangerRed.copy(alpha = 0.2f),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                openNotificationAccessSettings(context)
                                listenerEnabled = isNotificationAccessEnabled(context)
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (listenerEnabled) AccentGreen else DangerRed)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (listenerEnabled) "WA ON" else "WA OFF",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (listenerEnabled) AccentGreen else DangerRed
                            )
                        }
                    }

                    // Keep screen on toggle
                    IconButton(onClick = { ShopRepository.setKeepScreenOn(context, !state.keepScreenOn) }) {
                        Icon(
                            imageVector = if (state.keepScreenOn) Icons.Default.WbSunny else Icons.Default.Bedtime,
                            contentDescription = "Экран",
                            tint = if (state.keepScreenOn) AccentAmber else TextMuted
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = CardDark) {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.ShoppingCart, contentDescription = null) },
                    label = { Text("Список") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = { Text("История") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    label = { Text("Настройки") }
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when (currentTab) {
                0 -> ShoppingListTab(
                    state = state,
                    listenerEnabled = listenerEnabled,
                    onOpenListenerSettings = { openNotificationAccessSettings(context) }
                )
                1 -> HistoryTab(state = state)
                2 -> SettingsTab(
                    state = state,
                    listenerEnabled = listenerEnabled,
                    onRefreshStatus = { listenerEnabled = isNotificationAccessEnabled(context) }
                )
            }
        }
    }
}

@Composable
private fun ShoppingListTab(
    state: ShopState,
    listenerEnabled: Boolean,
    onOpenListenerSettings: () -> Unit
) {
    val context = LocalContext.current
    var inputText by remember { mutableStateOf("") }

    val unchecked = remember(state.items) { state.items.filter { !it.isChecked } }
    val checked = remember(state.items) { state.items.filter { it.isChecked } }
    val missing = remember(unchecked) { unchecked.filter { it.isMissing } }

    fun submitInput() {
        val parsed = ShoppingParser.parseItems(inputText, requireHeuristic = false)
        if (parsed.isNotEmpty()) {
            ShopRepository.addItems(context, parsed, source = "Вручную", markAsNew = false)
            inputText = ""
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!listenerEnabled) {
            Surface(
                color = AccentAmber.copy(alpha = 0.16f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp)
                    .clickable { onOpenListenerSettings() }
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = AccentAmber)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Включи перехват WhatsApp",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = TextMain
                        )
                        Text(
                            "Нажми, чтобы разрешить доступ к уведомлениям для MAXIMUS SHOP",
                            fontSize = 12.sp,
                            color = TextMuted
                        )
                    }
                    Icon(Icons.Default.ChevronRight, contentDescription = null, tint = AccentAmber)
                }
            }
        }

        // Quick-add input
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Добавить товар...", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitInput() })
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = { submitInput() },
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = AccentGreen)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Добавить", tint = Color.Black)
            }
        }

        // Mode bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = state.groupByAisle,
                onClick = { ShopRepository.setGroupByAisle(context, !state.groupByAisle) },
                label = { Text(if (state.groupByAisle) "По отделам" else "Списком", fontSize = 12.sp) },
                leadingIcon = {
                    Icon(
                        imageVector = if (state.groupByAisle) Icons.Default.Category else Icons.Default.List,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (missing.isNotEmpty()) {
                    AssistChip(
                        onClick = { sendMissingToWhatsApp(context, missing) },
                        label = { Text("Уточнить (${missing.size})", fontSize = 12.sp, color = AccentAmber) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Send,
                                contentDescription = null,
                                tint = AccentAmber,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    )
                }
                if (state.items.any { it.isNew }) {
                    TextButton(onClick = { ShopRepository.clearNewBadges(context) }) {
                        Text("Сбросить «Новое»", fontSize = 12.sp, color = AccentBlue)
                    }
                }
            }
        }

        if (state.items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.ShoppingBasket,
                        contentDescription = null,
                        tint = TextMuted.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Жду сообщение от ${state.contacts.firstOrNull() ?: "контакта"}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = TextMain
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Когда придёт список в WhatsApp — он сам появится здесь с крупными галочками. Или вставь текст сверху / через «Поделиться».",
                        fontSize = 13.sp,
                        color = TextMuted
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (state.groupByAisle) {
                    val grouped = unchecked.groupBy { it.aisle }
                    Aisle.entries.forEach { aisle ->
                        val aisleItems = grouped[aisle].orEmpty()
                        if (aisleItems.isNotEmpty()) {
                            item(key = "hdr_${aisle.name}") {
                                Text(
                                    text = "${aisle.emoji} ${aisle.title} (${aisleItems.size})",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentBlue,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                                )
                            }
                            items(aisleItems, key = { it.id }) { item ->
                                ShoppingRow(item = item)
                            }
                        }
                    }
                } else {
                    items(unchecked, key = { it.id }) { item ->
                        ShoppingRow(item = item)
                    }
                }

                if (checked.isNotEmpty()) {
                    item(key = "checked_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "✅ В корзине (${checked.size})",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentGreen
                            )
                            Button(
                                onClick = {
                                    ShopRepository.finishShopping(context)
                                    Toast.makeText(context, "Сохранено в историю", Toast.LENGTH_SHORT).show()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Завершить покупки", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            }
                        }
                    }
                    items(checked, key = { it.id }) { item ->
                        ShoppingRow(item = item)
                    }
                }

                item(key = "bottom_spacer") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun ShoppingRow(item: ShopItem) {
    val context = LocalContext.current
    val bg = when {
        item.isChecked -> CardChecked
        item.isMissing -> AccentAmber.copy(alpha = 0.14f)
        else -> CardDark
    }
    val borderColor = when {
        item.isMissing -> AccentAmber
        item.isNew && !item.isChecked -> AccentGreen.copy(alpha = 0.7f)
        else -> Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable { ShopRepository.toggleChecked(context, item.id) }
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Large one-handed checkbox
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (item.isChecked) AccentGreen else Color.Transparent)
                .border(
                    width = 2.dp,
                    color = if (item.isChecked) AccentGreen else TextMuted,
                    shape = RoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            if (item.isChecked) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.Black, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.name,
                    fontSize = 17.sp,
                    fontWeight = if (item.isChecked) FontWeight.Normal else FontWeight.SemiBold,
                    color = if (item.isChecked) TextMuted else TextMain,
                    textDecoration = if (item.isChecked) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (item.isNew && !item.isChecked) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = AccentGreen,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "НОВОЕ",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.Black,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (item.isMissing) {
                Text("Нет в наличии / уточнить", fontSize = 11.sp, color = AccentAmber)
            } else if (item.source != "Вручную") {
                Text("от: ${item.source}", fontSize = 11.sp, color = TextMuted)
            }
        }

        if (!item.isChecked) {
            IconButton(
                onClick = { ShopRepository.toggleMissing(context, item.id) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.HelpOutline,
                    contentDescription = "Нет в наличии",
                    tint = if (item.isMissing) AccentAmber else TextMuted.copy(alpha = 0.7f)
                )
            }
        }

        IconButton(
            onClick = { ShopRepository.removeItem(context, item.id) },
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Удалить",
                tint = TextMuted.copy(alpha = 0.55f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun HistoryTab(state: ShopState) {
    val context = LocalContext.current
    val fmt = remember { SimpleDateFormat("dd.MM.yyyy • HH:mm", Locale.getDefault()) }

    if (state.history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("История покупок пока пуста", color = TextMuted, fontSize = 15.sp)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(state.history, key = { it.id }) { trip: HistoryTrip ->
            Surface(
                color = CardDark,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${fmt.format(Date(trip.completedAt))} (${trip.items.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = AccentBlue
                        )
                        IconButton(
                            onClick = { ShopRepository.deleteHistoryTrip(context, trip.id) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = TextMuted)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    trip.items.forEach { itemName ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ShopRepository.addItems(context, listOf(itemName), "Из истории", markAsNew = false)
                                    Toast.makeText(context, "Возвращено: $itemName", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("• $itemName", fontSize = 15.sp, color = TextMain)
                            Text("+ В список", fontSize = 12.sp, color = AccentGreen, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    state: ShopState,
    listenerEnabled: Boolean,
    onRefreshStatus: () -> Unit
) {
    val context = LocalContext.current
    var newContact by remember { mutableStateOf("") }
    var testMessage by remember { mutableStateOf("Зай, купи пожалуйста молоко, 2 огурца, сыр и хлеб") }
    var testPreview by remember { mutableStateOf<List<String>>(emptyList()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Notification listener status
        item {
            Surface(color = CardDark, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Перехват WhatsApp", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextMain)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (listenerEnabled) "Активен — новые списки ловятся автоматически"
                        else "Выключен — нужно дать доступ к уведомлениям",
                        fontSize = 13.sp,
                        color = if (listenerEnabled) AccentGreen else DangerRed
                    )
                    if (state.lastInterceptInfo.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Последний перехват: ${state.lastInterceptInfo}", fontSize = 12.sp, color = TextMuted)
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { openNotificationAccessSettings(context) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen)
                        ) {
                            Text("Открыть настройки доступа", color = Color.Black, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onRefreshStatus,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Проверить", maxLines = 1)
                        }
                    }
                }
            }
        }

        // 2. Trusted contacts
        item {
            Surface(color = CardDark, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Доверенные контакты (WhatsApp)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextMain)
                    Text(
                        "Укажи имя как в контактах (регистр и эмодзи не важны)",
                        fontSize = 12.sp,
                        color = TextMuted
                    )
                    Spacer(Modifier.height(10.dp))

                    state.contacts.forEach { contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(BgDark)
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(contact, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextMain)
                            if (state.contacts.size > 1) {
                                IconButton(
                                    onClick = { ShopRepository.removeContact(context, contact) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Удалить", tint = DangerRed)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newContact,
                            onValueChange = { newContact = it },
                            modifier = Modifier.weight(1f),
                            placeholder = { Text("Имя контакта...", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        FilledIconButton(
                            onClick = {
                                if (newContact.isNotBlank()) {
                                    ShopRepository.addContact(context, newContact)
                                    newContact = ""
                                }
                            },
                            modifier = Modifier.size(52.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(containerColor = AccentGreen)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Добавить", tint = Color.Black)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Ловить также в группах WhatsApp", fontSize = 13.sp, color = TextMain, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        Switch(
                            checked = state.allowGroups,
                            onCheckedChange = { ShopRepository.setAllowGroups(context, it) }
                        )
                    }
                }
            }
        }

        // 3. Built-in parser tester
        item {
            Surface(color = CardDark, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Тест разбора сообщения", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextMain)
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = testMessage,
                        onValueChange = { testMessage = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                testPreview = ShoppingParser.parseItems(testMessage, requireHeuristic = true)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue)
                        ) {
                            Text("Проверить", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                        if (testPreview.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    ShopRepository.addItems(context, testPreview, source = state.contacts.firstOrNull() ?: "зайка", markAsNew = true)
                                    Toast.makeText(context, "Отправлено в список", Toast.LENGTH_SHORT).show()
                                }
                            ) {
                                Text("В список")
                            }
                        }
                    }
                    if (testPreview.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        testPreview.forEach { p ->
                            val a = ShoppingParser.detectAisle(p)
                            Text("${a.emoji} $p", fontSize = 13.sp, color = AccentGreen)
                        }
                    }
                }
            }
        }

        // 4. Danger zone
        item {
            OutlinedButton(
                onClick = {
                    ShopRepository.clearAllItems(context)
                    Toast.makeText(context, "Список очищен", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = DangerRed)
            ) {
                Text("Очистить текущий список")
            }
        }
    }
}

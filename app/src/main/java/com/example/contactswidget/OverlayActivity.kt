package com.example.contactswidget

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class OverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val initialGroups = ContactsRepository.loadGroups(this)

        setContent {
            MaterialTheme {
                val configuration = LocalConfiguration.current
                val density = LocalDensity.current
                val view = LocalView.current

                val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
                val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

                val isAlignedRight = remember { AppPrefs.isAlignedRight(this@OverlayActivity) }
                var groups by remember { mutableStateOf(initialGroups) }

                SideEffect {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val exclusionWidth = with(density) { 90.dp.roundToPx() }
                        val rect = if (isAlignedRight) {
                            Rect(screenWidthPx.toInt() - exclusionWidth, 0, screenWidthPx.toInt(), screenHeightPx.toInt())
                        } else {
                            Rect(0, 0, exclusionWidth, screenHeightPx.toInt())
                        }
                        view.systemGestureExclusionRects = listOf(rect)
                    }
                }

                OverlayScreen(
                    groups = groups,
                    isAlignedRight = isAlignedRight,
                    screenHeightPx = screenHeightPx,
                    onDismiss = { finishWithoutAnimation() },
                    onOpenSettings = {
                        startActivity(Intent(this@OverlayActivity, MainActivity::class.java))
                        finishWithoutAnimation()
                    },
                    onSelectPhone = { groupId, contactId, phoneIndex ->
                        ContactsRepository.updateActivePhone(this@OverlayActivity, groupId, contactId, phoneIndex)
                        groups = ContactsRepository.loadGroups(this@OverlayActivity)
                    },
                    onCallClick = { groupId, contact ->
                        ContactsRepository.updateActivePhone(
                            this@OverlayActivity,
                            groupId,
                            contact.id,
                            contact.selectedPhoneIndex
                        )
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.activePhone}"))
                        startActivity(dialIntent)
                        finishWithoutAnimation()
                    },
                    onMessengerClick = { groupId, contact, channel ->
                        ContactsRepository.updateActivePhone(
                            this@OverlayActivity,
                            groupId,
                            contact.id,
                            contact.selectedPhoneIndex
                        )
                        openMessenger(this@OverlayActivity, contact, channel)
                        finishWithoutAnimation()
                    }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        finishWithoutAnimation()
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun openMessenger(context: Context, contact: ContactItem, channel: MessengerChannel) {
        val rawDigits = contact.activePhone.filter { it.isDigit() }
        val cleanPhone = if (rawDigits.length == 11 && rawDigits.startsWith("8")) {
            "7" + rawDigits.substring(1)
        } else {
            rawDigits
        }

        val tgUri = Uri.Builder()
            .scheme("https")
            .authority("t.me")
            .appendPath("+$cleanPhone")
            .build()

        val intent = when (channel) {
            MessengerChannel.TELEGRAM -> {
                Intent(Intent.ACTION_VIEW, tgUri).apply {
                    setPackage("org.telegram.messenger")
                }
            }
            MessengerChannel.MAX -> {
                packageManager.getLaunchIntentForPackage("ru.oneme.app")
                    ?: Intent(Intent.ACTION_VIEW, Uri.Builder().scheme("https").authority("max.ru").build())
            }
            MessengerChannel.RUSAL_PULSE -> {
                val pulsePkg = packageManager.getInstalledPackages(0)
                    .firstOrNull {
                        it.packageName.contains("rusal", ignoreCase = true) ||
                            it.packageName.contains("pulse", ignoreCase = true)
                    }?.packageName
                if (pulsePkg != null) packageManager.getLaunchIntentForPackage(pulsePkg) else null
            }
        }

        try {
            if (intent != null) {
                startActivity(intent)
            } else {
                Toast.makeText(context, "${channel.label} не установлен", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            if (channel == MessengerChannel.TELEGRAM) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, tgUri))
                } catch (_: Exception) {
                    Toast.makeText(context, "Не удалось открыть ${channel.label}", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "Не удалось открыть ${channel.label}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
private fun triggerTickVibration(context: Context, isStrong: Boolean = false) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (vibrator?.hasVibrator() == true) {
            val duration = if (isStrong) 30L else 16L
            val amplitude = if (isStrong) 220 else 130
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(duration)
            }
        }
    } catch (_: Exception) {
    }
}

@Composable
fun OverlayScreen(
    groups: List<ContactGroup>,
    isAlignedRight: Boolean,
    screenHeightPx: Float,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectPhone: (groupId: String, contactId: String, phoneIndex: Int) -> Unit,
    onCallClick: (groupId: String, ContactItem) -> Unit,
    onMessengerClick: (groupId: String, ContactItem, MessengerChannel) -> Unit
) {
    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val density = LocalDensity.current

    val gearHeightDp = 310.dp
    val stepPx = with(density) { 24.dp.toPx() } // Было 46.dp — теперь переключает в 2 раза быстрее
    val pullThresholdPx = with(density) { 48.dp.toPx() }

    // Восстанавливаем последнюю выбранную группу при открытии
    var activeGroupIndex by remember(groups) {
        val savedId = AppPrefs.getLastGroupId(context)
        val foundIdx = groups.indexOfFirst { it.id == savedId }
        mutableIntStateOf(if (foundIdx >= 0) foundIdx else 0)
    }

    var openedGroupId by remember { mutableStateOf<String?>(null) }
    var wheelAngleDeg by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }
    var dragAccumX by remember { mutableFloatStateOf(0f) }
    var isPulledOut by remember { mutableStateOf(false) }

    val openedGroup = remember(groups, openedGroupId) {
        groups.find { it.id == openedGroupId }
    }

    val scrimColor = if (openedGroup != null) Color.Black.copy(alpha = 0.45f) else Color.Transparent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        if (openedGroup == null) {
            // Правый или левый блок: шестерёнка настроек + анимированное зубчатое колесо
            Column(
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF2B2D30),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(40.dp)
                        .clickable(onClick = onOpenSettings)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Настройки",
                            tint = Color(0xFFE0E2E6),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Зона захвата пальца и отрисовки вращающейся шестерёнки
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(gearHeightDp)
                        .pointerInput(groups, isAlignedRight) {
                            detectDragGestures(
                                onDragStart = {
                                    dragAccumY = 0f
                                    dragAccumX = 0f
                                    isPulledOut = false
                                    triggerTickVibration(context, isStrong = false)
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragAccumY += dragAmount.y
                                    dragAccumX += dragAmount.x

                                    // Вращаем шестерёнку пропорционально движению пальца
                                    val rotationSign = if (isAlignedRight) -1f else 1f
                                    wheelAngleDeg += (dragAmount.y / stepPx) * 22f * rotationSign

                                    // Круговая карусель групп
                                    while (dragAccumY >= stepPx) {
                                        dragAccumY -= stepPx
                                        activeGroupIndex = (activeGroupIndex + 1) % groups.size
                                        AppPrefs.setLastGroupId(context, groups[activeGroupIndex].id)
                                        triggerTickVibration(context, isStrong = false)
                                    }
                                    while (dragAccumY <= -stepPx) {
                                        dragAccumY += stepPx
                                        activeGroupIndex = (activeGroupIndex - 1 + groups.size) % groups.size
                                        AppPrefs.setLastGroupId(context, groups[activeGroupIndex].id)
                                        triggerTickVibration(context, isStrong = false)
                                    }

                                    // Проверка горизонтального вытягивания вбок (к центру экрана)
                                    val inwardPull = if (isAlignedRight) -dragAccumX else dragAccumX
                                    val nowPulled = inwardPull >= pullThresholdPx
                                    if (nowPulled != isPulledOut) {
                                        isPulledOut = nowPulled
                                        triggerTickVibration(context, isStrong = nowPulled)
                                    }
                                },
                                onDragEnd = {
                                    if (isPulledOut) {
                                        val selected = groups[activeGroupIndex]
                                        AppPrefs.setLastGroupId(context, selected.id)
                                        openedGroupId = selected.id
                                    }
                                    isPulledOut = false
                                    dragAccumX = 0f
                                    dragAccumY = 0f
                                },
                                onDragCancel = {
                                    isPulledOut = false
                                    dragAccumX = 0f
                                    dragAccumY = 0f
                                }
                            )
                        }
                ) {
                    AnimatedGearWheel(
                        angleDegrees = wheelAngleDeg,
                        isAlignedRight = isAlignedRight,
                        isPulledOut = isPulledOut,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Плавающий блок: название текущей группы + мини-превью контактов (всегда виден при открытии)
            val activeGroup = groups[activeGroupIndex]
            val previewContacts = activeGroup.contacts.take(4)
            val extraCount = activeGroup.contacts.size - previewContacts.size

            Column(
                horizontalAlignment = if (isAlignedRight) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .offset {
                        val baseOffsetPx = with(density) { 78.dp.roundToPx() }
                        val extraPullPx = if (isPulledOut) with(density) { 14.dp.roundToPx() } else 0
                        val totalX = baseOffsetPx + extraPullPx
                        IntOffset(if (isAlignedRight) -totalX else totalX, 0)
                    }
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isPulledOut) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                    shadowElevation = 8.dp,
                    modifier = Modifier.clickable {
                        AppPrefs.setLastGroupId(context, activeGroup.id)
                        openedGroupId = activeGroup.id
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        if (isAlignedRight) {
                            Icon(
                                imageVector = Icons.Default.ArrowBack,
                                contentDescription = null,
                                tint = if (isPulledOut) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = activeGroup.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isPulledOut) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (!isAlignedRight) {
                            Icon(
                                imageVector = Icons.Default.ArrowForward,
                                contentDescription = null,
                                tint = if (isPulledOut) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                previewContacts.forEach { contact ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f),
                        shadowElevation = 4.dp,
                        modifier = Modifier.clickable {
                            AppPrefs.setLastGroupId(context, activeGroup.id)
                            openedGroupId = activeGroup.id
                        }
                    ) {
                        Text(
                            text = contact.name,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (extraCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                        shadowElevation = 2.dp
                    ) {
                        Text(
                            text = "+ ещё $extraCount",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            FullWidthGroupWindow(
                group = openedGroup,
                isAlignedRight = isAlignedRight,
                onSelectPhone = { contactId, phoneIndex ->
                    onSelectPhone(openedGroup.id, contactId, phoneIndex)
                },
                onCallClick = { contact -> onCallClick(openedGroup.id, contact) },
                onMessengerClick = { contact, channel -> onMessengerClick(openedGroup.id, contact, channel) },
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
@Composable
@Composable
fun AnimatedGearWheel(
    angleDegrees: Float,
    isAlignedRight: Boolean,
    isPulledOut: Boolean,
    modifier: Modifier = Modifier
) {
    // Яркий светло-серебристый корпус, который отлично виден на тёмных обоях
    val gearBodyColor = if (isPulledOut) MaterialTheme.colorScheme.primary else Color(0xFFD8DEE9)
    val toothOutlineColor = if (isPulledOut) Color.White else Color(0xFF1E2229)
    val innerRingColor = if (isPulledOut) Color.White else Color(0xFF4C566A)

    Canvas(modifier = modifier) {
        val radius = size.height * 0.72f
        val toothHeight = 14.dp.toPx()
        val teethCount = 24

        val centerX = if (isAlignedRight) {
            size.width + radius - 42.dp.toPx()
        } else {
            -radius + 42.dp.toPx()
        }
        val centerY = size.height / 2f

        rotate(degrees = angleDegrees, pivot = Offset(centerX, centerY)) {
            val gearPath = Path()
            val stepRad = (2.0 * PI / teethCount).toFloat()

            for (i in 0 until teethCount) {
                val baseAngle = i * stepRad
                val a1 = baseAngle
                val a2 = baseAngle + stepRad * 0.22f
                val a3 = baseAngle + stepRad * 0.34f
                val a4 = baseAngle + stepRad * 0.66f
                val a5 = baseAngle + stepRad * 0.78f

                val rInner = radius - toothHeight
                val rOuter = radius

                val p1 = Offset(centerX + rInner * cos(a1), centerY + rInner * sin(a1))
                val p2 = Offset(centerX + rInner * cos(a2), centerY + rInner * sin(a2))
                val p3 = Offset(centerX + rOuter * cos(a3), centerY + rOuter * sin(a3))
                val p4 = Offset(centerX + rOuter * cos(a4), centerY + rOuter * sin(a4))
                val p5 = Offset(centerX + rInner * cos(a5), centerY + rInner * sin(a5))

                if (i == 0) gearPath.moveTo(p1.x, p1.y) else gearPath.lineTo(p1.x, p1.y)
                gearPath.lineTo(p2.x, p2.y)
                gearPath.lineTo(p3.x, p3.y)
                gearPath.lineTo(p4.x, p4.y)
                gearPath.lineTo(p5.x, p5.y)
            }
            gearPath.close()

            // Основное яркое тело шестерёнки
            drawPath(path = gearPath, color = gearBodyColor)
            // Тёмный контур вокруг зубцов, чтобы не сливалась даже со светлыми обоями
            drawPath(
                path = gearPath,
                color = toothOutlineColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            )

            // Внутреннее кольцо механизма
            drawCircle(
                color = innerRingColor,
                radius = radius - toothHeight - 16.dp.toPx(),
                center = Offset(centerX, centerY)
            )
            drawCircle(
                color = gearBodyColor,
                radius = radius - toothHeight - 24.dp.toPx(),
                center = Offset(centerX, centerY)
            )
        }
    }
}

@Composable
fun FullWidthGroupWindow(
    group: ContactGroup,
    isAlignedRight: Boolean,
    onSelectPhone: (contactId: String, phoneIndex: Int) -> Unit,
    onCallClick: (ContactItem) -> Unit,
    onMessengerClick: (ContactItem, MessengerChannel) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .pointerInput(Unit) {},
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = if (isAlignedRight) Alignment.End else Alignment.Start
        ) {
            Text(
                text = group.title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 12.dp, start = 8.dp, end = 8.dp)
            )

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(group.contacts, key = { it.id }) { contact ->
                    ContactRow(
                        contact = contact,
                        isAlignedRight = isAlignedRight,
                        onSelectPhone = { phoneIndex -> onSelectPhone(contact.id, phoneIndex) },
                        onCallClick = { onCallClick(contact) },
                        onMessengerClick = { channel -> onMessengerClick(contact, channel) }
                    )
                }
            }
        }
    }
}
@Composable
fun ContactRow(
    contact: ContactItem,
    isAlignedRight: Boolean,
    onSelectPhone: (Int) -> Unit,
    onCallClick: () -> Unit,
    onMessengerClick: (MessengerChannel) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!isAlignedRight) {
            CallButton(onCallClick)
            MessengersRow(contact, onMessengerClick)
            ContactInfoWithPhoneDropdown(
                contact = contact,
                alignment = Alignment.Start,
                onSelectPhone = onSelectPhone,
                modifier = Modifier.weight(1f)
            )
        } else {
            ContactInfoWithPhoneDropdown(
                contact = contact,
                alignment = Alignment.End,
                onSelectPhone = onSelectPhone,
                modifier = Modifier.weight(1f)
            )
            MessengersRow(contact, onMessengerClick)
            CallButton(onCallClick)
        }
    }
}

@Composable
private fun CallButton(onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Icon(
            imageVector = Icons.Default.Call,
            contentDescription = "Позвонить",
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun MessengersRow(
    contact: ContactItem,
    onMessengerClick: (MessengerChannel) -> Unit
) {
    if (contact.channels.isEmpty()) return

    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        contact.channels.forEach { channel ->
            val badgeColor = when (channel) {
                MessengerChannel.TELEGRAM -> Color(0xFF24A1DE)
                MessengerChannel.MAX -> Color(0xFF6C47FF)
                MessengerChannel.RUSAL_PULSE -> Color(0xFFE65100)
            }
            Surface(
                shape = CircleShape,
                color = badgeColor,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onMessengerClick(channel) }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = channel.shortCode,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactInfoWithPhoneDropdown(
    contact: ContactItem,
    alignment: Alignment.Horizontal,
    onSelectPhone: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val hasMultiplePhones = contact.phones.size > 1

    Column(modifier = modifier, horizontalAlignment = alignment) {
        Text(
            text = contact.name,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .then(
                        if (hasMultiplePhones) {
                            Modifier.clickable { expanded = true }
                        } else Modifier
                    )
                    .padding(vertical = 2.dp, horizontal = 2.dp)
            ) {
                Text(
                    text = contact.activePhone,
                    fontSize = 13.sp,
                    color = if (hasMultiplePhones) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (hasMultiplePhones) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
                if (hasMultiplePhones) {
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        contentDescription = "Выбрать номер",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (hasMultiplePhones) {
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    contact.phones.forEachIndexed { index, phone ->
                        val isCurrent = index == contact.selectedPhoneIndex
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = phone,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                onSelectPhone(index)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

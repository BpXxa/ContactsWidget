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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.material3.HorizontalDivider


class OverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val initialGroups = ContactsRepository.getGroups(this)

        setContent {
            val isDark = isSystemInDarkTheme()
            val colorScheme = if (isDark) {
                darkColorScheme(
                    surface = Color(0xFF121212),
                    onSurface = Color.White,
                    primaryContainer = Color(0xFF1E1E1E),
                    onPrimaryContainer = Color.White,
                    secondaryContainer = Color(0xFF181818),
                    onSecondaryContainer = Color.White,
                    surfaceVariant = Color(0xFF242424),
                    onSurfaceVariant = Color(0xFFE0E0E0)
                )
            } else {
                lightColorScheme()
            }

            MaterialTheme(colorScheme = colorScheme) {
                val configuration = LocalConfiguration.current
                val density = LocalDensity.current
                val view = LocalView.current

                val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
                val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

                val isAlignedRight = remember { AppPrefs.isAlignedRight(this@OverlayActivity) }

                SideEffect {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val exclusionWidth = with(density) { 105.dp.roundToPx() }
                        val rect = if (isAlignedRight) {
                            Rect(screenWidthPx.toInt() - exclusionWidth, 0, screenWidthPx.toInt(), screenHeightPx.toInt())
                        } else {
                            Rect(0, 0, exclusionWidth, screenHeightPx.toInt())
                        }
                        view.systemGestureExclusionRects = listOf(rect)
                    }
                }

                OverlayScreen(
                    groups = initialGroups,
                    isAlignedRight = isAlignedRight,
                    onDismiss = { finishWithoutAnimation() },
                    onOpenSettings = {
                        startActivity(Intent(this@OverlayActivity, MainActivity::class.java))
                        finishWithoutAnimation()
                    },
                    onCallPhone = { groupId, contact, phoneIndex ->
                        ContactsRepository.updateActivePhoneInMemory(groupId, contact.id, phoneIndex)
                        val rawPhone = contact.phones.getOrElse(phoneIndex) { contact.phones.firstOrNull() }?.number.orEmpty()
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$rawPhone"))
                        startActivity(dialIntent)
                        finishWithoutAnimation()
                    },
                    onSharePhone = { groupId, contact, phoneIndex ->
                        ContactsRepository.updateActivePhoneInMemory(groupId, contact.id, phoneIndex)
                        openEmptyMessageChooser(this@OverlayActivity, contact.name)
                        finishWithoutAnimation()
                    }
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        ContactsRepository.flushToDisk(this)
        AppPrefs.flushToDisk(this)
        if (!isChangingConfigurations) {
            finishWithoutAnimation()
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun openEmptyMessageChooser(context: Context, contactName: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "")
        }
        val chooser = Intent.createChooser(sendIntent, "Написать: $contactName")

        try {
            startActivity(chooser)
        } catch (_: Exception) {
            Toast.makeText(context, "Не удалось открыть меню выбора", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun getVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}

private fun triggerTickVibration(vibrator: Vibrator?, isStrong: Boolean = false) {
    try {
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

// === ЧАСТЬ 2: Вставить в OverlayActivity.kt после triggerTickVibration ===

@Composable
fun OverlayScreen(
    groups: List<ContactGroup>,
    isAlignedRight: Boolean,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onCallPhone: (groupId: String, contact: ContactItem, phoneIndex: Int) -> Unit,
    onSharePhone: (groupId: String, contact: ContactItem, phoneIndex: Int) -> Unit
) {
    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val vibrator = remember(context) { getVibrator(context) }

    val gearHeightDp = 372.dp
    val gearWidthDp = 82.dp
    val stepPx = with(density) { 26.dp.toPx() }
    val maxPreviewHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp

    var activeGroupIndex by remember {
        val savedId = AppPrefs.getLastGroupId(context)
        val foundIdx = groups.indexOfFirst { it.id == savedId }
        mutableIntStateOf(if (foundIdx >= 0) foundIdx else 0)
    }
    val safeGroupIndex = activeGroupIndex.coerceIn(0, groups.lastIndex)

    var selectedContactState by remember { mutableStateOf<Pair<String, ContactItem>?>(null) }
    var wheelAngleDeg by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    BackHandler(enabled = selectedContactState != null) {
        selectedContactState = null
    }

    val scrimColor = if (selectedContactState != null) Color.Black.copy(alpha = 0.55f) else Color.Transparent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {
                    if (selectedContactState != null) {
                        selectedContactState = null
                    } else {
                        onDismiss()
                    }
                }
            )
    ) {
        val currentSelection = selectedContactState
        if (currentSelection == null) {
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

                Box(
                    modifier = Modifier
                        .width(gearWidthDp)
                        .height(gearHeightDp)
                        .pointerInput(groups.size, isAlignedRight) {
                            detectVerticalDragGestures(
                                onDragStart = {
                                    dragAccumY = 0f
                                    triggerTickVibration(vibrator, isStrong = false)
                                },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    dragAccumY += dragAmount

                                    val rotationSign = if (isAlignedRight) -1f else 1f
                                    wheelAngleDeg += (dragAmount / stepPx) * 22f * rotationSign

                                    while (dragAccumY >= stepPx) {
                                        dragAccumY -= stepPx
                                        activeGroupIndex = (activeGroupIndex + 1) % groups.size
                                        AppPrefs.setLastGroupId(context, groups[activeGroupIndex].id)
                                        triggerTickVibration(vibrator, isStrong = false)
                                    }
                                    while (dragAccumY <= -stepPx) {
                                        dragAccumY += stepPx
                                        activeGroupIndex = (activeGroupIndex - 1 + groups.size) % groups.size
                                        AppPrefs.setLastGroupId(context, groups[activeGroupIndex].id)
                                        triggerTickVibration(vibrator, isStrong = false)
                                    }
                                },
                                onDragEnd = { dragAccumY = 0f },
                                onDragCancel = { dragAccumY = 0f }
                            )
                        }
                        ) {
                            AnimatedGearWheel(
                                angleProvider = { wheelAngleDeg },
                                isAlignedRight = isAlignedRight,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
            }

            val activeGroup = groups[safeGroupIndex]

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .fillMaxWidth()
                    .padding(
                        start = if (isAlignedRight) 12.dp else 94.dp,
                        end = if (isAlignedRight) 94.dp else 12.dp
                    )
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Шапка с голубым названием группы (в тон значку)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 16.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = activeGroup.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF4FC3F7),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Сплошной список контактов
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxPreviewHeight)
                            .verticalScroll(rememberScrollState())
                    ) {
                        activeGroup.contacts.forEachIndexed { idx, contact ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        AppPrefs.setLastGroupId(context, activeGroup.id)
                                        triggerTickVibration(vibrator, isStrong = true)
                                        selectedContactState = activeGroup.id to contact
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = contact.name,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (idx < activeGroup.contacts.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(0.5.dp)
                                        .background(MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.15f))
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val (groupId, contact) = currentSelection
            SingleContactWindow(
                contact = contact,
                isAlignedRight = isAlignedRight,
                onCloseCard = { selectedContactState = null },
                onCallPhone = { phoneIdx -> onCallPhone(groupId, contact, phoneIdx) },
                onSharePhone = { phoneIdx -> onSharePhone(groupId, contact, phoneIdx) },
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}
// === ЧАСТЬ 3: Вставить в самый конец OverlayActivity.kt ===

@Composable
fun SingleContactWindow(
    contact: ContactItem,
    isAlignedRight: Boolean,
    onCloseCard: () -> Unit,
    onCallPhone: (Int) -> Unit,
    onSharePhone: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.65f).dp

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = contact.name,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 6.dp)
                )

                IconButton(onClick = onCloseCard) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Вернуться к списку",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxListHeight)
                    .verticalScroll(rememberScrollState())
            ) {
                contact.phones.forEachIndexed { index, entry ->
                    PhoneActionRow(
                        entry = entry,
                        isPrimary = index == contact.selectedPhoneIndex,
                        isAlignedRight = isAlignedRight,
                        onCallClick = { onCallPhone(index) },
                        onShareClick = { onSharePhone(index) }
                    )
                }
            }
        }
    }
}

@Composable
private fun PhoneActionRow(
    entry: PhoneEntry,
    isPrimary: Boolean,
    isAlignedRight: Boolean,
    onCallClick: () -> Unit,
    onShareClick: () -> Unit
) {
    val formattedPhone = formatPhoneNumber(entry.number)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!isAlignedRight) {
            CallButton(onCallClick)
            ShareButton(onShareClick)
            PhoneTextBlock(
                formattedPhone = formattedPhone,
                label = entry.label,
                isPrimary = isPrimary,
                modifier = Modifier.weight(1f)
            )
        } else {
            PhoneTextBlock(
                formattedPhone = formattedPhone,
                label = entry.label,
                isPrimary = isPrimary,
                modifier = Modifier.weight(1f)
            )
            ShareButton(onShareClick)
            CallButton(onCallClick)
        }
    }
}

@Composable
private fun PhoneTextBlock(
    formattedPhone: String,
    label: String,
    isPrimary: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.Start) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
        Text(
            text = formattedPhone,
            fontSize = 16.sp,
            fontWeight = if (isPrimary) FontWeight.Bold else FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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
private fun ShareButton(onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(44.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.Send,
            contentDescription = "Поделиться",
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun AnimatedGearWheel(
    angleProvider: () -> Float,
    isAlignedRight: Boolean,
    modifier: Modifier = Modifier
) {
    val gearBodyColor = Color(0xFFD8DEE9)
    val toothOutlineColor = Color(0xFF1E2229)
    val innerRingColor = Color(0xFF4C566A)

    Box(
        modifier = modifier.drawWithCache {
            val radius = size.height * 0.72f
            val toothHeight = 16.dp.toPx()
            val teethCount = 24

            val centerX = if (isAlignedRight) {
                size.width + radius - 54.dp.toPx()
            } else {
                -radius + 54.dp.toPx()
            }
            val centerY = size.height / 2f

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

            val stroke = Stroke(width = 2.dp.toPx())
            val outerRingRadius = radius - toothHeight - 18.dp.toPx()
            val innerHoleRadius = radius - toothHeight - 28.dp.toPx()
            val centerOffset = Offset(centerX, centerY)

            onDrawBehind {
                rotate(degrees = angleProvider(), pivot = centerOffset) {
                    drawPath(path = gearPath, color = gearBodyColor)
                    drawPath(path = gearPath, color = toothOutlineColor, style = stroke)
                    drawCircle(color = innerRingColor, radius = outerRingRadius, center = centerOffset)
                    drawCircle(color = gearBodyColor, radius = innerHoleRadius, center = centerOffset)
                }
            }
        }
    )
}

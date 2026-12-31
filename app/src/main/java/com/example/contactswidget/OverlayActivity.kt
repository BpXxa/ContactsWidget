package com.example.contactswidget

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class OverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val initialGroups = ContactsRepository.getGroups(this)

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
                    groups = groups,
                    isAlignedRight = isAlignedRight,
                    onDismiss = { finishWithoutAnimation() },
                    onOpenSettings = {
                        startActivity(Intent(this@OverlayActivity, MainActivity::class.java))
                        finishWithoutAnimation()
                    },
                    onSelectPhone = { groupId, contactId, phoneIndex ->
                        groups = ContactsRepository.updateActivePhoneInMemory(groupId, contactId, phoneIndex)
                    },
                    onCallClick = { groupId, contact ->
                        ContactsRepository.updateActivePhoneInMemory(groupId, contact.id, contact.selectedPhoneIndex)
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.activePhone}"))
                        startActivity(dialIntent)
                        finishWithoutAnimation()
                    },
                    onMessageClick = { groupId, contact ->
                        ContactsRepository.updateActivePhoneInMemory(groupId, contact.id, contact.selectedPhoneIndex)
                        openMessageChooser(this@OverlayActivity, contact)
                        finishWithoutAnimation()
                    }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (!isChangingConfigurations) {
            finishWithoutAnimation()
        }
    }

    override fun onStop() {
        super.onStop()
        ContactsRepository.flushToDisk(this)
        AppPrefs.flushToDisk(this)
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    private fun openMessageChooser(context: Context, contact: ContactItem) {
        val phone = contact.activePhone
        if (phone.isNotBlank()) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            clipboard?.setPrimaryClip(ClipData.newPlainText("Phone", phone))
            Toast.makeText(context, "Номер $phone скопирован", Toast.LENGTH_SHORT).show()
        }

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, phone)
        }
        val chooser = Intent.createChooser(sendIntent, "Написать: ${contact.name}").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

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
@Composable
fun OverlayScreen(
    groups: List<ContactGroup>,
    isAlignedRight: Boolean,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectPhone: (groupId: String, contactId: String, phoneIndex: Int) -> Unit,
    onCallClick: (groupId: String, ContactItem) -> Unit,
    onMessageClick: (groupId: String, ContactItem) -> Unit
) {
    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val context = LocalContext.current
    val density = LocalDensity.current
    val vibrator = remember(context) { getVibrator(context) }

    // Увеличили шестерёнку на ~20% (было 310.dp и 68.dp)
    val gearHeightDp = 372.dp
    val gearWidthDp = 82.dp
    val stepPx = with(density) { 26.dp.toPx() }

    var activeGroupIndex by remember {
        val savedId = AppPrefs.getLastGroupId(context)
        val foundIdx = groups.indexOfFirst { it.id == savedId }
        mutableIntStateOf(if (foundIdx >= 0) foundIdx else 0)
    }
    val safeGroupIndex = activeGroupIndex.coerceIn(0, groups.lastIndex)

    var openedGroupId by remember { mutableStateOf<String?>(null) }
    var wheelAngleDeg by remember { mutableFloatStateOf(0f) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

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
                        angleDegrees = wheelAngleDeg,
                        isAlignedRight = isAlignedRight,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            val activeGroup = groups[safeGroupIndex]
            val previewContacts = activeGroup.contacts.take(4)
            val extraCount = activeGroup.contacts.size - previewContacts.size

            Column(
                horizontalAlignment = if (isAlignedRight) Alignment.End else Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .offset {
                        val baseOffsetPx = with(density) { 94.dp.roundToPx() }
                        IntOffset(if (isAlignedRight) -baseOffsetPx else baseOffsetPx, 0)
                    }
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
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
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = activeGroup.title,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        if (!isAlignedRight) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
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
                onMessageClick = { contact -> onMessageClick(openedGroup.id, contact) },
                } else {
                    FullWidthGroupWindow(
                        group = openedGroup,
                        isAlignedRight = isAlignedRight,
                        onSelectPhone = { contactId, phoneIndex ->
                            onSelectPhone(openedGroup.id, contactId, phoneIndex)
                        },
                        onCallClick = { contact -> onCallClick(openedGroup.id, contact) },
                        onMessageClick = { contact -> onMessageClick(openedGroup.id, contact) },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
        @Composable
        fun AnimatedGearWheel(
            angleDegrees: Float,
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
                        size.width + radius - 50.dp.toPx()
                    } else {
                        -radius + 50.dp.toPx()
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
                        rotate(degrees = angleDegrees, pivot = centerOffset) {
                            drawPath(path = gearPath, color = gearBodyColor)
                            drawPath(path = gearPath, color = toothOutlineColor, style = stroke)
                            drawCircle(color = innerRingColor, radius = outerRingRadius, center = centerOffset)
                            drawCircle(color = gearBodyColor, radius = innerHoleRadius, center = centerOffset)
                        }
                    }
                }
            )
        }

        @Composable
        fun FullWidthGroupWindow(
            group: ContactGroup,
            isAlignedRight: Boolean,
            onSelectPhone: (contactId: String, phoneIndex: Int) -> Unit,
            onCallClick: (ContactItem) -> Unit,
            onMessageClick: (ContactItem) -> Unit,
            modifier: Modifier = Modifier
        ) {
            val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.72f).dp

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
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxListHeight)
                    ) {
                        items(group.contacts, key = { it.id }) { contact ->
                            ContactRow(
                                contact = contact,
                                isAlignedRight = isAlignedRight,
                                onSelectPhone = { phoneIndex -> onSelectPhone(contact.id, phoneIndex) },
                                onCallClick = { onCallClick(contact) },
                                onMessageClick = { onMessageClick(contact) }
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
            onMessageClick: () -> Unit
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
                    MessageButton(onMessageClick)
                    ContactInfoWithPhoneSwitch(
                        contact = contact,
                        alignment = Alignment.Start,
                        onSelectPhone = onSelectPhone,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    ContactInfoWithPhoneSwitch(
                        contact = contact,
                        alignment = Alignment.End,
                        onSelectPhone = onSelectPhone,
                        modifier = Modifier.weight(1f)
                    )
                    MessageButton(onMessageClick)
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
        private fun MessageButton(onClick: () -> Unit) {
            FilledTonalIconButton(
                onClick = onClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Написать сообщение",
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        @Composable
        private fun ContactInfoWithPhoneSwitch(
            contact: ContactItem,
            alignment: Alignment.Horizontal,
            onSelectPhone: (Int) -> Unit,
            modifier: Modifier = Modifier
        ) {
            val context = LocalContext.current
            val vibrator = remember(context) { getVibrator(context) }
            val hasMultiplePhones = contact.phones.size > 1

            Column(modifier = modifier, horizontalAlignment = alignment) {
                Text(
                    text = contact.name,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (hasMultiplePhones) {
                                Modifier.clickable {
                                    val nextIndex = (contact.selectedPhoneIndex + 1) % contact.phones.size
                                    triggerTickVibration(vibrator, isStrong = false)
                                    onSelectPhone(nextIndex)
                                }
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
                            contentDescription = "Переключить номер",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

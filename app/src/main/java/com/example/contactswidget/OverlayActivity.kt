package com.example.contactswidget

import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

data class ContactItem(val name: String, val phone: String)
data class ContactGroup(val title: String, val contacts: List<ContactItem>)

class OverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Полностью прозрачный фон окна поверх рабочего стола
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val groups = listOf(
            ContactGroup("Семья", listOf(ContactItem("Мама", "+79001112233"), ContactItem("Брат", "+79002223344"))),
            ContactGroup("Работа", listOf(ContactItem("Алексей (Дизайн)", "+79003334455"), ContactItem("Елена HR", "+79004445566"))),
            ContactGroup("Друзья", listOf(ContactItem("Димон", "+79005556677"), ContactItem("Саня", "+79006667788"))),
            ContactGroup("Сервисы", listOf(ContactItem("Доставка", "+79007778899")))
        )

        setContent {
            MaterialTheme {
                val configuration = LocalConfiguration.current
                val density = LocalDensity.current
                val view = LocalView.current

                val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
                val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

                // Читаем выбранную сторону из настроек (справа или слева)
                val isAlignedRight = remember { AppPrefs.isAlignedRight(this@OverlayActivity) }

                // Блокируем системный жест "Назад" вдоль выбранного края экрана
                SideEffect {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        val exclusionWidth = with(density) { 80.dp.roundToPx() }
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
                    onContactClick = { contact ->
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.phone}"))
                        startActivity(dialIntent)
                        finishWithoutAnimation()
                    }
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Если пользователь свернул экран, закрываем прозрачное окно, чтобы не висело невидимкой
        finishWithoutAnimation()
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
@Composable
fun OverlayScreen(
    groups: List<ContactGroup>,
    isAlignedRight: Boolean,
    screenHeightPx: Float,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onContactClick: (ContactItem) -> Unit
) {
    val density = LocalDensity.current
    val stripHeightDp = 300.dp
    val stripHeightPx = with(density) { stripHeightDp.toPx() }
    val minRangePx = with(density) { 40.dp.toPx() }

    val centerY = screenHeightPx / 2f
    val stripTop = centerY - stripHeightPx / 2f
    val stripBottom = centerY + stripHeightPx / 2f

    var isDragging by remember { mutableStateOf(false) }
    var startY by remember { mutableFloatStateOf(centerY) }
    var fingerY by remember { mutableFloatStateOf(centerY) }
    var activeGroupIndex by remember { mutableIntStateOf(0) }
    var openedGroup by remember { mutableStateOf<ContactGroup?>(null) }

    val scrimColor = if (openedGroup != null) Color.Black.copy(alpha = 0.45f) else Color.Transparent

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimColor)
            // Нажатие в любое пустое место экрана мгновенно закрывает окно
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
    ) {
        if (openedGroup == null) {
            // Контейнер полоски у выбранного края экрана (справа или слева)
            Column(
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Кнопка шестерёнки для перехода в настройки (слева/справа)
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF2B2D30),
                    shadowElevation = 6.dp,
                    modifier = Modifier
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

                // Непрозрачная вертикальная полоска для скролла групп
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(stripHeightDp)
                        .clip(CircleShape)
                        .background(Color(0xFF2B2D30))
                        .pointerInput(groups) {
                            detectVerticalDragGestures(
                                onDragStart = { offset ->
                                    isDragging = true
                                    startY = stripTop + offset.y
                                    fingerY = startY
                                },
                                onVerticalDrag = { change, _ ->
                                    change.consume()
                                    fingerY = stripTop + change.position.y
                                    val delta = fingerY - startY

                                    val distanceToEdge = if (delta >= 0f) {
                                        (stripBottom - startY).coerceAtLeast(minRangePx)
                                    } else {
                                        (startY - stripTop).coerceAtLeast(minRangePx)
                                    }

                                    val progress = (abs(delta) / distanceToEdge).coerceIn(0f, 1f)
                                    activeGroupIndex = (progress * groups.lastIndex).roundToInt()
                                },
                                onDragEnd = {
                                    isDragging = false
                                    openedGroup = groups[activeGroupIndex]
                                },
                                onDragCancel = {
                                    isDragging = false
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(vertical = 24.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        groups.forEachIndexed { index, _ ->
                            val isSelected = isDragging && index == activeGroupIndex
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 12.dp else 7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) Color.White
                                        else Color(0xFFE0E2E6).copy(alpha = 0.45f)
                                    )
                            )
                        }
                    }
                }
            }

            // Плавающая плашка с названием группы (появляется при касании и следует за пальцем)
            if (isDragging) {
                val activeGroup = groups[activeGroupIndex]
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .align(if (isAlignedRight) Alignment.TopEnd else Alignment.TopStart)
                        .offset {
                            val xOffset = with(density) { if (isAlignedRight) (-68).dp.roundToPx() else 68.dp.roundToPx() }
                            val yOffset = (fingerY - with(density) { 24.dp.toPx() }).roundToInt().coerceAtLeast(40)
                            IntOffset(xOffset, yOffset)
                        }
                ) {
                    Text(
                        text = activeGroup.title,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        } else {
            // Окно со списком выбранной группы на всю ширину экрана
            FullWidthGroupWindow(
                group = openedGroup!!,
                isAlignedRight = isAlignedRight,
                onContactClick = onContactClick,
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
fun FullWidthGroupWindow(
    group: ContactGroup,
    isAlignedRight: Boolean,
    onContactClick: (ContactItem) -> Unit,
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(group.contacts) { contact ->
                    ContactRow(
                        contact = contact,
                        isAlignedRight = isAlignedRight,
                        onClick = { onContactClick(contact) }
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
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (isAlignedRight) Arrangement.End else Arrangement.Start
    ) {
        if (!isAlignedRight) {
            ContactAvatar()
            Spacer(modifier = Modifier.width(12.dp))
            ContactInfo(contact, Alignment.Start, Modifier.weight(1f))
            Icon(Icons.Default.Call, contentDescription = "Позвонить", tint = MaterialTheme.colorScheme.primary)
        } else {
            Icon(Icons.Default.Call, contentDescription = "Позвонить", tint = MaterialTheme.colorScheme.primary)
            ContactInfo(contact, Alignment.End, Modifier.weight(1f))
            Spacer(modifier = Modifier.width(12.dp))
            ContactAvatar()
        }
    }
}

@Composable
private fun ContactAvatar() {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary
        )
    }
}

@Composable
private fun ContactInfo(
    contact: ContactItem,
    alignment: Alignment.Horizontal,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, horizontalAlignment = alignment) {
        Text(
            text = contact.name,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp
        )
        Text(
            text = contact.phone,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

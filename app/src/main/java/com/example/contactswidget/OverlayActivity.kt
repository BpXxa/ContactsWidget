package com.example.contactswidget

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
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
import androidx.glance.appwidget.updateAll
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.MainScope

data class ContactItem(val name: String, val phone: String)
data class ContactGroup(val title: String, val contacts: List<ContactItem>)

class OverlayActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
      super.onCreate(savedInstanceState)

      // 1. Делаем окно прозрачным
      window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT))
      window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)

      // 2. Прячем настоящий значок на рабочем столе
      WidgetState.isVisible = false
      lifecycleScope.launch {
          ContactsWidget().updateAll(applicationContext)
      }

      val sourceBounds = intent.sourceBounds
      // ... дальше твой код groups и setContent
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

                val isAlignedRight = remember(sourceBounds) {
                    if (sourceBounds != null) {
                        sourceBounds.centerX() > screenWidthPx / 2f
                    } else {
                        true
                    }
                }

                // Центр значка 1x1, из которого разъезжается полоска
                val anchorCenterY = remember(sourceBounds) {
                    sourceBounds?.centerY()?.toFloat() ?: (screenHeightPx / 2f)
                }

                // Блокируем системный жест "Назад" вдоль края экрана, где открылась полоска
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
                    anchorCenterY = anchorCenterY,
                    screenHeightPx = screenHeightPx,
                    onDismiss = { finishWithoutAnimation() },
                    onContactClick = { contact ->
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.phone}"))
                        startActivity(dialIntent)
                        finishWithoutAnimation()
                    }
                )
            }
        }
    }

    private fun finishWithoutAnimation() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
    override fun onDestroy() {
        // Возвращаем настоящий значок на рабочий стол при закрытии окна
        WidgetState.isVisible = true
        MainScope().launch {
            ContactsWidget().updateAll(applicationContext)
        }
        super.onDestroy()
    }
}

@Composable
fun OverlayScreen(
    groups: List<ContactGroup>,
    isAlignedRight: Boolean,
    anchorCenterY: Float,
    screenHeightPx: Float,
    onDismiss: () -> Unit,
    onContactClick: (ContactItem) -> Unit
) {
    val density = LocalDensity.current
    val targetStripHeightDp = 260.dp
    val targetStripHeightPx = with(density) { targetStripHeightDp.toPx() }
    val minRangePx = with(density) { 40.dp.toPx() }

    // Анимация разъезжания значка из 52.dp в полоску 260.dp
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        expanded = true
    }

    val animatedHeight by animateDpAsState(
        targetValue = if (expanded) targetStripHeightDp else 52.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "stripExpand"
    )

    val animatedWidth by animateDpAsState(
        targetValue = if (expanded) 24.dp else 52.dp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "stripWidth"
    )

    // Границы развернутой полоски с защитой от выхода за верх/низ экрана
    val halfHeightPx = targetStripHeightPx / 2f
    val clampedCenterY = anchorCenterY.coerceIn(
        halfHeightPx + with(density) { 24.dp.toPx() },
        screenHeightPx - halfHeightPx - with(density) { 24.dp.toPx() }
    )
    val stripTop = clampedCenterY - halfHeightPx
    val stripBottom = clampedCenterY + halfHeightPx

    var startY by remember { mutableFloatStateOf(clampedCenterY) }
    var fingerY by remember { mutableFloatStateOf(clampedCenterY) }
    var activeGroupIndex by remember { mutableIntStateOf(0) }
    var openedGroup by remember { mutableStateOf<ContactGroup?>(null) }

    val scrimColor = if (openedGroup != null) Color.Black.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.15f)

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
            // Зона отслеживания пальца вдоль края экрана
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(96.dp)
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .pointerInput(groups) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                startY = offset.y
                                fingerY = offset.y
                            },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                fingerY = change.position.y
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
                                openedGroup = groups[activeGroupIndex]
                            }
                        )
                    }
            )

            // Разъезжающаяся полоска с точками групп
            // Внутри OverlayScreen, там где рисуется разъезжающаяся полоска:
            Box(
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.TopEnd else Alignment.TopStart)
                    .offset {
                        val xOffset = with(density) { if (isAlignedRight) (-16).dp.roundToPx() else 16.dp.roundToPx() }
                        val currentHeightPx = with(density) { animatedHeight.toPx() }
                        val yOffset = (clampedCenterY - currentHeightPx / 2f).roundToInt()
                        IntOffset(xOffset, yOffset)
                    }
                    .width(animatedWidth)
                    .height(animatedHeight)
                    .clip(CircleShape)
                    .background(Color(0xE62B2D30)), // Тот же цвет, что и у значка виджета
                contentAlignment = Alignment.Center
            ) {
                if (!expanded) {
                    // В первый миг показываем точный двойник значка со стрелками
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("▲", color = Color(0xFFE0E2E6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text("▼", color = Color(0xFFE0E2E6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    // После разъезжания внутри появляются точки групп
                    Column(
                        modifier = Modifier.fillMaxHeight().padding(vertical = 20.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        groups.forEachIndexed { index, _ ->
                            val isSelected = index == activeGroupIndex
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 10.dp else 6.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) Color.White
                                        else Color(0xFFE0E2E6).copy(alpha = 0.4f)
                                    )
                            )
                        }
                    }
                }
            }

        // Плашка с названием активной группы напротив пальца
        val activeGroup = groups[activeGroupIndex]
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shadowElevation = 8.dp,
            modifier = Modifier
                .align(if (isAlignedRight) Alignment.TopEnd else Alignment.TopStart)
                .offset {
                    val xOffset = with(density) { if (isAlignedRight) (-56).dp.roundToPx() else 56.dp.roundToPx() }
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
    } else {
      FullWidthGroupWindow(
          group = openedGroup!!,
          isAlignedRight = isAlignedRight,
          onContactClick = onContactClick,
          modifier = Modifier.align(Alignment.Center)
      )
  }
}
} // <--- Вот этой закрывающей скобки для OverlayScreen не хватило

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
            .clickable(enabled = false) {},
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
        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
    }
}

@Composable
private fun ContactInfo(contact: ContactItem, alignment: Alignment.Horizontal, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = alignment) {
        Text(text = contact.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Text(text = contact.phone, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

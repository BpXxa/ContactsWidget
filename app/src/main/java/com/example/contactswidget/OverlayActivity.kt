package com.example.contactswidget

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

class OverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)

        val groups = ContactsRepository.loadGroups(this)

        setContent {
            MaterialTheme {
                val configuration = LocalConfiguration.current
                val density = LocalDensity.current
                val view = LocalView.current

                val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
                val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }

                val isAlignedRight = remember { AppPrefs.isAlignedRight(this@OverlayActivity) }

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
                    onCallClick = { contact ->
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${contact.phone}"))
                        startActivity(dialIntent)
                        finishWithoutAnimation()
                    },
                    onMessengerClick = { contact, channel ->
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
        val cleanPhone = contact.phone.filter { it.isDigit() }
        val intent = when (channel) {
            MessengerChannel.TELEGRAM -> {
                Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me")).apply {
                    setPackage("org.telegram.messenger")
                }
            }
            MessengerChannel.MAX -> {
                // Попытка открыть чат MAX по номеру или запустить приложение
                packageManager.getLaunchIntentForPackage("ru.oneme.app")
                    ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://max.ru"))
            }
            MessengerChannel.RUSAL_PULSE -> {
                // Запуск корпоративного приложения РусалПульс (или поиск по установленным пакетам)
                val pulsePkg = packageManager.getInstalledPackages(0)
                    .firstOrNull { it.packageName.contains("rusal", ignoreCase = true) || it.packageName.contains("pulse", ignoreCase = true) }
                    ?.packageName
                if (pulsePkg != null) {
                    packageManager.getLaunchIntentForPackage(pulsePkg)
                } else {
                    null
                }
            }
        }

        try {
            if (intent != null) {
                startActivity(intent)
            } else {
                Toast.makeText(context, "${channel.label} не установлен", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            // Запасной вариант для Telegram, если установлен альтернативный клиент (Plus, Nekogram и т.д.)
            if (channel == MessengerChannel.TELEGRAM) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me")))
                } catch (_: Exception) {
                    Toast.makeText(context, "Не удалось открыть ${channel.label}", Toast.LENGTH_SHORT).show()
                }
            } else {
                Toast.makeText(context, "Не удалось открыть ${channel.label}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
@Composable
fun OverlayScreen(
    groups: List<ContactGroup>,
    isAlignedRight: Boolean,
    screenHeightPx: Float,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onCallClick: (ContactItem) -> Unit,
    onMessengerClick: (ContactItem, MessengerChannel) -> Unit
) {
    if (groups.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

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

    // Лёгкая тактильная вибрация при переключении группы пальцем
    LaunchedEffect(activeGroupIndex, isDragging) {
        if (isDragging) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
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
            // Контейнер полоски у выбранного края экрана (справа или слева)
            Column(
                modifier = Modifier
                    .align(if (isAlignedRight) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Кнопка шестерёнки для перехода в настройки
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
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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

            // Плавающий блок: плашка группы + мини-превью контактов
            if (isDragging) {
                val activeGroup = groups[activeGroupIndex]
                val previewContacts = activeGroup.contacts.take(4)
                val extraCount = (activeGroup.contacts.size - previewContacts.size).coerceAtLeast(0)

                Column(
                    horizontalAlignment = if (isAlignedRight) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(if (isAlignedRight) Alignment.TopEnd else Alignment.TopStart)
                        .offset {
                            val xOffset = with(density) { if (isAlignedRight) (-68).dp.roundToPx() else 68.dp.roundToPx() }
                            // Не даём блоку с превью уехать за нижний край экрана
                            val maxOffsetY = (screenHeightPx - with(density) { 210.dp.toPx() }).roundToInt().coerceAtLeast(40)
                            val yOffset = (fingerY - with(density) { 24.dp.toPx() }).roundToInt().coerceIn(40, maxOffsetY)
                            IntOffset(xOffset, yOffset)
                        }
                ) {
                    // Плашка с названием активной группы
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shadowElevation = 8.dp
                    ) {
                        Text(
                            text = activeGroup.title,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    // Привязанный список-превью контактов этой группы в том же стиле
                    if (previewContacts.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            shadowElevation = 6.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalAlignment = if (isAlignedRight) Alignment.End else Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                previewContacts.forEach { contact ->
                                    Text(
                                        text = contact.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (extraCount > 0) {
                                    Text(
                                        text = "+ ещё $extraCount",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
          // Окно со списком выбранной группы на всю ширину экрана
          FullWidthGroupWindow(
              group = openedGroup!!,
              isAlignedRight = isAlignedRight,
              onCallClick = onCallClick,
              onMessengerClick = onMessengerClick,
              modifier = Modifier.align(Alignment.Center)
          )
      }
  }
}

@Composable
fun FullWidthGroupWindow(
  group: ContactGroup,
  isAlignedRight: Boolean,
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
              items(group.contacts) { contact ->
                  ContactRow(
                      contact = contact,
                      isAlignedRight = isAlignedRight,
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
      horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
      if (!isAlignedRight) {
          ContactAvatar()
          ContactInfo(contact, Alignment.Start, Modifier.weight(1f))
          ActionButtonsRow(contact, onCallClick, onMessengerClick)
      } else {
          ActionButtonsRow(contact, onCallClick, onMessengerClick)
          ContactInfo(contact, Alignment.End, Modifier.weight(1f))
          ContactAvatar()
      }
  }
}

@Composable
private fun ActionButtonsRow(
  contact: ContactItem,
  onCallClick: () -> Unit,
  onMessengerClick: (MessengerChannel) -> Unit
) {
  Row(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically
  ) {
      FilledIconButton(
          onClick = onCallClick,
          modifier = Modifier.size(38.dp),
          colors = IconButtonDefaults.filledIconButtonColors(
              containerColor = MaterialTheme.colorScheme.primary
          )
      ) {
          Icon(
              imageVector = Icons.Default.Call,
              contentDescription = "Позвонить",
              modifier = Modifier.size(18.dp)
          )
      }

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
                  .size(38.dp)
                  .clip(CircleShape)
                  .clickable { onMessengerClick(channel) }
          ) {
              Box(contentAlignment = Alignment.Center) {
                  Text(
                      text = channel.shortCode,
                      color = Color.White,
                      fontSize = 11.sp,
                      fontWeight = FontWeight.Bold
                  )
              }
          }
      }
  }
}

@Composable
private fun ContactAvatar() {
  Box(
      modifier = Modifier
          .size(40.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.secondary),
      contentAlignment = Alignment.Center
  ) {
      Icon(
          imageVector = Icons.Default.Person,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSecondary,
          modifier = Modifier.size(20.dp)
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
          fontSize = 15.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
      )
      Text(
          text = contact.phone,
          fontSize = 12.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1
      )
  }
}

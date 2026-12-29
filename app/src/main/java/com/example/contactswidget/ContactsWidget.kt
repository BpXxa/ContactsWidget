package com.example.contactswidget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.*

class ContactsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Количество точек на полоске (позже будем брать из реальных групп)
        val groupCount = 4

        provideContent {
            GlanceTheme {
                StripContent(context = context, groupCount = groupCount)
            }
        }
    }
}

@Composable
private fun StripContent(context: Context, groupCount: Int) {
    val intent = Intent(context, OverlayActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(vertical = 4.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        // Сама вертикальная полоска
        Column(
            modifier = GlanceModifier
                .fillMaxHeight()
                .width(24.dp)
                .cornerRadius(12.dp)
                .background(GlanceTheme.colors.primaryContainer)
                .clickable(actionStartActivity(intent)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            repeat(groupCount) { index ->
                // Точка-индикатор группы
                Box(
                    modifier = GlanceModifier
                        .size(6.dp)
                        .cornerRadius(3.dp)
                        .background(GlanceTheme.colors.onPrimaryContainer)
                ) {}

                if (index < groupCount - 1) {
                    Spacer(modifier = GlanceModifier.height(16.dp))
                }
            }
        }
    }
}

class ContactsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ContactsWidget()
}

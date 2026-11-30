package com.greenthumbplantcare.widget

import android.content.Context
import android.util.Log
import androidx.glance.GlanceId
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.updateAll
import com.greenthumbplantcare.GreenThumbApplication
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import site.xmpp.greenthumb.core.network.SessionSuperseded

/**
 * Кнопка «Полил» строки виджета (architecture §3.4). Параметры называют аккаунт, для которого нарисована строка, и
 * растение; поливать или нет, решает [site.xmpp.greenthumb.data.WidgetWatering] через репозиторий приложения.
 * Glance вызывает это из broadcast receiver, который может быть первым компонентом холодного процесса.
 */
class WidgetWaterCallback : ActionCallback {

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val userId = parameters[UserIdKey]
        val plantId = parameters[PlantIdKey]
        if (userId != null && plantId != null) {
            val app = context.applicationContext as GreenThumbApplication
            try {
                // Фоновому broadcast дают около минуты. Если время вышло посреди запроса, отменённый полив остаётся
                // в офлайн-журнале и уходит при следующем replay.
                val result = withTimeoutOrNull(TIMEOUT_MS) { app.widgetWatering.water(userId, plantId) }
                Log.i(TAG, "widget watering: ${result ?: "timed out"}")
            } catch (_: SessionSuperseded) {
                // Смена сессии во время старта: это не отмена корутины, перерисовку ниже выполнить нужно.
                Log.i(TAG, "widget watering: session changed")
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                // Только класс ошибки: сообщение может нести данные аккаунта.
                Log.w(TAG, "widget watering failed: ${error::class.simpleName}")
            }
        }
        // Заодно перерисовывает виджет, чья кнопка принадлежала ушедшему аккаунту.
        try {
            PlantsWidget().updateAll(context)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            Log.w(TAG, "widget update failed", error)
        }
    }

    companion object {
        val UserIdKey = ActionParameters.Key<String>("gt_widget_user_id")
        val PlantIdKey = ActionParameters.Key<String>("gt_widget_plant_id")

        private const val TAG = "GtWidget"
        private const val TIMEOUT_MS = 45_000L

        fun action(userId: String, plantId: String): Action =
            actionRunCallback<WidgetWaterCallback>(actionParametersOf(UserIdKey to userId, PlantIdKey to plantId))
    }
}

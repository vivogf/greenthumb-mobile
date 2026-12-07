package site.xmpp.greenthumb.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * Наблюдение с учётом жизненного цикла владельца (фикс M6 FATAL «Database is closed»):
 * источник [create] создаётся при КОЛЛЕКЦИИ, а не при создании Flow — Room проверяет закрытие
 * жадно (`InvalidationTracker.createFlow` → `throwIfClosed`). Ошибка при закрытом владельце
 * ([isClosed] — выход/смена аккаунта) тихо завершает Flow: это конец наблюдения, а не сбой данных.
 * Ошибка живой базы доходит до коллекционера — пустым списком не маскируется (architecture §7).
 */
internal fun <T> whileOpen(isClosed: () -> Boolean, create: () -> Flow<T>): Flow<T> =
    flow { emitAll(create()) }.catch { if (!isClosed()) throw it }

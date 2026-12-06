package site.xmpp.greenthumb.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Instant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlinx.serialization.encodeToString
import site.xmpp.greenthumb.core.network.AccountSession
import site.xmpp.greenthumb.core.network.ApiClient
import site.xmpp.greenthumb.core.network.ApiError
import site.xmpp.greenthumb.core.network.GreenThumbApi
import site.xmpp.greenthumb.core.network.SessionSuperseded
import site.xmpp.greenthumb.core.network.InsertPlantDto
import site.xmpp.greenthumb.core.network.Patch
import site.xmpp.greenthumb.core.network.PatchPlantDto
import site.xmpp.greenthumb.core.network.PlantDto
import site.xmpp.greenthumb.core.network.PostponeRequest
import site.xmpp.greenthumb.core.network.PostponeResponse
import kotlinx.datetime.plus
import site.xmpp.greenthumb.core.storage.GreenThumbDb
import site.xmpp.greenthumb.core.storage.PendingMutationEntity
import site.xmpp.greenthumb.core.storage.PlantDatabases
import site.xmpp.greenthumb.core.storage.SyncMetaEntity
import site.xmpp.greenthumb.season.SeasonContext
import site.xmpp.greenthumb.season.SeasonMode
import site.xmpp.greenthumb.season.TzLatitudes
import kotlin.concurrent.Volatile
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Источник истины списка растений — Room (architecture.md §7, Stage 4 п.3 и п.7).
 *
 * [observePlants] читает таблицу. [refresh] заменяет её ответом `GET /api/plants`
 * и пишет `sync_meta`; ошибка запроса возвращается вызывающему и таблицу не
 * трогает (не полноэкранная ошибка поверх данных).
 *
 * `water` / `waterAll` / `add` / `update` / `delete` пишут оптимистично в одной
 * транзакции с журнальной строкой и шлют [effects] сразу, не дожидаясь сети и
 * не дожидаясь анимации. HTTP-отказ (4xx/5xx) откатывает снимок и снимает
 * журнал. [ApiError.Network] и [ApiError.Timeout] журнал не снимают: ответ не
 * подтверждён. Отмена корутины тоже оставляет журнал (процесс «умер» между
 * записью и ответом).
 *
 * Досылка — [replayPending]: строки по `created_at`, затем [refresh].
 * Её зовут на старте и когда сеть вернулась. Пока журнал открыт, [refresh]
 * не перезаписывает эти строки и не воскрешает оптимистично удалённые.
 * Новая мутация сначала досылает более старые строки: порядок не перескакивает.
 * Подтверждённый HTTP-отказ одной строки откатывает только её и не стопорит
 * очередь. Сеть/таймаут стопорят очередь, остаток ждёт следующей попытки.
 *
 * `waterAll` меняет только статус ≠ healthy. `postponeAll` локально ничего не
 * пишет: сначала досылка уже лежащего журнала, затем вызов, затем [refresh].
 * Алерт на ошибку — дело экрана, не репозитория (у RN postponeAll алерта нет).
 *
 * Мутации одного plant_id идут очередью ([PlantMutationQueue]): вторая не
 * начинает сеть, пока первая не записала ответ или не откатилась. Общий
 * [gate] сериализует журнал и refresh, чтобы откат не пересёкся с заменой
 * таблицы и полив B не обогнал неподтверждённый полив A.
 *
 * Ответ применяется, только если [AccountSession] не сменилась с момента
 * запроса. Иначе [SessionSuperseded]: в базу не пишем, журнал не снимаем.
 *
 * @param deleteFiles стирает `plants_${userId}.db` вместе с wal/shm/journal.
 *   Вызывающий отменяет свою работу до [deleteDatabaseForUser].
 */
public class PlantRepository(
    public val userId: String,
    private val db: GreenThumbDb,
    private val api: GreenThumbApi,
    private val deleteFiles: (String) -> Unit,
    private val clocks: PlantClocks = PlantClocks(),
    private val newId: () -> String = { newMutationId() },
    private val session: AccountSession = AccountSession(),
) {
    private val gate = Mutex()

    /**
     * Растёт на входе и на выходе каждого участка под [gate] (кроме применения перечитывания). Перечитывание после
     * «Полить все» запоминает его до GET и применяет ответ, только если счётчик не сдвинулся: иначе за время GET
     * прошла запись или подтверждение, и ответ мог устареть. Пишется только под [gate].
     */
    @Volatile
    private var gateVersion = 0L

    /** Фон репозитория: перечитывание после «Полить все». Живёт до [close], уход с экрана его не обрывает. */
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var readBack: Job? = null
    private val plantQueues = PlantMutationQueue()
    // Под gate. Id строки журнала не меняется при замене временного id растения серверным.
    private val dashboardWaterings = mutableMapOf<String, DashboardPlantObservation>()

    /**
     * Local id → server id, learned when an add (queued or not) was renamed by the server or by an add replay
     * inside [runOptimistic]. A screen that was opened on the local id follows the plant through this map, so
     * the card does not turn into «Plant not found» when the replay lands (owner's smoke of 0.8.2).
     */
    private val renamedIds = MutableStateFlow<Map<String, String>>(emptyMap())
    private val waterAllBusy = MutableStateFlow(false)

    // Set before the confirmed write drops its journal row, so the trace never flickers back to false in between.
    private val wateredHere = MutableStateFlow(false)

    /** The rename map above, for screens: collect it, then ask [liveId]. */
    public val renamedPlantIds: StateFlow<Map<String, String>> = renamedIds.asStateFlow()
    private val json = ApiClient.json

    private val effectSink = MutableSharedFlow<PlantEffect>(
        extraBufferCapacity = 16,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    /** Одноразовые эффекты. replay нет. */
    public val effects: SharedFlow<PlantEffect> = effectSink.asSharedFlow()

    /** Для теста: подписчик успел встать до emit. */
    internal val effectSubscriptions: kotlinx.coroutines.flow.StateFlow<Int> =
        effectSink.subscriptionCount

    @Volatile
    private var closed = false

    /** Care journal on the same per-user database and session. */
    public val journal: PlantJournal = PlantJournal(db, api, session) { closed }

    /** Photo timeline on the same per-user database and session. */
    public val timeline: PlantTimeline = PlantTimeline(db, api, session) { closed }

    /** Streaks and achievements, cached on the same per-user database. */
    public val progress: PlantProgress = PlantProgress(db, api, session, clocks.nowMillis) { closed }

    /**
     * A watering by this account: a watering still queued on this device (offline), a watering the server
     * confirmed since this repository opened, or the server's `first_water` achievement in the progress cache.
     * The confirmed watering counts on its own because the server records no care event for a same-day
     * watering (a new plant already has today's date), so `first_water` stays locked on a new user's first day.
     * Null — none of these and no cached progress yet, so the answer is unknown. Feeds the «First steps» card.
     */
    public fun observeWateringTrace(): Flow<Boolean?> =
        observeWhileOpen {
            combine(progress.observe(), db.pendingMutations().observeAll(), wateredHere) { cached, pending, here ->
                when {
                    here -> true
                    pending.any { it.type == MutationType.WATER || it.type == MutationType.WATER_ALL || isWatering(it) } -> true
                    cached == null -> null
                    else -> cached.view.cells.any { it.id == AchievementId.FirstWater && it.unlocked }
                }
            }.distinctUntilChanged()
        }

    public fun observePlants(): Flow<List<PlantDto>> =
        observeWhileOpen { db.plants().observeAll().map { rows -> rows.map { it.toDto() } } }

    internal fun observeDashboardPlants(observation: DashboardPlantObservation): Flow<DashboardPlantSnapshot> =
        observeWhileOpen {
            db.invalidationTracker.createFlow("plants").map { observation.readPlants(::currentPlants) }
        }

    /**
     * The id the plant lives under now: the server id once the queued add was replayed, otherwise [plantId].
     * Chain-safe (a rename of a rename resolves) and free of locks, so a screen may call it from composition.
     */
    public fun liveId(plantId: String): String = liveId(renamedIds.value, plantId)

    /**
     * The same lookup against a rename map a caller already has — a screen combines the map with the plants, so
     * the id and the rows come from one emission and a rename never shows a frame of the wrong plant.
     */
    public fun liveId(renames: Map<String, String>, plantId: String): String {
        var current = plantId
        repeat(8) {
            val next = renames[current] ?: return current
            if (next == current) return current
            current = next
        }
        return current
    }

    /** Records [localId] → [serverId]; the same pair twice is a no-op. Atomic: two replays may race. */
    private fun recordRename(localId: String, serverId: String) {
        if (localId == serverId) return
        renamedIds.update { renames -> renames + (localId to serverId) }
    }

    public fun observePending(): Flow<List<PendingMutationEntity>> =
        observeWhileOpen { db.pendingMutations().observeAll() }

    /**
     * Id растений с открытым журналом. Экраны рисуют локализованную метку
     * `dashboard_unsaved` на этих карточках.
     */
    public fun observeUnsavedPlantIds(): Flow<Set<String>> =
        observePending().map { unsavedPlantIds(it) }

    public suspend fun currentPlants(): List<PlantDto> =
        db.plants().listAll().map { it.toDto() }

    public suspend fun pendingJournal(): List<PendingMutationEntity> =
        db.pendingMutations().listOldestFirst()

    public suspend fun lastSyncedAtMillis(): Long? =
        db.syncMeta().get(SyncMetaEntity.PLANTS_KEY)?.updatedAtMillis

    /** Баннер от строки `sync_meta`. [nowMillis] — инжектированные часы. */
    public suspend fun syncBanner(nowMillis: Long = clocks.nowMillis()): SyncBanner =
        syncBanner(lastSyncedAtMillis(), nowMillis, clocks.zone)

    /**
     * Наблюдение с учётом жизненного цикла владельца (фикс M6 FATAL
     * «Database is closed», прод-трасса user-testing раунда 1): обращение к
     * Room — при КОЛЛЕКЦИИ, а не при создании Flow. Room проверяет закрытие
     * жадно (`InvalidationTracker.createFlow` → `throwIfClosed`), поэтому
     * прежнее создание наблюдения в теле комозабла падало при поздней
     * рекомпозиции по уже закрытому репозиторию; `catch` на Flow от ошибки
     * создания не спасает.
     *
     * Ошибка при закрытом репозитории ([closed] — владелец закрыл его при
     * выходе/смене аккаунта) тихо завершает Flow: это не сбой данных, а конец
     * наблюдения. Ошибка живой базы доходит до коллекционера — пустым
     * списком не маскируется (architecture §7).
     */
    private fun <T> observeWhileOpen(create: () -> Flow<T>): Flow<T> =
        flow { emitAll(create()) }.catch { if (!closed) throw it }

    /**
     * GET → транзакция → sync_meta. Бросает [ApiError] (и транспорт), не
     * очищая таблицу. Пустой 200 — успешная очистка, это не ошибка.
     *
     * Строки с открытым журналом не перезаписываются и не удаляются:
     * сервер ещё не подтвердил локальную правку (VAL-DATA-006).
     */
    public suspend fun refresh() {
        locked { refreshUnlocked() }
    }

    /**
     * Досылка журнала по `created_at`, затем [refresh], если очередь дошла
     * до конца. Пустой журнал — [ReplayResult.Idle], без сети.
     * Сеть/таймаут — [ReplayResult.Held], refresh не зовётся.
     * HTTP-отказ строки откатывает её снимок и очередь идёт дальше.
     */
    public suspend fun replayPending(): ReplayResult = locked {
        if (db.pendingMutations().listOldestFirst().isEmpty()) {
            return@locked ReplayResult.Idle
        }
        when (val drain = drainAll()) {
            is DrainStep.Held -> ReplayResult.Held(drain.cause)
            else -> {
                refreshUnlocked()
                ReplayResult.Converged
            }
        }
    }

    /**
     * Обновление по жесту pull-to-refresh и по возврату в приложение: сначала досылка журнала
     * ([replayPending]), затем GET. Флаг «онлайн» (INTERNET && VALIDATED) остаётся true, когда
     * зависает только наш сервер, поэтому таймаут-строка без этого шага ждала бы рестарта или
     * следующей записи. [ReplayResult.Converged] уже сделал refresh. [ReplayResult.Held]: GET всё
     * равно идёт (строки журнала он не трогает), иначе одна зависшая запись закрыла бы серверные
     * изменения; затем бросается причина задержки — строки остаются, экран показывает провал обновления.
     */
    public suspend fun replayThenRefresh() {
        when (val replay = replayPending()) {
            ReplayResult.Idle -> refresh()
            ReplayResult.Converged -> Unit
            is ReplayResult.Held -> {
                try {
                    refresh()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // Наружу идёт причина задержки записи. addSuppressed нельзя: ApiError.Timeout и
                    // Network — общие data object, ошибки копились бы на них по всему приложению.
                }
                throw replay.cause
            }
        }
    }

    /** В журнале есть недосланные записи. */
    public suspend fun hasPendingWrites(): Boolean =
        db.pendingMutations().listOldestFirst().isNotEmpty()

    public suspend fun water(plantId: String): Unit = water(plantId, null)

    internal suspend fun water(plantId: String, dashboard: DashboardPlantObservation?) {
        plantQueues.withPlant(plantId) {
            waterQueued(plantId, dashboard)
        }
    }

    private suspend fun waterQueued(plantId: String, dashboard: DashboardPlantObservation?) {
        val today = clocks.todayString()
        runOptimistic(
            write = {
                val current = db.plants().getById(plantId)
                    ?: error("plant $plantId is not in the local cache")
                val entry = pending(
                    type = MutationType.WATER,
                    plantId = plantId,
                    payload = json.encodeToString(WaterPayload(today)),
                    snapshotJson = json.encodeToString(current.toDto()),
                )
                val optimistic = current.watered(today)
                if (dashboard == null) {
                    db.store().savePlantWithPending(optimistic, entry)
                } else {
                    dashboard.waterWrite(plantId, ::currentPlants) {
                        db.store().savePlantWithPending(optimistic, entry)
                        dashboardWaterings[entry.id] = dashboard
                    }
                }
                entry
            },
            effect = PlantEffect.Water(plantId),
            request = { id ->
                api.updatePlant(
                    id,
                    PatchPlantDto(lastWateredDate = Patch.Value(today)),
                )
            },
            onSuccess = ::confirmWater,
        )
    }

    private suspend fun confirmWater(entry: PendingMutationEntity, server: PlantDto) {
        wateredHere.value = true
        finishWaterWrite(entry) {
            db.store().replacePlantDropPending(requireNotNull(entry.plantId), server.toEntity(), entry.id)
        }
    }

    private suspend fun finishWaterWrite(entry: PendingMutationEntity, write: suspend () -> Unit) {
        val dashboard = dashboardWaterings[entry.id]
        if (dashboard == null) {
            write()
        } else {
            dashboard.waterWrite(requireNotNull(entry.plantId), ::currentPlants) {
                write()
                dashboardWaterings.remove(entry.id)
            }
        }
    }

    /**
     * Оптимистично только не-healthy. Сервер получает тот же набор id и дату
     * телефона (`WaterAllPayload`), сам набор не выбирает. Пустой набор — без
     * POST, только досылка очереди. После ответа — перечитывание в фоне
     * (см. [readBackAfterWaterAll]): старый сервер тело игнорирует.
     * Возврат и снятие [waterAllInFlight] — сразу после ответа POST, без ожидания GET.
     * [season] — тот же сезонный контекст, что у экрана.
     */
    public suspend fun waterAll(
        season: SeasonContext = SeasonContext.Off,
        onWritten: () -> Unit = {},
    ): Boolean {
        // Второй вызов, пока первый не закончился, — ничего (false): иначе после записи первого
        // он увидел бы пустой набор и всё равно отправил бы POST.
        if (!waterAllBusy.compareAndSet(expect = false, update = true)) return false
        try {
            waterAllLocked(season, onWritten)
        } finally {
            waterAllBusy.value = false
        }
        readBackAfterWaterAll()
        return true
    }

    /** Для теста: дождаться последнего перечитывания после [waterAll]. */
    internal suspend fun awaitReadBack() {
        readBack?.join()
    }

    /** Идёт [waterAll] (от вызова до ответа или ошибки), в том числе ожидание [gate]. */
    public val waterAllInFlight: StateFlow<Boolean> = waterAllBusy.asStateFlow()

    private suspend fun waterAllLocked(season: SeasonContext, onWritten: () -> Unit) {
        val today = clocks.todayString()
        val todayDate = clocks.today()
        locked {
            val due = db.plants().listAll().filter { plant ->
                wateringStatus(plant.lastWateredDate, plant.waterFrequencyDays, todayDate, season, plant.snoozedUntil) !=
                    WateringStatus.Healthy
            }
            if (due.isEmpty()) {
                // По телефону поливать нечего: POST не шлём (с пустым набором сервер ничего бы не полил),
                // но очередь досылаем и перечитываем, как раньше.
                onWritten()
                when (val older = drainAll()) {
                    is DrainStep.Held -> throw older.cause
                    else -> {}
                }
                return@locked
            }
            val ids = due.map { it.id }
            val entry = pending(
                type = MutationType.WATER_ALL,
                plantId = null,
                payload = json.encodeToString(WaterAllPayload(ids, today)),
                snapshotJson = json.encodeToString(due.map { it.toDto() }),
            )
            db.store().savePlantsWithPending(
                due.map { it.watered(today) },
                entry,
            )
            effectSink.tryEmit(PlantEffect.WaterAll(ids))
            onWritten()
            when (val older = drainBefore(entry.id)) {
                is DrainStep.Held -> throw older.cause
                else -> {}
            }
            // The drain may have replayed an offline add: the stored row now names the server id, the copy in
            // memory still has the local one (same re-read as in runOptimistic).
            val live = db.pendingMutations().getById(entry.id) ?: entry
            when (val step = sendOne(live)) {
                is DrainStep.Held -> throw step.cause
                is DrainStep.Rejected -> throw step.cause
                is DrainStep.Done -> {}
            }
        }
    }

    /**
     * An older server ignores the body and chooses its own due set (its time zone and season mode), so it can skip a
     * plant this phone marked.
     * Read the plants again so the screen shows the server's dates, not a watering that exists only here and has no
     * journal row (user report on 0.9.1). The watering itself succeeded: a failed read is ignored, the next refresh
     * catches up.
     *
     * The GET runs in [background] without [gate], so the spinner and other writes do not wait for it (up to 10 s).
     * The answer is applied under [gate] only if [gateVersion] has not moved since before the GET: a write or a
     * confirmation in between may be newer than the answer, and the next refresh picks the server state up anyway.
     */
    private fun readBackAfterWaterAll() {
        val version = gateVersion
        readBack = background.launch {
            try {
                val stamp = session.current()
                val remote = fetchPlants()
                gate.withLock {
                    // The account may have changed while this waited for the lock, not only during the GET.
                    ensureCurrent(stamp)
                    if (gateVersion == version) applyPlants(remote)
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
            }
        }
    }

    /** [gate] с отметкой в [gateVersion] на входе и на выходе. */
    private suspend inline fun <T> locked(block: () -> T): T = gate.withLock {
        gateVersion++
        try {
            block()
        } finally {
            gateVersion++
        }
    }

    /**
     * Без оптимистичной записи. Сначала досылка уже лежащего журнала
     * (первый успешный ответ не должен обогнать очередь), затем вызов,
     * затем [refresh]. Ошибка вызова refresh не зовёт. Сеть на досылке
     * не доходит до postpone.
     */
    public suspend fun postponeAll() {
        val stamp = session.current()
        locked {
            when (val older = drainAll()) {
                is DrainStep.Held -> throw older.cause
                else -> {
                    api.postponeAll()
                    ensureCurrent(stamp)
                    refreshUnlocked()
                }
            }
        }
    }

    /**
     * Откладывает полив растения на [days] дней от сегодня (дата нажатия) с ответом про почву [soilMoist].
     * Офлайн-правило то же, что у полива с детали ([updateOrQueue]): snooze пишется сразу, без сети —
     * [SaveOutcome.Queued], досылка шлёт ту же дату нажатия; HTTP-отказ откатывает растение и бросает ошибку.
     * Запись журнала появляется только из ответа сервера.
     */
    public suspend fun postpone(plantId: String, days: Int, soilMoist: Boolean?): SaveOutcome {
        val on = clocks.todayString()
        return plantQueues.withPlant(plantId) {
            queuedOnHold(plantId) { postponeQueued(plantId, PostponePayload(days, soilMoist, on)) }
        }
    }

    private suspend fun postponeQueued(plantId: String, payload: PostponePayload): PlantDto {
        val response = runOptimistic(
            write = {
                val current = db.plants().getById(plantId)
                    ?: error("plant $plantId is not in the local cache")
                val entry = pending(
                    type = MutationType.POSTPONE,
                    plantId = plantId,
                    payload = json.encodeToString(payload),
                    snapshotJson = json.encodeToString(current.toDto()),
                )
                db.store().savePlantWithPending(current.copy(snoozedUntil = postponeUntil(payload)), entry)
                entry
            },
            effect = PlantEffect.Updated(plantId),
            request = { id -> api.postponePlant(id, payload.toRequest()) },
            onSuccess = { entry, server -> confirmPostpone(requireNotNull(entry.plantId), entry, server) },
        )
        return response.plant
    }

    private suspend fun confirmPostpone(plantId: String, entry: PendingMutationEntity, server: PostponeResponse) {
        db.store().replacePlantAddEventDropPending(plantId, server.plant.toEntity(), server.event.toEntity(), entry.id)
    }

    public suspend fun add(plant: InsertPlantDto): PlantDto {
        val localId = newId()
        return plantQueues.withPlant(localId) {
            addQueued(plant, localId)
        }
    }

    private suspend fun addQueued(plant: InsertPlantDto, localId: String): PlantDto {
        return runOptimistic(
            write = {
                val entity = plant.toOptimisticEntity(
                    id = localId,
                    userId = userId,
                    createdAt = Instant.fromEpochMilliseconds(clocks.nowMillis()).toString(),
                )
                val entry = pending(
                    type = MutationType.ADD,
                    plantId = localId,
                    payload = json.encodeToString(plant),
                    snapshotJson = null,
                )
                db.store().savePlantWithPending(entity, entry)
                entry
            },
            effect = PlantEffect.Added(localId),
            // The local id is the add's idempotency key: the replay below sends the same one.
            request = { api.addPlant(plant, idempotencyKey = localId) },
            onSuccess = { entry, server ->
                // The rename goes first: the screen maps rows through the map, and a row swap the map does not
                // know yet would read as «plant not found» for one frame.
                recordRename(localId, server.id)
                db.store().replacePlantDropPending(localId, server.toEntity(), entry.id)
            },
        )
    }

    /**
     * Like [add], but a network/timeout failure after the journal row is
     * written is [SaveOutcome.Queued]: the plant is already on the dashboard
     * and [replayPending] sends it later. Confirmed failures still throw.
     */
    public suspend fun addOrQueue(plant: InsertPlantDto): SaveOutcome {
        val localId = newId()
        return plantQueues.withPlant(localId) {
            queuedOnHold(localId) { addQueued(plant, localId) }
        }
    }

    /** [update] with the [addOrQueue] rule. */
    public suspend fun updateOrQueue(plantId: String, patch: PatchPlantDto): SaveOutcome =
        plantQueues.withPlant(plantId) {
            queuedOnHold(plantId) { updateQueued(plantId, patch) }
        }

    private suspend fun queuedOnHold(plantId: String, save: suspend () -> PlantDto): SaveOutcome =
        try {
            SaveOutcome.Saved(save())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            val currentId = liveId(renamedIds.value, plantId)
            val queued = keepForReplay(error) &&
                db.pendingMutations().listOldestFirst().any { it.plantId == currentId }
            if (!queued) throw error
            SaveOutcome.Queued(currentId)
        }

    public suspend fun update(plantId: String, patch: PatchPlantDto): PlantDto {
        return plantQueues.withPlant(plantId) {
            updateQueued(plantId, patch)
        }
    }

    private suspend fun updateQueued(plantId: String, patch: PatchPlantDto): PlantDto {
        return runOptimistic(
            write = {
                val current = db.plants().getById(plantId)
                    ?: error("plant $plantId is not in the local cache")
                val entry = pending(
                    type = MutationType.UPDATE,
                    plantId = plantId,
                    payload = json.encodeToString(patch),
                    snapshotJson = json.encodeToString(current.toDto()),
                )
                db.store().savePlantWithPending(current.applying(patch), entry)
                entry
            },
            effect = PlantEffect.Updated(plantId),
            request = { id -> api.updatePlant(id, patch) },
            onSuccess = { entry, server ->
                if (isWatering(entry)) wateredHere.value = true
                db.store().replacePlantDropPending(requireNotNull(entry.plantId), server.toEntity(), entry.id)
            },
        )
    }

    /**
     * An update that only moves the watered date to the plant's date or later: the plant screen's
     * «Water» button. A care-date correction to an earlier day, or a save of other fields, is not a watering.
     */
    private fun isWatering(entry: PendingMutationEntity): Boolean {
        if (entry.type != MutationType.UPDATE) return false
        val patch = runCatching { json.decodeFromString<PatchPlantDto>(entry.payload) }.getOrNull() ?: return false
        val date = (patch.lastWateredDate as? Patch.Value)?.value ?: return false
        if (patch != PatchPlantDto(lastWateredDate = Patch.Value(date))) return false
        // Every queued update carries the plant as it was; without it a backdated care-date fix cannot be told apart.
        val snapshot = entry.snapshotJson?.let { runCatching { decodePlant(it) }.getOrNull() } ?: return false
        val before = snapshot.lastWateredDate?.take(10)
        return before == null || date.take(10) >= before
    }

    public suspend fun delete(plantId: String) {
        plantQueues.withPlant(plantId) {
            deleteQueued(plantId)
        }
    }

    private suspend fun deleteQueued(plantId: String) {
        runOptimistic(
            write = {
                val current = db.plants().getById(plantId)
                    ?: error("plant $plantId is not in the local cache")
                val entry = pending(
                    type = MutationType.DELETE,
                    plantId = plantId,
                    payload = "{}",
                    snapshotJson = json.encodeToString(current.toDto()),
                )
                db.store().deletePlantWithPending(plantId, entry)
                entry
            },
            effect = PlantEffect.Deleted(plantId),
            request = { id -> api.deletePlant(id) },
            onSuccess = { entry, _ ->
                db.store().dropPending(entry.id)
            },
        )
    }

    /**
     * Deletes a water, fertilize, repot or prune entry from the care journal. The entry leaves the cache and
     * the card date moves back ([afterEntryDelete]) at once; the DELETE goes through the offline journal like
     * other plant mutations, so no connection gives [SaveOutcome.Queued]. A server answer of 404 means the
     * entry is already gone. An HTTP refusal (409 from a server older than 0.8.2, see [isOldServerRefusal])
     * restores the entry and the date and throws. Notes, photos and unknown ids throw
     * [IllegalArgumentException] without a request.
     */
    public suspend fun deleteCareEntry(plantId: String, eventId: String): SaveOutcome =
        plantQueues.withPlant(plantId) {
            queuedOnHold(plantId) { deleteCareEntryQueued(plantId, eventId) }
        }

    private suspend fun deleteCareEntryQueued(plantId: String, eventId: String): PlantDto {
        var liveId = plantId
        val server = runOptimistic(
            write = {
                val event = db.careEvents().getById(eventId)?.takeIf { it.plantId == plantId }
                requireNotNull(event) { "entry $eventId is not in the journal of $plantId" }
                require(event.type in DELETABLE_CARE_ENTRY_TYPES) { "a ${event.type} entry is not a care entry" }
                val current = db.plants().getById(plantId)
                    ?: error("plant $plantId is not in the local cache")
                val entry = pending(
                    type = MutationType.DELETE_EVENT,
                    plantId = plantId,
                    payload = json.encodeToString(DeleteEventPayload(event.toDto())),
                    snapshotJson = json.encodeToString(current.toDto()),
                )
                val remaining = db.careEvents().listForPlant(plantId)
                db.store().deleteEventWithPending(current.afterEntryDelete(event, remaining), eventId, entry)
                entry
            },
            effect = PlantEffect.Updated(plantId),
            request = { id ->
                liveId = id
                deleteEventOnServer(id, eventId)
            },
            onSuccess = { entry, server -> confirmEntryDelete(requireNotNull(entry.plantId), entry, server) },
        )
        return server ?: requireNotNull(db.plants().getById(liveId)).toDto()
    }

    /** 404: someone (another device, an earlier replay) already deleted it. */
    private suspend fun deleteEventOnServer(plantId: String, eventId: String): PlantDto? =
        try {
            api.deleteEvent(plantId, eventId)
        } catch (error: ApiError.Client) {
            if (error.status != 404) throw error
            null
        }

    private suspend fun confirmEntryDelete(plantId: String, entry: PendingMutationEntity, server: PlantDto?) {
        if (server != null) {
            db.store().replacePlantDropPending(plantId, server.toEntity(), entry.id)
        } else {
            db.store().dropPending(entry.id)
        }
    }

    /**
     * Стирает файл базы пользователя. Для своего [userId] сначала дожидается
     * текущей мутации и закрывает инстанс. Чужой id только удаляет файлы.
     */
    public suspend fun deleteDatabaseForUser(targetUserId: String) {
        if (targetUserId == userId) {
            locked { close() }
        }
        deleteFiles(targetUserId)
    }

    /** Соединение уже закрыто (повторный [close] ничего не делает). */
    public fun isClosed(): Boolean = closed

    public fun close() {
        if (closed) return
        closed = true
        background.cancel()
        runCatching { db.close() }
    }

    private suspend fun refreshUnlocked() {
        applyPlants(fetchPlants())
    }

    /** GET с проверкой, что сессия не сменилась, пока шёл запрос. */
    private suspend fun fetchPlants(): List<PlantDto> {
        val stamp = session.current()
        val remote = api.getPlants()
        ensureCurrent(stamp)
        return remote
    }

    /** Замена таблицы ответом GET, кроме строк с открытым журналом. Под [gate]. */
    private suspend fun applyPlants(remote: List<PlantDto>) {
        val protectedIds = unsavedPlantIds(db.pendingMutations().listOldestFirst())
        val incoming = remote.map { it.toEntity() }.filter { it.id !in protectedIds }
        val remoteIds = remote.map { it.id }.toSet()
        val removeIds = db.plants().listAll().map { it.id }.filter { id ->
            id !in remoteIds && id !in protectedIds
        }
        db.store().replaceAll(incoming, removeIds, clocks.nowMillis())
    }

    private suspend fun <T> runOptimistic(
        write: suspend () -> PendingMutationEntity,
        effect: PlantEffect,
        request: suspend (plantId: String) -> T,
        onSuccess: suspend (PendingMutationEntity, T) -> Unit,
    ): T = locked {
        val written = write()
        effectSink.tryEmit(effect)
        val older = drainBefore(written.id)
        // The drain may have replayed this plant's offline add (even when a later row is held): the row now
        // names the server id.
        val entry = db.pendingMutations().getById(written.id) ?: written
        val oldId = written.plantId
        val liveId = entry.plantId
        if (oldId != null && liveId != null) recordRename(oldId, liveId)
        if (older is DrainStep.Held) throw older.cause
        val stamp = session.current()
        val result = try {
            request(requireNotNull(liveId) { "runOptimistic needs a plant row" })
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            fail(entry, error)
        }
        ensureCurrent(stamp)
        onSuccess(entry, result)
        result
    }

    /** Ответ после смены сессии в базу не пишем. Журнал остаётся. */
    private suspend fun ensureCurrent(stamp: Long) {
        if (!session.isCurrent(stamp)) throw SessionSuperseded()
    }

    private suspend fun fail(entry: PendingMutationEntity, error: Throwable): Nothing {
        if (!keepForReplay(error)) {
            try {
                rollback(entry)
            } catch (rollbackError: Throwable) {
                if (rollbackError is CancellationException) throw rollbackError
                attachSuppressed(error, rollbackError)
            }
        }
        throw error
    }

    private suspend fun rollback(entry: PendingMutationEntity) {
        when (entry.type) {
            MutationType.ADD ->
                db.store().deletePlantDropPending(requireNotNull(entry.plantId), entry.id)
            MutationType.WATER_ALL ->
                db.store().restorePlantsDropPending(
                    decodePlants(requireNotNull(entry.snapshotJson)).map { it.toEntity() },
                    entry.id,
                )
            MutationType.WATER -> finishWaterWrite(entry) { restorePlant(entry) }
            MutationType.UPDATE, MutationType.DELETE, MutationType.POSTPONE -> restorePlant(entry)
            MutationType.DELETE_EVENT ->
                db.store().restorePlantAndEventDropPending(
                    decodePlant(requireNotNull(entry.snapshotJson)).toEntity(),
                    json.decodeFromString<DeleteEventPayload>(entry.payload).event.toEntity(),
                    entry.id,
                )
            else -> db.store().dropPending(entry.id)
        }
    }

    private suspend fun restorePlant(entry: PendingMutationEntity) {
        db.store().restorePlantDropPending(decodePlant(requireNotNull(entry.snapshotJson)).toEntity(), entry.id)
    }

    private fun decodePlant(text: String): PlantDto = json.decodeFromString(text)

    private fun decodePlants(text: String): List<PlantDto> = json.decodeFromString(text)

    private suspend fun pending(
        type: String,
        plantId: String?,
        payload: String,
        snapshotJson: String?,
    ): PendingMutationEntity {
        val now = clocks.nowMillis()
        val latest = db.pendingMutations().listOldestFirst().lastOrNull()?.createdAt
        val createdAt = if (latest == null || now > latest) now else latest + 1
        return PendingMutationEntity(
            id = newId(),
            type = type,
            plantId = plantId,
            payload = payload,
            snapshotJson = snapshotJson,
            createdAt = createdAt,
        )
    }

    /**
     * Досылает весь журнал. HTTP-отказ строки откатывает её и идёт дальше.
     * Сеть/таймаут останавливают очередь, строка остаётся.
     */
    private suspend fun drainAll(): DrainStep {
        while (true) {
            val next = db.pendingMutations().listOldestFirst().firstOrNull() ?: return DrainStep.Done
            when (val step = sendOne(next)) {
                is DrainStep.Held -> return step
                else -> {}
            }
        }
    }

    /** Досылает строки старше [entryId]. Саму строку не трогает — её шлёт вызывающий. */
    private suspend fun drainBefore(entryId: String): DrainStep {
        while (true) {
            val next = db.pendingMutations().listOldestFirst().firstOrNull() ?: return DrainStep.Done
            if (next.id == entryId) return DrainStep.Done
            when (val step = sendOne(next)) {
                is DrainStep.Held -> return step
                else -> {}
            }
        }
    }

    /**
     * Одна строка журнала. Успех применяет ответ и снимает строку.
     * Сеть/таймаут строку не снимает. Подтверждённый отказ откатывает снимок.
     * Отмена корутины строку не снимает.
     *
     * Дата `water` берётся из payload, не из часов на момент досылки.
     * `water_all` — только POST с набором и датой из payload, без повторного локального проставления даты.
     */
    private suspend fun sendOne(entry: PendingMutationEntity): DrainStep {
        val stamp = session.current()
        try {
            when (entry.type) {
                MutationType.WATER -> {
                    val payload = json.decodeFromString<WaterPayload>(entry.payload)
                    val plantId = requireNotNull(entry.plantId)
                    val server = api.updatePlant(
                        plantId,
                        PatchPlantDto(lastWateredDate = Patch.Value(payload.lastWateredDate)),
                    )
                    ensureCurrent(stamp)
                    confirmWater(entry, server)
                }
                MutationType.WATER_ALL -> {
                    val payload = json.decodeFromString<WaterAllPayload>(entry.payload)
                    api.waterAll(payload.plantIds, payload.lastWateredDate)
                    ensureCurrent(stamp)
                    wateredHere.value = true
                    db.store().dropPending(entry.id)
                }
                MutationType.ADD -> {
                    val body = json.decodeFromString<InsertPlantDto>(entry.payload)
                    val localId = requireNotNull(entry.plantId)
                    val server = api.addPlant(body, idempotencyKey = localId)
                    ensureCurrent(stamp)
                    // Same order as the queued add: the map learns the new id before the row moves under it.
                    recordRename(localId, server.id)
                    db.store().replacePlantDropPending(localId, server.toEntity(), entry.id)
                }
                MutationType.UPDATE -> {
                    val patch = json.decodeFromString<PatchPlantDto>(entry.payload)
                    val plantId = requireNotNull(entry.plantId)
                    val server = api.updatePlant(plantId, patch)
                    ensureCurrent(stamp)
                    if (isWatering(entry)) wateredHere.value = true
                    db.store().replacePlantDropPending(plantId, server.toEntity(), entry.id)
                }
                MutationType.DELETE -> {
                    val plantId = requireNotNull(entry.plantId)
                    api.deletePlant(plantId)
                    ensureCurrent(stamp)
                    db.store().dropPending(entry.id)
                }
                MutationType.DELETE_EVENT -> {
                    val payload = json.decodeFromString<DeleteEventPayload>(entry.payload)
                    val plantId = requireNotNull(entry.plantId)
                    val server = deleteEventOnServer(plantId, payload.event.id)
                    ensureCurrent(stamp)
                    confirmEntryDelete(plantId, entry, server)
                }
                MutationType.POSTPONE -> {
                    val payload = json.decodeFromString<PostponePayload>(entry.payload)
                    val plantId = requireNotNull(entry.plantId)
                    val server = api.postponePlant(plantId, payload.toRequest())
                    ensureCurrent(stamp)
                    confirmPostpone(plantId, entry, server)
                }
                else -> rollback(entry)
            }
            return DrainStep.Done
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            if (keepForReplay(error)) return DrainStep.Held(error)
            return try {
                rollback(entry)
                DrainStep.Rejected(error)
            } catch (rollbackError: Throwable) {
                if (rollbackError is CancellationException) throw rollbackError
                // Наружу идёт rollbackError: причина отказа едет на нём, а не наоборот.
                attachSuppressed(rollbackError, error)
                DrainStep.Held(rollbackError)
            }
        }
    }

    /** Сеть/таймаут — ответ не подтверждён. HTTP-отказ — подтверждённый провал. */
    private fun keepForReplay(error: Throwable): Boolean = isHeldForReplay(error)

    /**
     * [Throwable.addSuppressed], кроме общих data object [ApiError]: они одни на всё приложение,
     * и suppressed копились бы на них от случая к случаю. Тип ошибки для вызывающего не меняется.
     */
    private fun attachSuppressed(target: Throwable, extra: Throwable) {
        if (target === ApiError.Unauthorized || target === ApiError.Network || target === ApiError.Timeout) return
        target.addSuppressed(extra)
    }
}

/**
 * Правило очереди M4: Network/Timeout — ответ не подтверждён, строка журнала
 * остаётся и досылается после подключения; HTTP-отказ (4xx/5xx) —
 * подтверждённый провал, снимок откатывается и журнал снимается.
 *
 * Единый источник для репозитория (`keepForReplay`) и UI (ветка
 * `deleteFailureBranch`, VAL-DETAIL-004): экран обязан говорить об очереди
 * ровно тогда, когда очередь действительно хранит мутацию.
 */
public fun isHeldForReplay(error: Throwable): Boolean =
    error is ApiError.Network || error is ApiError.Timeout

/** Result of a save that may wait in the offline journal. */
public sealed interface SaveOutcome {
    /** The server confirmed the save. */
    public data class Saved(public val plant: PlantDto) : SaveOutcome

    /** No connection: the journal holds the save under [plantId] until replay. */
    public data class Queued(public val plantId: String) : SaveOutcome
}

/** Шаг разбора одной журнальной строки. Снаружи репозитория не виден. */
private sealed class DrainStep {
    data object Done : DrainStep()

    data class Held(val cause: Throwable) : DrainStep()

    data class Rejected(val cause: Throwable) : DrainStep()
}

/** Полив в [today]: дата меняется, snooze снимается, только если дата сдвинулась вперёд (правило сервера). */
internal fun site.xmpp.greenthumb.core.storage.PlantEntity.watered(today: String) =
    copy(lastWateredDate = today, snoozedUntil = snoozeAfterWatering(lastWateredDate, today, snoozedUntil))

/** Правило сервера: snoozed_until = on + days. */
internal fun postponeUntil(payload: PostponePayload): String =
    kotlinx.datetime.LocalDate.parse(payload.on).plus(payload.days, kotlinx.datetime.DateTimeUnit.DAY).toString()

internal fun PostponePayload.toRequest(): PostponeRequest = PostponeRequest(days = days, soilMoist = soilMoist, on = on)

/** Часы репозитория. Прод — системные; тесты подставляют свои. */
public class PlantClocks(
    public val nowMillis: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    public val zone: kotlinx.datetime.TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault(),
) {
    public fun today(): kotlinx.datetime.LocalDate =
        Instant.fromEpochMilliseconds(nowMillis()).toLocalDateTime(zone).date

    public fun todayString(): String = today().toString()

    /** The seasonal rule for [mode] in this clock's zone (the device zone in production). */
    public fun season(mode: SeasonMode, latitudes: TzLatitudes): SeasonContext =
        SeasonContext(mode, zone.id, latitudes)
}

@OptIn(ExperimentalUuidApi::class)
public fun newMutationId(): String = Uuid.random().toString()

/** Открыть репозиторий на per-user файле [PlantDatabases]. */
public fun interface PlantRepositoryOpener {
    public fun open(userId: String): PlantRepository
}

public fun PlantDatabases.openerFor(
    api: GreenThumbApi,
    session: AccountSession,
): PlantRepositoryOpener =
    PlantRepositoryOpener { userId ->
        PlantRepository(
            userId = userId,
            db = open(userId),
            api = api,
            deleteFiles = { id -> delete(id) },
            session = session,
        )
    }

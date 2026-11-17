package site.xmpp.greenthumb.data

/**
 * Координатор обновления дашборда (первый показ, восстановление сети, возврат в приложение).
 * Обновление идёт через [PlantRepository.replayThenRefresh]: журнал раньше GET. Возврат в
 * приложение с непустым журналом идёт на сервер и в окне свежести.
 * [refresh] координатора не должен звать координатор повторно, поэтому досылка — внутри лямбды,
 * а не отдельным триггером.
 *
 * @param onSynced выполняется после успешного обновления (экран гасит полоску ошибки).
 */
public fun dashboardRefreshCoordinator(
    repo: PlantRepository,
    nowMillis: () -> Long,
    onSynced: suspend () -> Unit = {},
): RefreshCoordinator = RefreshCoordinator(
    syncMeta = SyncMetaSource { repo.lastSyncedAtMillis() },
    nowMillis = nowMillis,
    hasPendingWrites = { repo.hasPendingWrites() },
    refresh = {
        repo.replayThenRefresh()
        onSynced()
    },
)

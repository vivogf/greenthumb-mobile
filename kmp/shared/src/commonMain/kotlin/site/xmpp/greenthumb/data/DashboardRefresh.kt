package site.xmpp.greenthumb.data

/**
 * Координатор обновления дашборда (первый показ, восстановление сети, возврат в приложение).
 * Первый показ и восстановление сети только читают сервер ([PlantRepository.refresh]): журнал перед
 * ними уже досылает сам экран. Возврат в приложение идёт через [PlantRepository.replayThenRefresh]
 * (журнал раньше GET) и с непустым журналом обходит окно свежести.
 * Лямбды координатора не должны звать координатор повторно, поэтому досылка — внутри лямбды,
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
    resumeRefresh = {
        repo.replayThenRefresh()
        onSynced()
    },
    refresh = {
        repo.refresh()
        onSynced()
    },
)

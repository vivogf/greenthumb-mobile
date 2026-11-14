package site.xmpp.greenthumb.core.platform

/** iOS placeholder until m1-auth-flows: no password-manager bridge, manual key paths only. */
private object IosUnsupportedRecoveryKeyVault : RecoveryKeyVault {
    override val isSupported: Boolean = false

    override suspend fun save(userId: String, recoveryKey: String): VaultSaveResult = VaultSaveResult.Unsupported

    override suspend fun get(): VaultGetResult = VaultGetResult.Unsupported
}

/** iOS placeholder until m1-auth-flows: see [IosUnsupportedRecoveryKeyVault]. */
public actual fun platformRecoveryKeyVault(): RecoveryKeyVault = IosUnsupportedRecoveryKeyVault

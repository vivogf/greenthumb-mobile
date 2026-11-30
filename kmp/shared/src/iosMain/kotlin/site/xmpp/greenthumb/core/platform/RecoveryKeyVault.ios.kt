package site.xmpp.greenthumb.core.platform

/**
 * iOS has no password-manager bridge: saving needs Associated Domains and the paid Apple account.
 * The UI then shows the "no password manager" note instead of the save button, hides "Sign in
 * with saved key", and copying the key or its QR stays the way to keep it.
 */
private object IosUnsupportedRecoveryKeyVault : RecoveryKeyVault {
    override val isSupported: Boolean = false

    override suspend fun save(userId: String, recoveryKey: String): VaultSaveResult = VaultSaveResult.Unsupported

    override suspend fun get(): VaultGetResult = VaultGetResult.Unsupported
}

public actual fun platformRecoveryKeyVault(): RecoveryKeyVault = IosUnsupportedRecoveryKeyVault

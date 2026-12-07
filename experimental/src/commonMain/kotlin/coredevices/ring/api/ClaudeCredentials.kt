package coredevices.ring.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Platform secure storage for the user's Claude API key (iOS: Keychain, this device only). */
interface ClaudeKeyStorage {
    fun read(): String?
    fun write(key: String)
    fun clear()
}

expect fun platformClaudeKeyStorage(): ClaudeKeyStorage

/**
 * The user's own Claude API key. Jot has no backend: each user brings a key from
 * platform.claude.com and is billed for their own usage.
 */
class ClaudeCredentials(private val storage: ClaudeKeyStorage) {
    private val _apiKey = MutableStateFlow(runCatching { storage.read() }.getOrNull()?.takeIf { it.isNotBlank() })
    val apiKey: StateFlow<String?> = _apiKey.asStateFlow()

    fun save(key: String) {
        val trimmed = key.trim()
        if (trimmed.isEmpty()) {
            clear()
            return
        }
        storage.write(trimmed)
        _apiKey.value = trimmed
    }

    fun clear() {
        storage.clear()
        _apiKey.value = null
    }
}

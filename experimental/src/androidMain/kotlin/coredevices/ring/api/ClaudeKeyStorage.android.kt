package coredevices.ring.api

// Jot ships on iOS only; Android keeps the key in memory so the module still builds and tests run.
actual fun platformClaudeKeyStorage(): ClaudeKeyStorage = object : ClaudeKeyStorage {
    private var key: String? = null
    override fun read(): String? = key
    override fun write(key: String) {
        this.key = key
    }
    override fun clear() {
        key = null
    }
}

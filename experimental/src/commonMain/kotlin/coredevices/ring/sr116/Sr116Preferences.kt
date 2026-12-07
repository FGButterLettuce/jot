package coredevices.ring.sr116

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Sr116SavedRing(val identifier: String, val name: String)

class Sr116Preferences(private val settings: Settings) {
    private companion object {
        const val ID_KEY = "sr116_ring_identifier"
        const val NAME_KEY = "sr116_ring_name"
    }

    private val _ring = MutableStateFlow(load())
    val ring: StateFlow<Sr116SavedRing?> = _ring.asStateFlow()

    fun save(ring: Sr116SavedRing) {
        settings.putString(ID_KEY, ring.identifier)
        settings.putString(NAME_KEY, ring.name)
        _ring.value = ring
    }

    fun clear() {
        settings.remove(ID_KEY)
        settings.remove(NAME_KEY)
        _ring.value = null
    }

    private fun load(): Sr116SavedRing? {
        val id = settings.getStringOrNull(ID_KEY) ?: return null
        return Sr116SavedRing(id, settings.getStringOrNull(NAME_KEY) ?: id)
    }
}

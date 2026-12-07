@file:Suppress("CAST_NEVER_SUCCEEDS")

package coredevices.ring.api

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFAutorelease
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class KeychainClaudeKeyStorage : ClaudeKeyStorage {
    override fun read(): String? = memScoped {
        val query = baseQuery()
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        if (status == errSecItemNotFound) return null
        check(status == errSecSuccess) { "Keychain read failed: $status" }
        val data = CFBridgingRelease(result.value) as? NSData ?: return null
        return NSString.create(data = data, encoding = NSUTF8StringEncoding) as? String
    }

    override fun write(key: String) {
        val data = (key as NSString).dataUsingEncoding(NSUTF8StringEncoding)
            ?: throw IllegalStateException("Failed to encode key")
        val query = baseQuery()
        val update = CFDictionaryCreateMutable(null, 1, null, null).also { dict ->
            CFDictionarySetValue(dict, kSecValueData, CFBridgingRetain(data))
            CFAutorelease(dict)
        }
        val updateStatus = SecItemUpdate(query, update)
        if (updateStatus == errSecItemNotFound) {
            CFDictionarySetValue(query, kSecValueData, CFBridgingRetain(data))
            CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            val addStatus = SecItemAdd(query, null)
            check(addStatus == errSecSuccess) { "Keychain add failed: $addStatus" }
        } else {
            check(updateStatus == errSecSuccess) { "Keychain update failed: $updateStatus" }
        }
    }

    override fun clear() {
        SecItemDelete(baseQuery())
    }

    private fun baseQuery() = CFDictionaryCreateMutable(null, 4, null, null).also { dict ->
        CFDictionarySetValue(dict, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(dict, kSecAttrService, CFBridgingRetain(SERVICE))
        CFDictionarySetValue(dict, kSecAttrAccount, CFBridgingRetain(ACCOUNT))
        CFAutorelease(dict)
    }

    private companion object {
        const val SERVICE = "jot.claude"
        const val ACCOUNT = "api_key"
    }
}

actual fun platformClaudeKeyStorage(): ClaudeKeyStorage = KeychainClaudeKeyStorage()

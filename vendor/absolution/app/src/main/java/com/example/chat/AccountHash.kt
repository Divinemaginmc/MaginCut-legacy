package com.example.chat

import java.security.MessageDigest

/**
 * Short one-way hash of a Google account uid. It's published on chat user cards so Discover Users
 * (which knows account uids) can show someone's abs_ chat id, without exposing the uid itself.
 */
object AccountHash {
    fun of(accountUid: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("absolution:$accountUid".toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}

package com.example.devicecare

import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale

/** Pure, bounded helpers. No file, network, or Android permissions. */
internal object DevGuardPolicy {
    const val MAX_ENTRIES = 200
    const val MAX_FILE_BYTES = 256 * 1024
    const val MAX_TOTAL_BYTES = 2 * 1024 * 1024
    private val protected = listOf("secret", "credential", "token", "password", "key", "lock",
        "checkpoint", "worker", "venv", "langgraph", "drive", "sync", "backup", "quarantine",
        "android", "git", "config", "claim", "receipt", "ghcr", "render", "auth", "env", "pem",
        "keystore", "certificate", "firebase", "ssh", "account", "private")
    private val extensions = setOf("kt", "java", "py", "ts", "tsx", "js", "rs", "md", "txt")
    fun protectedName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return name.isBlank() || name.length > 255 || name.startsWith(".") ||
            name.any { it.isISOControl() || it == '/' || it == '\\' || it == ':' } ||
            protected.any { lower.contains(it) }
    }
    fun eligible(name: String): Boolean =
        !protectedName(name) && name.substringAfterLast('.', "").lowercase(Locale.ROOT) in extensions
    fun workspaceIdAllowed(id: String): Boolean {
        val volume = id.substringBefore(':')
        val relative = id.substringAfter(':', "")
        return (volume == "primary" || Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}").matches(volume)) &&
            relative.isNotEmpty() && relative.split('/').none(::protectedName)
    }
    fun directChild(parent: String, child: String, name: String): Boolean =
        workspaceIdAllowed(parent) && !protectedName(name) && child == "$parent/$name"

    /** A digest is an observation, not a signature, malware verdict, or authorization. */
    fun digest(input: InputStream, expected: Long, remaining: Int, check: () -> Unit): ByteArray {
        require(expected in 0..MAX_FILE_BYTES.toLong() && expected <= remaining)
        val hash = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(8192)
        var read = 0L
        while (read < expected) {
            check()
            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), expected - read).toInt())
            require(n > 0) { "INCOMPLETE" }
            read += n
            hash.update(buffer, 0, n)
        }
        check()
        require(input.read() == -1) { "SIZE_CHANGED" }
        return hash.digest()
    }
    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
}

package me.freepps.tile.util

import java.security.MessageDigest
import java.util.Base64
import me.freepps.tile.util.ModuleConfigExporter.ExportFailure
import me.freepps.tile.util.ModuleConfigExporter.ModuleSnapshot

/**
 * 任务、地点定义和出差模式整体核对。自动收集的地址单独记录，仅允许新增。
 * 严格校验的地址属于地点定义。行号只在地点定义与顺序均相同时才参与比较。
 */
internal fun ModuleSnapshot.calculateSyncStamp(): String {
    val learned = sortedSetOf<String>()
    val places = placesRaw.lineSequence().filter { it.isNotEmpty() }.mapIndexed { index, row ->
        val fields = row.split('|')
        if (fields.size == 5 && fields[4] == "0") {
            fields[3].split(',').filter { it.isNotBlank() }.forEach {
                learned.add("$index:${it.trim().lowercase()}")
            }
            "${fields[0]}|${fields[1]}|${fields[2]}||0"
        } else row
    }.joinToString("\n")
    // manual_protect 由模块维护。缺少设置文件时，出差模式默认为关闭。
    val settings = settingsRaw.lineSequence()
        .filterNot { it.isBlank() || it.startsWith("manual_protect=") }
        .joinToString("\n").ifEmpty { "travel_mode=0" }
    val digest = MessageDigest.getInstance("SHA-256")
    for (body in listOf(tasksRaw.trimEnd('\r', '\n'), places, settings)) {
        digest.update("${body.length}:".toByteArray())
        digest.update(body.toByteArray())
    }
    return buildString {
        append(Base64.getEncoder().encodeToString(digest.digest()))
        learned.forEach { append('\n').append(it) }
    }
}

/** 已确认的模块内容与最后一次可能成功但未收到回执的写入。 */
internal class ConfigSyncGuard(private val confirmed: String?, private val attempted: String?) {
    fun needsWrite(current: ModuleSnapshot, desired: ModuleSnapshot): Boolean {
        val actual = current.syncStamp
        if (actual == desired.syncStamp) return false
        if (confirmed == null && !current.hasContent) return true
        if (compatible(confirmed, actual) || compatible(attempted, actual)) return true
        throw ExportFailure("模块配置已被其他端修改，已保留本地修改并暂停同步，请核对两端配置", retryable = false)
    }

    /** 旧版 apply-all 不支持预期版本，发送前复读一次完整内容（包括手动保护时长）。 */
    fun verifyLegacySnapshot(current: ModuleSnapshot, read: () -> Result<ModuleSnapshot>) {
        if (current.version != null) return
        val latest = read().getOrElse { throw ExportFailure("提交前无法复核旧版模块配置") }
        if (current != latest) throw ExportFailure("旧版模块配置已变化，将重新核对")
    }

    private fun compatible(base: String?, actual: String): Boolean {
        if (base == null) return false
        if (base == actual) return true
        if (base.substringBefore('\n') != actual.substringBefore('\n')) return false
        val addresses = actual.lineSequence().drop(1).toHashSet()
        return base.lineSequence().drop(1).all { it in addresses }
    }
}

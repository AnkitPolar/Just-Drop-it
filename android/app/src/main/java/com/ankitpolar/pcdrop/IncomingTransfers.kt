package com.ankitpolar.pcdrop

import org.json.JSONObject
import java.util.UUID

data class IncomingFile(val name: String, val size: Long) {
    var skip = false
}

class IncomingTransfers {
    private data class Request(
        val id: String, val ip: String, val files: MutableList<IncomingFile>,
        var status: String, var updated: Long, val active: MutableSet<String> = mutableSetOf()
    )

    private val cancelled = mutableSetOf<Pair<String, String>>()
    @Synchronized fun cancelled(id: String, ip: String, name: String): Boolean =
        requests[id]?.let { it.ip == ip && (it.status == "cancelled" || (id to name) in cancelled) } ?: false

    @Synchronized fun complete(id: String) {
        if (requests[id]?.files?.isEmpty() == true && cancelled.none { it.first == id }) requests.remove(id)
    }

    private val requests = mutableMapOf<String, Request>()

    @Synchronized
    fun request(ip: String, data: JSONObject): Pair<String, List<IncomingFile>> {
        val now = System.nanoTime()
        requests.entries.removeAll {
            val seconds = (now - it.value.updated) / 1_000_000_000
            seconds > if (it.value.status == "approved" && it.value.files.isNotEmpty()) 7200 else 120
        }
        cancelled.removeAll { it.first !in requests }
        check(requests.size < 64 && requests.values.none { it.status == "pending" }) {
            "Another request is waiting for approval"
        }
        val entries = data.getJSONArray("files")
        require(entries.length() in 1..5000)
        val files = (0 until entries.length()).map {
            val item = entries.getJSONObject(it)
            val file = IncomingFile(item.getString("name"), item.getLong("size"))
            require(file.size >= 0 && file.name.isNotBlank() && file.name.none { c -> c.isISOControl() })
            file
        }
        val id = UUID.randomUUID().toString()
        requests[id] = Request(id, ip, files.toMutableList(), "pending", now)
        return id to files
    }

    @Synchronized
    fun decide(id: String, accepted: Boolean) {
        val req = requests[id] ?: return
        if (req.status == "pending") req.status = if (accepted) "approved" else "rejected"
    }

    @Synchronized
    fun status(id: String, ip: String): String {
        val req = requests[id]?.takeIf { it.ip == ip } ?: return "unknown"
        val elapsed = (System.nanoTime() - req.updated) / 1_000_000_000
        if (elapsed > if (req.status == "approved") 7200 else 120) {
            requests.remove(id)
            return "cancelled"
        }
        return req.status
    }

    @Synchronized
    fun claim(id: String, ip: String, file: IncomingFile): Boolean {
        if (status(id, ip) != "approved") return false
        val req = requests.getValue(id)
        if (!req.files.remove(file)) return false
        req.active.add(file.name)
        req.updated = System.nanoTime()
        return true
    }

    @Synchronized
    fun cancel(id: String, ip: String, name: String?) {
        val req = requests[id]?.takeIf { it.ip == ip } ?: return
        if (name != null) {
            if (req.files.any { it.name == name } || name in req.active) cancelled.add(id to name)
            req.files.removeAll { it.name == name }
            req.active.remove(name)
            req.updated = System.nanoTime()
        }
        if (name == null || (req.files.isEmpty() && req.active.isEmpty())) req.status = "cancelled"
    }
}

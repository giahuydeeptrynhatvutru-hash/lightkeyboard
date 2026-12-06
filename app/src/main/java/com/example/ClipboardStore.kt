package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class ClipboardStore(private val context: Context) {

    data class ClipItem(
        val text: String,
        var pinned: Boolean,
        val timestamp: Long
    )

    companion object {
        private const val MAX_UNPINNED_CLIPS = 30
    }

    val items = mutableListOf<ClipItem>()

    fun load() {
        items.clear()
        val json = KeyboardPrefs.prefs(context)
            .getString(KeyboardPrefs.KEY_CLIPBOARD_ITEMS, null) ?: return
        try {
            val arr = JSONArray(json)
            val pinnedList = mutableListOf<ClipItem>()
            val unpinnedList = mutableListOf<ClipItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val text = obj.optString("text", "")
                if (text.isEmpty()) continue
                val pinned = obj.optBoolean("pinned", false)
                val ts = obj.optLong("timestamp", 0L)
                val item = ClipItem(text, pinned, ts)
                if (pinned) pinnedList.add(item) else unpinnedList.add(item)
            }
            items.addAll(pinnedList)
            items.addAll(unpinnedList.take(MAX_UNPINNED_CLIPS))
        } catch (_: Exception) {
        }
    }

    fun add(text: String): Boolean {
        if (text.isEmpty()) return false
        val existingIndex = items.indexOfFirst { it.text == text }
        if (existingIndex >= 0) {
            if (items[existingIndex].pinned) return false
            items.removeAt(existingIndex)
        }

        val newItem = ClipItem(text = text, pinned = false, timestamp = System.currentTimeMillis())
        val firstUnpinned = items.indexOfFirst { !it.pinned }
        if (firstUnpinned == -1) {
            items.add(newItem)
        } else {
            items.add(firstUnpinned, newItem)
        }

        trimUnpinned()
        save()
        return true
    }

    fun togglePin(index: Int) {
        if (index !in items.indices) return
        val item = items.removeAt(index)
        item.pinned = !item.pinned
        if (item.pinned) {
            items.add(0, item)
        } else {
            val firstUnpinned = items.indexOfFirst { !it.pinned }
            if (firstUnpinned == -1) items.add(item) else items.add(firstUnpinned, item)
            trimUnpinned()
        }
        save()
    }

    fun deleteAt(index: Int) {
        if (index !in items.indices) return
        items.removeAt(index)
        save()
    }

    private fun trimUnpinned() {
        var unpinnedCount = items.count { !it.pinned }
        while (unpinnedCount > MAX_UNPINNED_CLIPS) {
            val lastUnpinnedIdx = items.indexOfLast { !it.pinned }
            if (lastUnpinnedIdx >= 0) {
                items.removeAt(lastUnpinnedIdx)
                unpinnedCount--
            } else {
                break
            }
        }
    }

    private fun save() {
        val arr = JSONArray()
        for (item in items) {
            val obj = JSONObject().apply {
                put("text", item.text)
                put("pinned", item.pinned)
                put("timestamp", item.timestamp)
            }
            arr.put(obj)
        }
        KeyboardPrefs.prefs(context).edit()
            .putString(KeyboardPrefs.KEY_CLIPBOARD_ITEMS, arr.toString())
            .apply()
    }
}

package app.teledrive

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Folder(
    val id: String,
    val name: String,
    val parentId: String
)

object FolderStore {
    private const val PREF = "td_folders"
    private const val KEY_FOLDERS = "folders_json"
    private const val KEY_MAP = "file_map_json"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun listAll(ctx: Context): MutableList<Folder> {
        val raw = prefs(ctx).getString(KEY_FOLDERS, "[]") ?: "[]"
        val out = mutableListOf<Folder>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id")
                val name = o.optString("name")
                val parentId = o.optString("parentId", "")
                if (id.isNotEmpty() && name.isNotEmpty()) {
                    out.add(Folder(id, name, parentId))
                }
            }
        }
        return out
    }

    private fun saveFolders(ctx: Context, list: List<Folder>) {
        val arr = JSONArray()
        for (f in list) {
            arr.put(
                JSONObject()
                    .put("id", f.id)
                    .put("name", f.name)
                    .put("parentId", f.parentId)
            )
        }
        prefs(ctx).edit().putString(KEY_FOLDERS, arr.toString()).commit()
    }

    fun getMap(ctx: Context): MutableMap<String, String> {
        val raw = prefs(ctx).getString(KEY_MAP, "{}") ?: "{}"
        val out = mutableMapOf<String, String>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "")
                if (v.isNotEmpty()) out[k] = v
            }
        }
        return out
    }

    private fun saveMap(ctx: Context, map: Map<String, String>) {
        val obj = JSONObject()
        for ((k, v) in map) {
            if (v.isNotEmpty()) obj.put(k, v)
        }
        prefs(ctx).edit().putString(KEY_MAP, obj.toString()).commit()
    }

    fun listChildren(ctx: Context, parentId: String): List<Folder> =
        listAll(ctx).filter { it.parentId == parentId }.sortedBy { it.name.lowercase() }

    fun getFolder(ctx: Context, id: String): Folder? =
        if (id.isEmpty()) null else listAll(ctx).firstOrNull { it.id == id }

    fun create(ctx: Context, name: String, parentId: String = ""): Folder {
        val clean = name.trim().ifEmpty { "مجلد جديد" }
        val list = listAll(ctx)
        val existing = list.firstOrNull { it.parentId == parentId && it.name.equals(clean, ignoreCase = true) }
        if (existing != null) return existing
        val folder = Folder("f_" + UUID.randomUUID().toString().take(8), clean, parentId)
        list.add(folder)
        saveFolders(ctx, list)
        return folder
    }

    fun rename(ctx: Context, id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val list = listAll(ctx).map {
            if (it.id == id) it.copy(name = clean) else it
        }
        saveFolders(ctx, list)
    }

    /** يحذف المجلد ومجلداته الفرعية ويعيد الملفات الموجودة بداخله إلى المجلد الأب (بدون حذفها من تيليغرام). */
    fun delete(ctx: Context, id: String) {
        val all = listAll(ctx)
        val target = all.firstOrNull { it.id == id } ?: return
        val toRemove = mutableSetOf<String>()
        fun collect(fid: String) {
            if (!toRemove.add(fid)) return
            for (c in all) {
                if (c.parentId == fid) collect(c.id)
            }
        }
        collect(id)
        saveFolders(ctx, all.filterNot { it.id in toRemove })

        val map = getMap(ctx)
        var changed = false
        for ((k, v) in map.toList()) {
            if (v in toRemove) {
                if (target.parentId.isEmpty()) map.remove(k) else map[k] = target.parentId
                changed = true
            }
        }
        if (changed) saveMap(ctx, map)
    }

    fun moveFile(ctx: Context, itemId: String, folderId: String) {
        val map = getMap(ctx)
        if (folderId.isEmpty()) map.remove(itemId) else map[itemId] = folderId
        saveMap(ctx, map)
    }

    fun folderOf(ctx: Context, itemId: String): String {
        val map = getMap(ctx)
        val fid = map[itemId] ?: return ""
        return if (getFolder(ctx, fid) != null) fid else ""
    }

    fun pathString(ctx: Context, folderId: String): String {
        if (folderId.isEmpty()) return "الرئيسية"
        val all = listAll(ctx).associateBy { it.id }
        val parts = mutableListOf<String>()
        var cur: String? = folderId
        var guard = 0
        while (!cur.isNullOrEmpty() && guard < 20) {
            val f = all[cur] ?: break
            parts.add(f.name)
            cur = f.parentId
            guard++
        }
        parts.reverse()
        return if (parts.isEmpty()) "الرئيسية" else "الرئيسية / " + parts.joinToString(" / ")
    }

    fun countFilesIn(ctx: Context, folderId: String, allItems: List<Item>): Int {
        val map = getMap(ctx)
        return allItems.count { (map[it.id] ?: "") == folderId }
    }

    fun countSubfoldersIn(ctx: Context, folderId: String): Int =
        listChildren(ctx, folderId).size

    /** ينشئ سلسلة مجلدات مثل "الدراسة/الكيمياء" ويعيد معرّف المجلد الأخير. */
    fun findOrCreateByPath(ctx: Context, path: String): String {
        val segments = path.split("/", "\\")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "الرئيسية" }
        if (segments.isEmpty()) return ""
        var parent = ""
        for (seg in segments) {
            val f = create(ctx, seg, parent)
            parent = f.id
        }
        return parent
    }

    private const val KEY_NAMES = "file_names_json"

    fun displayNameOf(ctx: Context, item: Item): String {
        val raw = prefs(ctx).getString(KEY_NAMES, "{}") ?: "{}"
        return runCatching {
            val v = JSONObject(raw).optString(item.id, "").trim()
            v.ifEmpty { item.name }
        }.getOrDefault(item.name)
    }

    fun renameFileDisplay(ctx: Context, itemId: String, newName: String) {
        val clean = newName.trim()
        val raw = prefs(ctx).getString(KEY_NAMES, "{}") ?: "{}"
        val obj = runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
        if (clean.isEmpty()) obj.remove(itemId) else obj.put(itemId, clean)
        prefs(ctx).edit().putString(KEY_NAMES, obj.toString()).commit()
    }
}

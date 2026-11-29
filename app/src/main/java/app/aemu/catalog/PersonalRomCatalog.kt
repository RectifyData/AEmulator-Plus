package app.aemu.catalog

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object PersonalRomCatalog {
    fun valid(url: String): String? = CatalogUrls.valid(url)?.takeIf { it.startsWith("https://", ignoreCase = true) }
    fun load(ctx: Context): List<CatalogRom> = runCatching {
        val a = JSONArray(ctx.getSharedPreferences("personal_rom_catalog", Context.MODE_PRIVATE).getString("entries", "[]") ?: "[]")
        (0 until a.length().coerceAtMost(500)).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = valid(o.optString("url")) ?: return@mapNotNull null
            CatalogRom(name, "", "", -1, o.optString("notes"), url)
        }
    }.getOrDefault(emptyList())
    fun save(ctx: Context, entries: List<CatalogRom>) {
        val a = JSONArray()
        entries.take(500).forEach { r -> a.put(JSONObject().put("name", r.device).put("url", r.url).put("notes", r.comment)) }
        ctx.getSharedPreferences("personal_rom_catalog", Context.MODE_PRIVATE).edit().putString("entries", a.toString()).apply()
    }
}

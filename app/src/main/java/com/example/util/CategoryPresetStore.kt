package com.example.util

import android.content.Context
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

object CategoryPresetStore {

    private const val PREFS_NAME = "kasirku_category_prefs"
    private const val KEY_PRESETS_JSON = "category_presets_json"

    val DEFAULT_CATEGORIES: List<String> = listOf(
        "Minuman",
        "Makanan",
        "Snack",
        "Sembako",
        "Lainnya",
    )

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val listType = Types.newParameterizedType(List::class.java, String::class.java)
    private val listAdapter = moshi.adapter<List<String>>(listType)

    fun load(context: Context): List<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PRESETS_JSON, null)
        return deserialize(raw)
    }

    fun save(context: Context, categories: List<String>): List<String> {
        val sanitized = sanitize(categories)
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PRESETS_JSON, serialize(sanitized)).apply()
        return sanitized
    }

    fun reset(context: Context): List<String> = save(context, DEFAULT_CATEGORIES)

    internal fun sanitize(categories: List<String>): List<String> {
        val seen = LinkedHashMap<String, String>()
        for (raw in categories) {
            val clean = raw.trim().take(40)
            if (clean.isNotEmpty()) {
                val key = clean.lowercase()
                if (!seen.containsKey(key)) {
                    seen[key] = clean
                }
            }
        }
        return if (seen.isEmpty()) DEFAULT_CATEGORIES else seen.values.toList()
    }

    internal fun renameCategory(
        categories: List<String>,
        oldName: String,
        newName: String,
    ): List<String> {
        val cleanNew = newName.trim().take(40)
        if (cleanNew.isEmpty()) return categories
        val replaced = categories.map { current ->
            if (current.equals(oldName, ignoreCase = true)) cleanNew else current
        }
        return sanitize(replaced)
    }

    internal fun addCategory(
        categories: List<String>,
        newName: String,
    ): List<String> {
        val clean = newName.trim().take(40)
        if (clean.isEmpty()) return categories
        return sanitize(categories + clean)
    }

    internal fun removeCategory(
        categories: List<String>,
        targetName: String,
    ): List<String> {
        val remaining = categories.filterNot { it.equals(targetName, ignoreCase = true) }
        return if (remaining.isEmpty()) categories else sanitize(remaining)
    }

    internal fun serialize(categories: List<String>): String =
        listAdapter.toJson(sanitize(categories))

    internal fun deserialize(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return DEFAULT_CATEGORIES
        val parsed = runCatching { listAdapter.fromJson(raw) }.getOrNull()
        return if (parsed.isNullOrEmpty()) DEFAULT_CATEGORIES else sanitize(parsed)
    }
}

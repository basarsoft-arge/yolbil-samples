package com.basarsoft.connectedyolbil.screens.map.navigation

// Harita üzerindeki araç/ikon seçimini kalıcı tercihler üzerinden yönetir.

import com.basarsoft.connectedyolbil.screens.map.logic.*


import android.content.Context
import androidx.annotation.RawRes
import com.basarsoft.connectedyolbil.R

object IconPrefs {
    private const val PREFS = "ui_prefs"
    private const val KEY = "blue_dot_icon_type"
    private const val KEY_CUSTOM_MODEL_PATH = "custom_model_path"
    private const val KEY_CUSTOM_MODEL_ID = "custom_model_id"
    private const val KEY_CUSTOM_MODEL_SCALE = "custom_model_scale"

    const val TYPE_CAR = 0
    const val TYPE_TRUCK = 1
    const val TYPE_WALK = 2
    const val TYPE_CUSTOM = 1000

    fun hasValue(ctx: Context): Boolean =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY)

    fun get(ctx: Context): Int {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!sp.contains(KEY)) return TYPE_WALK // ✅ ilk kurulum: yaya
        return sp.getInt(KEY, TYPE_WALK)
    }

    fun set(ctx: Context, value: Int) {
        val editor = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY, value)
        if (value != TYPE_CUSTOM) {
            editor.remove(KEY_CUSTOM_MODEL_ID)
            editor.remove(KEY_CUSTOM_MODEL_PATH)
            editor.remove(KEY_CUSTOM_MODEL_SCALE)
        }
        editor.apply()
    }

    fun setCustomModel(ctx: Context, modelId: String, filePath: String, scale: Float?) {
        val editor = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY, TYPE_CUSTOM)
            .putString(KEY_CUSTOM_MODEL_ID, modelId)
            .putString(KEY_CUSTOM_MODEL_PATH, filePath)
        if (scale != null) {
            editor.putFloat(KEY_CUSTOM_MODEL_SCALE, scale)
        } else {
            editor.remove(KEY_CUSTOM_MODEL_SCALE)
        }
        editor.apply()
    }

    fun getCustomModelPath(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CUSTOM_MODEL_PATH, null)

    fun getCustomModelId(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CUSTOM_MODEL_ID, null)

    fun getCustomModelScale(ctx: Context): Float? {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (sp.contains(KEY_CUSTOM_MODEL_SCALE)) sp.getFloat(KEY_CUSTOM_MODEL_SCALE, 0f) else null
    }

    fun isCustomSelection(selection: Int) = selection == TYPE_CUSTOM

    fun clearCustomModel(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CUSTOM_MODEL_ID)
            .remove(KEY_CUSTOM_MODEL_PATH)
            .remove(KEY_CUSTOM_MODEL_SCALE)
            .apply()
    }

    fun resIdFor(type: Int) = when (type) {
        TYPE_CAR -> R.drawable.caricon
        TYPE_TRUCK -> R.drawable.truckicon_white
        TYPE_CUSTOM -> R.drawable.caricon
        else -> R.drawable.icon
    }

    @RawRes
    fun modelResIdFor(type: Int): Int? = when (type) {
        TYPE_CAR -> R.raw.ferrari360
        TYPE_TRUCK -> R.raw.milktruck
        else -> null
    }

    fun modelScaleFor(type: Int): Float = when (type) {
        TYPE_CAR -> 1900f
        TYPE_TRUCK -> 66f
        TYPE_WALK -> 5f
        else -> 0.35f
    }
}

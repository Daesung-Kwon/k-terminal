package com.kterminal.app

import android.content.Context

/** 매물대 오버레이 ON/OFF. 기본 OFF, 사용자 선택은 SharedPreferences에 유지. */
object VolumeProfilePrefs {
    private const val PREFS = "kterm_prefs"
    private const val KEY_ON = "volume_profile_on"
    const val BIN_COUNT = 16

    fun isOn(context: Context): Boolean {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false)
    }

    fun setOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
    }

    fun extractCandlesJson(detailRaw: String): String? {
        return try {
            val arr = org.json.JSONObject(detailRaw).optJSONArray("candles") ?: return null
            if (arr.length() < 2) null else arr.toString()
        } catch (_: Throwable) {
            null
        }
    }

    /** 백그라운드 스레드에서만 호출. FFI 미가용·JSON 오류는 빈 프로필. */
    fun compute(candlesJson: String?): VolumeProfileParser.Profile {
        if (candlesJson.isNullOrEmpty()) return VolumeProfileParser.EMPTY
        return try {
            VolumeProfileParser.parse(CoreBridge.computeVolumeProfileJson(candlesJson, BIN_COUNT))
        } catch (_: Throwable) {
            VolumeProfileParser.EMPTY
        }
    }
}

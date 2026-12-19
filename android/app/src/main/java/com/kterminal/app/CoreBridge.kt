package com.kterminal.app

object CoreBridge {
    init {
        System.loadLibrary("kterm_core")
    }

    external fun fetchBoardsJson(): String
    external fun searchSymbolsJson(query: String): String
    external fun fetchDetailJson(symbol: String, range: String): String
    external fun evaluateAlertsJson(quotesJson: String, rulesJson: String, nowTs: Long): String
    external fun getPresetFeedJson(): String
}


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

    /** v1.2.2 기사 도입부 텍스트 미리보기 (백그라운드 스레드에서 호출) */
    external fun getArticlePreviewJson(url: String): String
}

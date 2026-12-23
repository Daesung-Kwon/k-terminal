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

    // v1.4.0 벤치마크 겹쳐보기 · ECO 마커 · 렌즈 한글화
    external fun computeBenchmarkOverlayJson(assetCandlesJson: String, benchCandlesJson: String, benchSymbol: String, benchLabel: String): String
    external fun benchmarkForSymbolJson(symbol: String): String
    external fun mapEcoMarkersJson(candlesJson: String, symbol: String): String
    external fun localizeIndicatorsJson(indicatorsJson: String): String
    external fun formatPresetUpdatedLabel(updatedAt: String): String
}

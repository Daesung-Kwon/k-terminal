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

    /**
     * 캔들 JSON 배열로 Volume Profile(매물대)을 계산한다.
     * binCount <= 0 이면 기본 16구간. 반환 JSON은 bins[].ratio 가 0.0..1.0.
     * 기존 fetchDetailJson 계약은 변경하지 않는다.
     */
    external fun computeVolumeProfileJson(candlesJson: String, binCount: Int): String
}

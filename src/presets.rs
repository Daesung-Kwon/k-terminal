use crate::models::{BoardKind, SourceKind, SymbolEntry};

// US Board (10)
pub const US_BOARD: &[SymbolEntry] = &[
    SymbolEntry { symbol: "TSLA", name_ko: "테슬라", chosung: "ㅌㅅㄹ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "NVDA", name_ko: "엔비디아", chosung: "ㄴㅂㄷㅇ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "AAPL", name_ko: "애플", chosung: "ㅇㅍ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "MSFT", name_ko: "마이크로소프트", chosung: "ㅁㅇㅋㄹㅅㅍㅌ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "PLTR", name_ko: "팔란티어", chosung: "ㅍㄹㅌㅇ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "AMZN", name_ko: "아마존", chosung: "ㅇㅁㅈ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "META", name_ko: "메타", chosung: "ㅁㅌ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "GOOGL", name_ko: "알파벳", chosung: "ㅇㅍㅂ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "QQQ", name_ko: "나스닥100 ETF", chosung: "ㄴㅅㄷ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "SPY", name_ko: "S&P500 ETF", chosung: "", board: BoardKind::Us, source: SourceKind::Yahoo },
];

// KR Board (9)
pub const KR_BOARD: &[SymbolEntry] = &[
    SymbolEntry { symbol: "^KS11", name_ko: "코스피", chosung: "ㅋㅅㅍ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "^KQ11", name_ko: "코스닥", chosung: "ㅋㅅㄷ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "005930.KS", name_ko: "삼성전자", chosung: "ㅅㅅㅈㅈ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "000660.KS", name_ko: "SK하이닉스", chosung: "ㅎㅇㄴㅅ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "005380.KS", name_ko: "현대차", chosung: "ㅎㄷㅊ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "035420.KS", name_ko: "NAVER", chosung: "ㄴㅇㅂ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "035720.KS", name_ko: "카카오", chosung: "ㅋㅋㅇ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "373220.KS", name_ko: "LG에너지솔루션", chosung: "LGㅇㄴㅈㅅㄹㅅ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "068270.KS", name_ko: "셀트리온", chosung: "ㅅㄹㅌㄹㅇ", board: BoardKind::Kr, source: SourceKind::Yahoo },
];

// Macro / Crypto Board (10)
pub const MACRO_CRYPTO_BOARD: &[SymbolEntry] = &[
    SymbolEntry { symbol: "KRW=X", name_ko: "원/달러", chosung: "ㅇㄷㄹㅎㅇ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "JPY=X", name_ko: "달러/엔", chosung: "ㄷㄹㅇㅎㅇ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "^TNX", name_ko: "미10년물", chosung: "ㅁㄴㅁㄱㄹ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "DX-Y.NYB", name_ko: "달러인덱스", chosung: "ㄷㄹㅇㄷㅅ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "^VIX", name_ko: "VIX 공포지수", chosung: "ㄱㅍㅈㅅ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "GC=F", name_ko: "금", chosung: "ㄱㅅㅁ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "CL=F", name_ko: "WTI", chosung: "ㅇㄱ", board: BoardKind::MacroCrypto, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "KRW-BTC", name_ko: "비트코인", chosung: "ㅂㅌㅋㅇ", board: BoardKind::MacroCrypto, source: SourceKind::Upbit },
    SymbolEntry { symbol: "KRW-ETH", name_ko: "이더리움", chosung: "ㅇㄷㄹㅇ", board: BoardKind::MacroCrypto, source: SourceKind::Upbit },
    SymbolEntry { symbol: "KRW-SOL", name_ko: "솔라나", chosung: "ㅅㄹㄴ", board: BoardKind::MacroCrypto, source: SourceKind::Upbit },
];

/// v1.4.0 트레이더 렌즈 지표 영문 키워드 한글 매핑. 미매칭은 원문 유지.
pub fn localize_indicator_label(raw: &str) -> String {
    let t = raw.trim();
    let key: String = t.to_ascii_lowercase().split_whitespace().collect::<Vec<_>>().join(" ");
    let exact = match key.as_str() {
        "macd bearish" | "bearish macd" => Some("MACD 약세"),
        "macd bullish" | "bullish macd" => Some("MACD 강세"),
        "bullish daily structure" => Some("일봉 강세 구조"),
        "bearish daily structure" => Some("일봉 약세 구조"),
        "bearish divergence" => Some("약세 다이버전스"),
        "bullish divergence" => Some("강세 다이버전스"),
        "descending trendline breakout" => Some("하락 추세선 돌파"),
        "ascending trendline breakdown" => Some("상승 추세선 이탈"),
        "support zone" => Some("지지 구간"),
        "resistance zone" => Some("저항 구간"),
        "on-balance volume (obv)" | "obv" => Some("OBV 거래량 누적"),
        "four year cycle" | "4 year cycle" => Some("4년 주기"),
        "yearly close" => Some("연간 종가"),
        "abc correction/rebound pattern" | "abc correction" => Some("ABC 조정·반등 패턴"),
        _ => None,
    };
    if let Some(k) = exact {
        return k.to_string();
    }
    let compact: String = key.chars().filter(|c| !c.is_whitespace()).collect();
    for (suffix, unit) in [("wma", "주선"), ("sma", "일선"), ("ema", "일선")] {
        if let Some(num) = compact.strip_suffix(suffix) {
            let num = num.trim_end_matches('주').trim_end_matches('일');
            if !num.is_empty() && num.chars().all(|c| c.is_ascii_digit()) {
                return format!("{}{}", num, unit);
            }
        }
    }
    t.to_string()
}

/// 프리셋 updated_at(ISO, 예: 2026-12-21T10:47:00+09:00) → "업데이트 12/21 10:47 KST"
pub fn format_preset_updated_label(updated_at: &str) -> String {
    let s = updated_at.trim();
    if s.len() < 16 || s.as_bytes().get(4) != Some(&b'-') || s.as_bytes().get(7) != Some(&b'-') {
        return String::new();
    }
    let mm = &s[5..7];
    let dd = &s[8..10];
    let hm = &s[11..16];
    if !mm.chars().all(|c| c.is_ascii_digit()) || !dd.chars().all(|c| c.is_ascii_digit()) {
        return String::new();
    }
    let mm = mm.trim_start_matches('0');
    format!("업데이트 {}/{} {} KST", if mm.is_empty() { "0" } else { mm }, dd, hm)
}

pub fn board_entries(board: BoardKind) -> &'static [SymbolEntry] {
    match board {
        BoardKind::Us => US_BOARD,
        BoardKind::Kr => KR_BOARD,
        BoardKind::MacroCrypto => MACRO_CRYPTO_BOARD,
    }
}

pub fn all_presets() -> Vec<&'static SymbolEntry> {
    let mut v = Vec::with_capacity(29);
    for item in US_BOARD.iter() {
        v.push(item);
    }
    for item in KR_BOARD.iter() {
        v.push(item);
    }
    for item in MACRO_CRYPTO_BOARD.iter() {
        v.push(item);
    }
    v
}

pub fn find_preset(symbol: &str) -> Option<&'static SymbolEntry> {
    all_presets()
        .into_iter()
        .find(|e| e.symbol.eq_ignore_ascii_case(symbol))
}

// Metric guides (without redundant code prefix)
pub const GUIDE_PER: &str = "주가를 주당순이익으로 나눈 값, 낮을수록 이익 대비 저평가";
pub const GUIDE_PBR: &str = "시가총액을 자기자본으로 나눈 값, 1 미만이면 자산 대비 저평가";
pub const GUIDE_EPS: &str = "기업이 주식 1주당 벌어들인 순이익, 높을수록 수익성 우수";
pub const GUIDE_MCAP: &str = "현재 주가에 전체 발행 주식 수를 곱한 기업의 시장 규모";
pub const GUIDE_DIV: &str = "주가 대비 연간 현금배당금 비율(배당수익률)";
pub const GUIDE_52W: &str = "최근 52주 최저가와 최고가 사이에서 현재 주가의 위치";
pub const GUIDE_VOL: &str = "당일 체결된 거래 수량, 시장 참여도와 유동성을 반영";
pub const GUIDE_PREV: &str = "직전 거래일 정규장 마감 종가, 등락률 산출 기준 가격";
pub const GUIDE_CHG: &str = "직전 거래일 종가 대비 현재가의 변동 금액과 등락률";

pub fn metric_guide(code: &str) -> Option<&'static str> {
    let c = code.to_ascii_uppercase();
    match c.as_str() {
        "PER" => Some(GUIDE_PER),
        "PBR" => Some(GUIDE_PBR),
        "EPS" => Some(GUIDE_EPS),
        "MCAP" => Some(GUIDE_MCAP),
        "DIV" => Some(GUIDE_DIV),
        "52W" => Some(GUIDE_52W),
        "VOL" => Some(GUIDE_VOL),
        "PREV" => Some(GUIDE_PREV),
        "CHG" => Some(GUIDE_CHG),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_localize_indicator_label_maps_common_terms() {
        assert_eq!(localize_indicator_label("200WMA"), "200주선");
        assert_eq!(localize_indicator_label("200 SMA"), "200일선");
        assert_eq!(localize_indicator_label("50 WMA"), "50주선");
        assert_eq!(localize_indicator_label("MACD bearish"), "MACD 약세");
        assert_eq!(localize_indicator_label("Bullish daily structure"), "일봉 강세 구조");
        assert_eq!(localize_indicator_label("RSI"), "RSI");
        assert_eq!(localize_indicator_label("Unknown thing"), "Unknown thing");
    }

    #[test]
    fn test_us_board_count() {
        assert_eq!(US_BOARD.len(), 10);
    }

    #[test]
    fn test_kr_board_count() {
        assert_eq!(KR_BOARD.len(), 9);
    }

    #[test]
    fn test_macro_crypto_board_count() {
        assert_eq!(MACRO_CRYPTO_BOARD.len(), 10);
    }

    #[test]
    fn test_all_presets_total() {
        let all = all_presets();
        assert_eq!(all.len(), 29);
    }

    #[test]
    fn test_krw_btc_and_sol_source_upbit() {
        let btc = find_preset("KRW-BTC").expect("KRW-BTC should exist");
        assert_eq!(btc.source, SourceKind::Upbit);
        let sol = find_preset("KRW-SOL").expect("KRW-SOL should exist");
        assert_eq!(sol.source, SourceKind::Upbit);
    }

    #[test]
    fn test_metric_guide_no_duplicate_prefix() {
        let per = metric_guide("per").expect("PER guide should exist");
        assert!(!per.starts_with("PER:"));
        assert!(metric_guide("EPS").is_some());
        assert!(metric_guide("PREV").is_some());
        assert!(metric_guide("CHG").is_some());
    }

    #[test]
    fn test_find_preset_case_insensitive() {
        assert!(find_preset("tsla").is_some());
        assert!(find_preset("TSLA").is_some());
        assert!(find_preset("TsLa").is_some());
    }

    #[test]
    fn test_board_entries_counts() {
        assert_eq!(board_entries(BoardKind::Us).len(), 10);
        assert_eq!(board_entries(BoardKind::Kr).len(), 9);
        assert_eq!(board_entries(BoardKind::MacroCrypto).len(), 10);
    }
}

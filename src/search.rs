use crate::models::{BoardKind, SourceKind, SymbolEntry};
use crate::presets::all_presets;

/// 프리셋에 없는 주요 한/미 인기 종목 16개
pub const EXTRA_SYMBOLS: &[SymbolEntry] = &[
    // 한국 (Yahoo, board Kr) 8종목
    SymbolEntry { symbol: "051910.KS", name_ko: "LG화학", chosung: "LGㅎㅎ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "006400.KS", name_ko: "삼성SDI", chosung: "ㅅㅅSDI", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "005490.KS", name_ko: "POSCO홀딩스", chosung: "POSCOㅎㄷㅅ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "105560.KS", name_ko: "KB금융", chosung: "KBㄱㅇ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "055550.KS", name_ko: "신한지주", chosung: "ㅅㅎㅈㅈ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "012330.KS", name_ko: "현대모비스", chosung: "ㅎㄷㅁㅂㅅ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "066570.KS", name_ko: "LG전자", chosung: "LGㅈㅈ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "028260.KS", name_ko: "삼성물산", chosung: "ㅅㅅㅁㅅ", board: BoardKind::Kr, source: SourceKind::Yahoo },
    // 미국 (Yahoo, board Us) 8종목
    SymbolEntry { symbol: "NFLX", name_ko: "넷플릭스", chosung: "ㄴㅍㄹㅅ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "AMD", name_ko: "AMD", chosung: "", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "INTC", name_ko: "인텔", chosung: "ㅇㅌ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "AVGO", name_ko: "브로드컴", chosung: "ㅂㄹㄷㅋㅁ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "JPM", name_ko: "JP모건", chosung: "JPㅁㄱ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "BRK-B", name_ko: "버크셔해서웨이", chosung: "ㅂㅋㅅㅎㅅㅇㅇ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "V", name_ko: "비자", chosung: "ㅂㅈ", board: BoardKind::Us, source: SourceKind::Yahoo },
    SymbolEntry { symbol: "KO", name_ko: "코카콜라", chosung: "ㅋㅋㅋㄹ", board: BoardKind::Us, source: SourceKind::Yahoo },
];

/// 전체 사전 (프리셋 29종목 + EXTRA_SYMBOLS 16종목 = 총 45종목)
pub fn dictionary() -> Vec<&'static SymbolEntry> {
    let mut result = all_presets().to_vec();
    result.extend(EXTRA_SYMBOLS.iter());
    result
}

/// 쿼리로 종목 검색 (티커/한글명/초성 부분일치)
pub fn search_symbols(query: &str) -> Vec<&'static SymbolEntry> {
    let query = query.trim();
    if query.is_empty() {
        return vec![];
    }

    let q_lower = query.to_lowercase();
    let q_no_space = q_lower.replace(' ', "");
    let has_chosung = q_no_space.chars().any(|c| matches!(c, 'ㄱ'..='ㅎ'));

    let mut matched: Vec<&SymbolEntry> = vec![];
    for entry in dictionary() {
        let ticker_lower = entry.symbol.to_lowercase();
        let name_ko_lower = entry.name_ko.replace(' ', "").to_lowercase();

        if ticker_lower.contains(&q_lower) || q_no_space.is_empty() {
            matched.push(entry);
            continue;
        }

        if name_ko_lower.contains(&q_lower) {
            matched.push(entry);
            continue;
        }

        if has_chosung && !q_no_space.is_empty() {
            let ch = entry.chosung.replace(' ', "").to_lowercase();
            if ch.contains(&q_no_space) {
                matched.push(entry);
                continue;
            }
        }
    }

    matched.sort_by(|a, b| a.symbol.cmp(b.symbol));
    matched.dedup_by(|a, b| a.symbol == b.symbol);

    let q_no_space_lower = q_lower.replace(' ', "");
    matched.sort_by(|a, b| {
        let a_ticker_exact = a.symbol.eq_ignore_ascii_case(&q_lower);
        let b_ticker_exact = b.symbol.eq_ignore_ascii_case(&q_lower);
        if a_ticker_exact != b_ticker_exact {
            return if a_ticker_exact { std::cmp::Ordering::Less } else { std::cmp::Ordering::Greater };
        }

        let name_a = a.name_ko.replace(' ', "");
        let name_b = b.name_ko.replace(' ', "");
        let a_name_exact = name_a == q_no_space_lower || name_a.eq_ignore_ascii_case(&q_no_space_lower);
        let b_name_exact = name_b == q_no_space_lower || name_b.eq_ignore_ascii_case(&q_no_space_lower);
        if a_name_exact != b_name_exact {
            return if a_name_exact { std::cmp::Ordering::Less } else { std::cmp::Ordering::Greater };
        }

        a.symbol.cmp(b.symbol)
    });

    matched.into_iter().collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_search_chosung_ss() {
        let results = search_symbols("ㅅㅅ");
        assert!(results.iter().any(|e| e.symbol == "005930.KS"));
    }

    #[test]
    fn test_search_samsung_korean() {
        let results = search_symbols("삼성");
        assert!(results.iter().any(|e| e.name_ko.contains("삼성")));
    }

    #[test]
    fn test_search_tsla_lowercase() {
        let results = search_symbols("tsla");
        assert!(results.iter().any(|e| e.symbol == "TSLA"));
    }

    #[test]
    fn test_search_tsla_uppercase() {
        let results = search_symbols("TSLA");
        assert!(results.iter().any(|e| e.symbol == "TSLA"));
    }

    #[test]
    fn test_search_nv() {
        let results = search_symbols("nv");
        assert!(results.iter().any(|e| e.name_ko.contains("엔비")));
    }

    #[test]
    fn test_search_btc() {
        let results = search_symbols("btc");
        assert!(results.iter().any(|e| e.name_ko.contains("비트")));
    }

    #[test]
    fn test_search_empty() {
        assert!(search_symbols("").is_empty());
    }

    #[test]
    fn test_search_no_match() {
        assert!(search_symbols("zzzzzz").is_empty());
    }

    #[test]
    fn test_dictionary_length() {
        assert_eq!(dictionary().len(), 45, "프리셋 29 + EXTRA 16 = 45");
    }
}

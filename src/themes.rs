use serde::{Deserialize, Serialize};

use crate::models::Quote;

#[derive(Debug, Clone, Copy)]
pub struct ThemeDef {
    pub id: &'static str,
    pub name_ko: &'static str,
    pub symbols: &'static [&'static str],
}

pub const THEMES: &[ThemeDef] = &[
    ThemeDef {
        id: "ai_semi",
        name_ko: "AI 반도체",
        symbols: &["NVDA", "005930.KS", "000660.KS", "MSFT"],
    },
    ThemeDef {
        id: "us_bigtech",
        name_ko: "미 빅테크",
        symbols: &["AAPL", "MSFT", "AMZN", "META", "GOOGL", "TSLA", "PLTR"],
    },
    ThemeDef {
        id: "battery",
        name_ko: "2차전지",
        symbols: &["TSLA", "373220.KS", "005380.KS"],
    },
    ThemeDef {
        id: "defense_ship",
        name_ko: "방산/조선",
        symbols: &["PLTR", "005380.KS", "005930.KS", "012450.KS", "329180.KS"],
    },
    ThemeDef {
        id: "crypto",
        name_ko: "가상자산",
        symbols: &["KRW-BTC", "KRW-ETH", "KRW-SOL"],
    },
    ThemeDef {
        id: "dividend_etf",
        name_ko: "배당/ETF",
        symbols: &["SPY", "QQQ", "^KS11", "^KQ11"],
    },
];

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct ThemeSummary {
    pub id: String,
    pub name_ko: String,
    pub symbols: Vec<String>,
    pub avg_change_pct: f64,
    pub count: usize,
}

pub fn compute_theme_summaries(quotes: &[Quote]) -> Vec<ThemeSummary> {
    THEMES
        .iter()
        .map(|t| {
            let mut sum = 0.0;
            let mut cnt = 0usize;
            for sym in t.symbols {
                if let Some(q) = quotes.iter().find(|q| q.symbol.eq_ignore_ascii_case(sym)) {
                    sum += q.change_pct;
                    cnt += 1;
                }
            }
            let avg = if cnt > 0 { sum / cnt as f64 } else { 0.0 };
            ThemeSummary {
                id: t.id.to_string(),
                name_ko: t.name_ko.to_string(),
                symbols: t.symbols.iter().map(|s| s.to_string()).collect(),
                avg_change_pct: (avg * 100.0).round() / 100.0,
                count: cnt,
            }
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn mk_quote(sym: &str, pct: f64) -> Quote {
        Quote {
            symbol: sym.into(),
            name_ko: sym.into(),
            price: 100.0,
            change: pct,
            change_pct: pct,
            currency: "USD".into(),
            delayed: false,
            updated_ts: 0,
            volume: None,
            sparkline: vec![],
            session: None,
        }
    }

    #[test]
    fn test_compute_theme_summaries_6_themes_and_avg() {
        let quotes = vec![
            mk_quote("NVDA", 4.0),
            mk_quote("005930.KS", 2.0),
            mk_quote("KRW-BTC", -3.0),
            mk_quote("KRW-ETH", -1.0),
        ];
        let summaries = compute_theme_summaries(&quotes);
        assert_eq!(summaries.len(), 6);
        let ai = summaries.iter().find(|s| s.id == "ai_semi").unwrap();
        assert_eq!(ai.count, 2);
        assert!((ai.avg_change_pct - 3.0).abs() < 1e-6);

        let crypto = summaries.iter().find(|s| s.id == "crypto").unwrap();
        assert_eq!(crypto.count, 2);
        assert!((crypto.avg_change_pct - (-2.0)).abs() < 1e-6);

        // No forbidden characters in theme names
        for s in &summaries {
            assert!(!s.name_ko.contains('·'));
            assert!(!s.name_ko.contains('–'));
            assert!(!s.name_ko.contains('—'));
        }
    }
}

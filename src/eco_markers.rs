//! v1.4.0 ECO 거시·실적 차트 세로 점선 마커 매핑
use serde::Serialize;

use crate::eco::{EcoCategory, EcoEvent};
use crate::market::civil_from_days;
use crate::models::Candle;
use crate::providers::presets::normalize_ticker;

#[derive(Debug, Clone, PartialEq, Eq, Serialize)]
pub struct ChartEventMarker {
    pub candle_index: usize,
    pub date_ymd: String,
    pub short_label: String,
    pub category: String,
    pub priority: u8,
}

// 우선순위: 실적(3) > FOMC(2) > CPI(1) > 기타(0)
fn classify(ev: &EcoEvent) -> (String, String, u8) {
    if ev.category == EcoCategory::Earnings {
        return ("실적".to_string(), "EARNINGS".to_string(), 3);
    }
    let t = ev.title_ko.to_ascii_uppercase();
    if t.contains("FOMC") {
        ("FOMC".to_string(), "FOMC".to_string(), 2)
    } else if t.contains("CPI") {
        ("CPI".to_string(), "CPI".to_string(), 1)
    } else if t.contains("NFP") || t.contains("고용") {
        ("NFP".to_string(), "NFP".to_string(), 0)
    } else if t.contains("PCE") {
        ("PCE".to_string(), "PCE".to_string(), 0)
    } else if t.contains("금통위") {
        ("금통위".to_string(), "BOK".to_string(), 0)
    } else {
        ("기타".to_string(), "MACRO".to_string(), 0)
    }
}

fn ymd_of(ts: i64) -> String {
    let (y, m, d) = civil_from_days(ts.div_euclid(86_400));
    format!("{:04}-{:02}-{:02}", y, m, d)
}

/// 캔들 UTC 날짜(YYYY-MM-DD)와 이벤트 날짜 매칭.
/// 거시 이벤트는 전 종목 공통, 실적은 selected_symbol과 일치할 때만. 범위 밖·빈 입력은 제외.
pub fn map_eco_events_to_candles(
    candles: &[Candle],
    events: &[EcoEvent],
    selected_symbol: &str,
) -> Vec<ChartEventMarker> {
    if candles.is_empty() || events.is_empty() {
        return Vec::new();
    }
    let days: Vec<String> = candles.iter().map(|c| ymd_of(c.ts)).collect();
    let sel = normalize_ticker(selected_symbol);
    let mut out: Vec<ChartEventMarker> = Vec::new();
    for ev in events {
        if ev.category == EcoCategory::Earnings {
            match ev.symbol.as_deref() {
                Some(s) if !sel.is_empty() && normalize_ticker(s) == sel => {}
                _ => continue,
            }
        }
        let date = ev.date.trim();
        // 같은 날짜의 첫 캔들, 없으면 이후 첫 거래일 캔들(주말·휴일 발표 대비). 단, 차트 마지막 날짜 이후(미래)는 제외.
        let idx = match days.iter().position(|d| d.as_str() >= date) {
            Some(i) => i,
            None => continue,
        };
        if date < days[0].as_str() {
            continue;
        }
        let (short_label, category, priority) = classify(ev);
        if let Some(existing) = out.iter_mut().find(|m| m.candle_index == idx) {
            if priority > existing.priority {
                *existing = ChartEventMarker {
                    candle_index: idx,
                    date_ymd: days[idx].clone(),
                    short_label,
                    category,
                    priority,
                };
            }
            continue;
        }
        out.push(ChartEventMarker {
            candle_index: idx,
            date_ymd: days[idx].clone(),
            short_label,
            category,
            priority,
        });
    }
    out.sort_by_key(|m| m.candle_index);
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::market::days_from_civil;

    fn c(y: i32, m: u32, d: u32) -> Candle {
        let ts = days_from_civil(y, m, d) * 86_400 + 14 * 3_600;
        Candle { ts, open: 1.0, high: 1.0, low: 1.0, close: 1.0, volume: 0 }
    }

    fn ev(date: &str, title: &str, cat: EcoCategory, sym: Option<&str>) -> EcoEvent {
        EcoEvent {
            date: date.to_string(),
            mm_dd: date[5..].replace('-', "/"),
            title_ko: title.to_string(),
            importance: "중요".to_string(),
            d_day: 0,
            d_day_label: String::new(),
            category: cat,
            symbol: sym.map(|s| s.to_string()),
        }
    }

    #[test]
    fn test_map_eco_events_filters_by_symbol_and_date_range() {
        let candles: Vec<Candle> = (1..=10).map(|d| c(2027, 1, d)).collect();
        let events = vec![
            ev("2027-01-03", "미 FOMC 금리결정", EcoCategory::Macro, None),
            ev("2027-01-05", "테슬라 4Q 실적발표", EcoCategory::Earnings, Some("TSLA")),
            ev("2027-01-06", "애플 FY1Q 실적발표", EcoCategory::Earnings, Some("AAPL")),
            ev("2027-01-08", "미 소비자물가 CPI", EcoCategory::Macro, None),
            ev("2027-01-20", "미 FOMC 금리결정", EcoCategory::Macro, None),
        ];
        let m = map_eco_events_to_candles(&candles, &events, "TSLA");
        assert_eq!(m.len(), 3);
        assert_eq!(m[0].candle_index, 2);
        assert_eq!(m[0].short_label, "FOMC");
        assert_eq!(m[0].date_ymd, "2027-01-03");
        assert_eq!(m[1].candle_index, 4);
        assert_eq!(m[1].short_label, "실적");
        assert_eq!(m[2].candle_index, 7);
        assert_eq!(m[2].short_label, "CPI");
        assert!(m[1].priority > m[0].priority && m[0].priority > m[2].priority);
        let m2 = map_eco_events_to_candles(&candles, &events, "NVDA");
        assert_eq!(m2.len(), 2);
        assert!(m2.iter().all(|x| x.short_label != "실적"));
        assert!(map_eco_events_to_candles(&[], &events, "TSLA").is_empty());
    }

    #[test]
    fn test_map_eco_events_past_before_chart_excluded_and_kr_symbol_normalized() {
        let candles: Vec<Candle> = (5..=9).map(|d| c(2027, 1, d)).collect();
        let events = vec![
            ev("2027-01-03", "미 FOMC 금리결정", EcoCategory::Macro, None),
            ev("2027-01-08", "삼성전자 4Q 잠정실적", EcoCategory::Earnings, Some("005930.KS")),
        ];
        let m = map_eco_events_to_candles(&candles, &events, "005930");
        assert_eq!(m.len(), 1);
        assert_eq!(m[0].short_label, "실적");
        assert_eq!(m[0].candle_index, 3);
    }
}

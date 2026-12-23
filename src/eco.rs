use serde::{Deserialize, Serialize};

use crate::market::{civil_from_days, days_from_civil};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum EcoCategory {
    Macro,
    Earnings,
}

#[derive(Debug, Clone, Deserialize)]
struct StaticEcoEntry {
    date: String,
    title_ko: String,
    importance: String,
    #[serde(default)]
    symbol: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct EcoEvent {
    pub date: String,
    pub mm_dd: String,
    pub title_ko: String,
    pub importance: String,
    pub d_day: i64,
    pub d_day_label: String,
    pub category: EcoCategory,
    pub symbol: Option<String>,
}

const ECO_CALENDAR_JSON: &str = r#"[
  {"date":"2026-12-23","title_ko":"미 PCE 물가","importance":"중요"},
  {"date":"2027-01-08","title_ko":"미 고용보고서 NFP","importance":"중요"},
  {"date":"2027-01-13","title_ko":"미 소비자물가 CPI","importance":"중요"},
  {"date":"2027-01-14","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-01-27","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-02-05","title_ko":"미 고용보고서 NFP","importance":"중요"},
  {"date":"2027-02-10","title_ko":"미 소비자물가 CPI","importance":"중요"},
  {"date":"2027-02-25","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-03-05","title_ko":"미 고용보고서 NFP","importance":"중요"},
  {"date":"2027-03-10","title_ko":"미 소비자물가 CPI","importance":"중요"},
  {"date":"2027-03-17","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-03-19","title_ko":"미 네 마녀의 날","importance":"주의"},
  {"date":"2027-04-15","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-04-28","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-05-27","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-06-16","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-06-18","title_ko":"미 네 마녀의 날","importance":"주의"},
  {"date":"2027-07-15","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-07-28","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-08-26","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-09-17","title_ko":"미 네 마녀의 날","importance":"주의"},
  {"date":"2027-09-22","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-10-14","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-11-03","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-11-25","title_ko":"한국은행 금통위","importance":"중요"},
  {"date":"2027-12-15","title_ko":"미 FOMC 금리결정","importance":"최상"},
  {"date":"2027-12-17","title_ko":"미 네 마녀의 날","importance":"주의"}
]"#;

const EARNINGS_CALENDAR_JSON: &str = r#"[
  {"date":"2027-01-08","symbol":"005930.KS","title_ko":"삼성전자 4Q 잠정실적","importance":"최상"},
  {"date":"2027-01-22","symbol":"000660.KS","title_ko":"SK하이닉스 4Q 실적발표","importance":"중요"},
  {"date":"2027-01-27","symbol":"MSFT","title_ko":"마이크로소프트 2Q 실적","importance":"중요"},
  {"date":"2027-01-28","symbol":"TSLA","title_ko":"테슬라 4Q 실적발표","importance":"최상"},
  {"date":"2027-01-29","symbol":"AAPL","title_ko":"애플 FY1Q 실적발표","importance":"최상"},
  {"date":"2027-02-02","symbol":"PLTR","title_ko":"팔란티어 4Q 실적발표","importance":"중요"},
  {"date":"2027-02-03","symbol":"GOOGL","title_ko":"알파벳 4Q 실적발표","importance":"중요"},
  {"date":"2027-02-04","symbol":"AMZN","title_ko":"아마존 4Q 실적발표","importance":"중요"},
  {"date":"2027-02-24","symbol":"NVDA","title_ko":"엔비디아 4Q 실적발표","importance":"최상"}
]"#;

fn parse_ymd(s: &str) -> Option<(i32, u32, u32)> {
    let mut parts = s.split('-');
    let y: i32 = parts.next()?.parse().ok()?;
    let m: u32 = parts.next()?.parse().ok()?;
    let d: u32 = parts.next()?.parse().ok()?;
    Some((y, m, d))
}

fn build_events(entries: Vec<StaticEcoEntry>, today_kst_days: i64, category: EcoCategory) -> Vec<EcoEvent> {
    entries
        .into_iter()
        .filter_map(|e| {
            let (y, m, d) = parse_ymd(&e.date)?;
            let ev_days = days_from_civil(y, m, d);
            let d_day = ev_days - today_kst_days;
            if d_day < 0 {
                return None;
            }
            let d_day_label = if d_day == 0 {
                "D-DAY".to_string()
            } else {
                format!("D-{}", d_day)
            };
            Some(EcoEvent {
                date: e.date,
                mm_dd: format!("{:02}/{:02}", m, d),
                title_ko: e.title_ko,
                importance: e.importance,
                d_day,
                d_day_label,
                category,
                symbol: e.symbol,
            })
        })
        .collect()
}

/// Returns upcoming macro + earnings events relative to KST today, sorted ascending by D-Day.
pub fn upcoming_eco_events_with_pins(
    now_utc_ts: i64,
    pinned_symbols: &[&str],
    pinned_earnings_only: bool,
    limit: usize,
) -> Vec<EcoEvent> {
    let kst_ts = now_utc_ts + 9 * 3_600;
    let today_kst_days = kst_ts.div_euclid(86_400);
    let _ = civil_from_days(today_kst_days);

    let macro_entries: Vec<StaticEcoEntry> =
        serde_json::from_str(ECO_CALENDAR_JSON).unwrap_or_default();
    let earnings_entries: Vec<StaticEcoEntry> =
        serde_json::from_str(EARNINGS_CALENDAR_JSON).unwrap_or_default();

    let is_pinned = |sym: Option<&str>| -> bool {
        match sym {
            Some(s) => pinned_symbols.iter().any(|p| p.eq_ignore_ascii_case(s)),
            None => false,
        }
    };

    let mut events = build_events(macro_entries, today_kst_days, EcoCategory::Macro);
    let earnings_events = build_events(earnings_entries, today_kst_days, EcoCategory::Earnings);

    for ev in earnings_events {
        if pinned_earnings_only && !pinned_symbols.is_empty() && !is_pinned(ev.symbol.as_deref()) {
            continue;
        }
        events.push(ev);
    }

    events.sort_by(|a, b| {
        let pin_a = if a.category == EcoCategory::Earnings && is_pinned(a.symbol.as_deref()) {
            0u8
        } else {
            1u8
        };
        let pin_b = if b.category == EcoCategory::Earnings && is_pinned(b.symbol.as_deref()) {
            0u8
        } else {
            1u8
        };
        let cat_a = match a.category {
            EcoCategory::Earnings => 0u8,
            EcoCategory::Macro => 1u8,
        };
        let cat_b = match b.category {
            EcoCategory::Earnings => 0u8,
            EcoCategory::Macro => 1u8,
        };
        a.d_day
            .cmp(&b.d_day)
            .then_with(|| pin_a.cmp(&pin_b))
            .then_with(|| cat_a.cmp(&cat_b))
            .then_with(|| a.date.cmp(&b.date))
            .then_with(|| a.title_ko.cmp(&b.title_ko))
    });
    events.truncate(limit);
    events
}

/// v1.4.0 차트 마커용: 과거 포함 전체 정적 거시·실적 일정 (D-Day 필터 없음).
pub fn all_eco_calendar_events() -> Vec<EcoEvent> {
    let mut out = Vec::new();
    for (json, cat) in [
        (ECO_CALENDAR_JSON, EcoCategory::Macro),
        (EARNINGS_CALENDAR_JSON, EcoCategory::Earnings),
    ] {
        let entries: Vec<StaticEcoEntry> = serde_json::from_str(json).unwrap_or_default();
        for e in entries {
            let Some((_, m, d)) = parse_ymd(&e.date) else { continue };
            out.push(EcoEvent {
                mm_dd: format!("{:02}/{:02}", m, d),
                date: e.date,
                title_ko: e.title_ko,
                importance: e.importance,
                d_day: 0,
                d_day_label: String::new(),
                category: cat,
                symbol: e.symbol,
            });
        }
    }
    out
}

/// Returns upcoming macro + earnings events relative to KST today, sorted ascending by D-Day.
pub fn upcoming_eco_events(now_utc_ts: i64, limit: usize) -> Vec<EcoEvent> {
    upcoming_eco_events_with_pins(now_utc_ts, &[], false, limit)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_eco_events_dday_kst_and_sort() {
        // 2026-12-19 01:00 KST = 2026-12-18 16:00 UTC -> KST date is 2026-12-19
        let ts = days_from_civil(2026, 12, 18) * 86_400 + 16 * 3_600;
        let events = upcoming_eco_events(ts, 8);
        assert_eq!(events.len(), 8);
        assert_eq!(events[0].date, "2026-12-23");
        assert_eq!(events[0].mm_dd, "12/23");
        assert_eq!(events[0].d_day, 4);
        assert_eq!(events[0].d_day_label, "D-4");
        assert_eq!(events[0].category, EcoCategory::Macro);
        assert!(events[0].symbol.is_none());
        for w in events.windows(2) {
            assert!(w[0].d_day <= w[1].d_day);
        }
    }

    #[test]
    fn test_eco_events_dday_zero() {
        let ts = days_from_civil(2026, 12, 23) * 86_400;
        let events = upcoming_eco_events(ts, 3);
        assert_eq!(events[0].d_day, 0);
        assert_eq!(events[0].d_day_label, "D-DAY");
    }

    #[test]
    fn test_eco_mixed_macro_and_earnings_and_past_excluded() {
        let ts = days_from_civil(2027, 1, 10) * 86_400;
        let events = upcoming_eco_events(ts, 12);
        assert!(events.iter().all(|e| e.d_day >= 0));
        assert!(events.iter().all(|e| e.date.as_str() >= "2027-01-10"));
        assert!(events.iter().any(|e| e.category == EcoCategory::Macro));
        assert!(events.iter().any(|e| e.category == EcoCategory::Earnings && e.symbol.as_deref() == Some("TSLA")));
        assert!(events.iter().any(|e| e.category == EcoCategory::Earnings && e.symbol.as_deref() == Some("000660.KS")));
        for w in events.windows(2) {
            assert!(w[0].d_day <= w[1].d_day);
        }
    }

    #[test]
    fn test_eco_pinned_watchlist_priority_and_filter() {
        let ts = days_from_civil(2026, 12, 19) * 86_400;
        let events = upcoming_eco_events_with_pins(ts, &["005930.KS", "TSLA"], false, 16);
        let jan8: Vec<&EcoEvent> = events.iter().filter(|e| e.date == "2027-01-08").collect();
        assert_eq!(jan8.len(), 2);
        assert_eq!(jan8[0].category, EcoCategory::Earnings);
        assert_eq!(jan8[0].symbol.as_deref(), Some("005930.KS"));

        let filtered = upcoming_eco_events_with_pins(ts, &["TSLA"], true, 20);
        let earnings_syms: Vec<&str> = filtered
            .iter()
            .filter(|e| e.category == EcoCategory::Earnings)
            .filter_map(|e| e.symbol.as_deref())
            .collect();
        assert_eq!(earnings_syms, vec!["TSLA"]);
    }
}

use serde::{Deserialize, Serialize};

use crate::market::{civil_from_days, days_from_civil};

#[derive(Debug, Clone, Deserialize)]
struct StaticEcoEntry {
    date: String,
    title_ko: String,
    importance: String,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct EcoEvent {
    pub date: String,
    pub mm_dd: String,
    pub title_ko: String,
    pub importance: String,
    pub d_day: i64,
    pub d_day_label: String,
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

fn parse_ymd(s: &str) -> Option<(i32, u32, u32)> {
    let mut parts = s.split('-');
    let y: i32 = parts.next()?.parse().ok()?;
    let m: u32 = parts.next()?.parse().ok()?;
    let d: u32 = parts.next()?.parse().ok()?;
    Some((y, m, d))
}

/// Returns upcoming macro events relative to KST today, sorted ascending by D-Day.
pub fn upcoming_eco_events(now_utc_ts: i64, limit: usize) -> Vec<EcoEvent> {
    let kst_ts = now_utc_ts + 9 * 3_600;
    let today_kst_days = kst_ts.div_euclid(86_400);
    let _ = civil_from_days(today_kst_days);

    let entries: Vec<StaticEcoEntry> =
        serde_json::from_str(ECO_CALENDAR_JSON).unwrap_or_default();

    let mut events: Vec<EcoEvent> = entries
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
            })
        })
        .collect();

    events.sort_by_key(|e| (e.d_day, e.date.clone()));
    events.truncate(limit);
    events
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_eco_events_dday_kst_and_sort() {
        // 2026-12-19 01:00 KST = 2026-12-18 16:00 UTC -> KST date is 2026-12-19
        let ts = days_from_civil(2026, 12, 18) * 86_400 + 16 * 3_600;
        let events = upcoming_eco_events(ts, 6);
        assert_eq!(events.len(), 6);
        assert_eq!(events[0].date, "2026-12-23");
        assert_eq!(events[0].mm_dd, "12/23");
        assert_eq!(events[0].d_day, 4);
        assert_eq!(events[0].d_day_label, "D-4");
        // Strictly non-decreasing d_day
        for w in events.windows(2) {
            assert!(w[0].d_day <= w[1].d_day);
        }
    }

    #[test]
    fn test_eco_events_dday_zero() {
        // 2026-12-23 09:00 KST = 2026-12-23 00:00 UTC
        let ts = days_from_civil(2026, 12, 23) * 86_400;
        let events = upcoming_eco_events(ts, 3);
        assert_eq!(events[0].d_day, 0);
        assert_eq!(events[0].d_day_label, "D-DAY");
    }
}

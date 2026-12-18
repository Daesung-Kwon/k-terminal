use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum UsMarketSession {
    Pre,
    Reg,
    Post,
    Closed,
}

impl UsMarketSession {
    pub fn as_code(self) -> &'static str {
        match self {
            UsMarketSession::Pre => "PRE",
            UsMarketSession::Reg => "REG",
            UsMarketSession::Post => "POST",
            UsMarketSession::Closed => "CLOSED",
        }
    }

    pub fn label_ko(self) -> &'static str {
        match self {
            UsMarketSession::Pre => "프리장",
            UsMarketSession::Reg => "정규장",
            UsMarketSession::Post => "애프터",
            UsMarketSession::Closed => "휴장",
        }
    }
}

/// Howard Hinnant civil-from-days algorithm (UTC days since 1970-01-01 -> (year, month 1..12, day 1..31))
pub fn civil_from_days(z: i64) -> (i32, u32, u32) {
    let z = z + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = (z - era * 146_097) as u64;
    let yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe as i64 + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let year = (y + if m <= 2 { 1 } else { 0 }) as i32;
    (year, m as u32, d as u32)
}

/// Howard Hinnant days-from-civil algorithm ((year, month 1..12, day 1..31) -> days since 1970-01-01)
pub fn days_from_civil(y: i32, m: u32, d: u32) -> i64 {
    let y = y as i64 - if m <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = (y - era * 400) as u64;
    let m = m as u64;
    let d = d as u64;
    let doy = (153 * (if m > 2 { m - 3 } else { m + 9 }) + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe as i64 - 719_468
}

/// 0 = Sunday, 1 = Monday, ..., 6 = Saturday (1970-01-01 was Thursday = 4)
pub fn weekday_from_days(z: i64) -> u32 {
    (z + 4).rem_euclid(7) as u32
}

/// Nth weekday (1-indexed) of given year/month. weekday: 0=Sun..6=Sat
fn nth_weekday_of_month(year: i32, month: u32, weekday: u32, nth: u32) -> u32 {
    let first_dow = weekday_from_days(days_from_civil(year, month, 1));
    let offset = (weekday + 7 - first_dow) % 7;
    1 + offset + (nth - 1) * 7
}

/// US Eastern Daylight Time (EDT): 2nd Sunday of March 02:00 EST (07:00 UTC)
/// until 1st Sunday of November 02:00 EDT (06:00 UTC).
pub fn is_us_dst(utc_ts: i64) -> bool {
    let days = utc_ts.div_euclid(86_400);
    let (year, _, _) = civil_from_days(days);
    let dst_start_day = nth_weekday_of_month(year, 3, 0, 2);
    let dst_end_day = nth_weekday_of_month(year, 11, 0, 1);

    let start_ts = days_from_civil(year, 3, dst_start_day) * 86_400 + 7 * 3_600;
    let end_ts = days_from_civil(year, 11, dst_end_day) * 86_400 + 6 * 3_600;

    utc_ts >= start_ts && utc_ts < end_ts
}

/// Determine US stock market session from UTC unix timestamp.
/// Eastern Time: Pre 04:00-09:30, Reg 09:30-16:00, Post 16:00-20:00, Mon-Fri.
pub fn us_market_session(utc_ts: i64) -> UsMarketSession {
    let offset_sec = if is_us_dst(utc_ts) { -4 * 3_600 } else { -5 * 3_600 };
    let et_ts = utc_ts + offset_sec;
    let et_days = et_ts.div_euclid(86_400);
    let dow = weekday_from_days(et_days); // 0=Sun, 6=Sat
    if dow == 0 || dow == 6 {
        return UsMarketSession::Closed;
    }
    let sec_of_day = et_ts.rem_euclid(86_400);
    let mins = sec_of_day / 60;
    if (240..570).contains(&mins) {
        UsMarketSession::Pre
    } else if (570..960).contains(&mins) {
        UsMarketSession::Reg
    } else if (960..1200).contains(&mins) {
        UsMarketSession::Post
    } else {
        UsMarketSession::Closed
    }
}

/// Convert price to KRW using live USD/KRW rate.
pub fn convert_to_krw(price: f64, currency: &str, usd_krw: f64) -> Option<f64> {
    if !price.is_finite() {
        return None;
    }
    if currency.eq_ignore_ascii_case("KRW") {
        Some(price)
    } else if currency.eq_ignore_ascii_case("USD") && usd_krw.is_finite() && usd_krw > 0.0 {
        let out = (price * usd_krw).round();
        if out.is_finite() { Some(out) } else { None }
    } else {
        None
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn utc_ts(y: i32, m: u32, d: u32, hh: i64, mm: i64) -> i64 {
        days_from_civil(y, m, d) * 86_400 + hh * 3_600 + mm * 60
    }

    #[test]
    fn test_us_dst_winter_and_summer() {
        // 2026-01-15 15:00 UTC -> EST (winter)
        assert!(!is_us_dst(utc_ts(2026, 1, 15, 15, 0)));
        // 2026-07-15 15:00 UTC -> EDT (summer)
        assert!(is_us_dst(utc_ts(2026, 7, 15, 15, 0)));
        // 2026 2nd Sunday of March is Mar 8; 06:59 UTC is EST, 07:00 UTC is EDT
        assert!(!is_us_dst(utc_ts(2026, 3, 8, 6, 59)));
        assert!(is_us_dst(utc_ts(2026, 3, 8, 7, 0)));
        // 2026 1st Sunday of Nov is Nov 1; 05:59 UTC is EDT, 06:00 UTC is EST
        assert!(is_us_dst(utc_ts(2026, 11, 1, 5, 59)));
        assert!(!is_us_dst(utc_ts(2026, 11, 1, 6, 0)));
    }

    #[test]
    fn test_us_market_session_est_winter() {
        // 2026-12-18 (Friday), EST = UTC-5
        // 08:30 ET = 13:30 UTC -> PRE
        assert_eq!(us_market_session(utc_ts(2026, 12, 18, 13, 30)), UsMarketSession::Pre);
        // 09:30 ET = 14:30 UTC -> REG
        assert_eq!(us_market_session(utc_ts(2026, 12, 18, 14, 30)), UsMarketSession::Reg);
        // 16:00 ET = 21:00 UTC -> POST
        assert_eq!(us_market_session(utc_ts(2026, 12, 18, 21, 0)), UsMarketSession::Post);
        // 20:00 ET = next day 01:00 UTC -> CLOSED
        assert_eq!(us_market_session(utc_ts(2026, 12, 19, 1, 0)), UsMarketSession::Closed);
        // Saturday 15:00 UTC (10:00 ET Sat) -> CLOSED
        assert_eq!(us_market_session(utc_ts(2026, 12, 19, 15, 0)), UsMarketSession::Closed);
    }

    #[test]
    fn test_us_market_session_edt_summer() {
        // 2026-07-15 (Wednesday), EDT = UTC-4
        // 09:30 EDT = 13:30 UTC -> REG
        assert_eq!(us_market_session(utc_ts(2026, 7, 15, 13, 30)), UsMarketSession::Reg);
        // 09:00 EDT = 13:00 UTC -> PRE
        assert_eq!(us_market_session(utc_ts(2026, 7, 15, 13, 0)), UsMarketSession::Pre);
        // 16:30 EDT = 20:30 UTC -> POST
        assert_eq!(us_market_session(utc_ts(2026, 7, 15, 20, 30)), UsMarketSession::Post);
    }

    #[test]
    fn test_convert_to_krw() {
        assert_eq!(convert_to_krw(100.0, "USD", 1450.0), Some(145_000.0));
        assert_eq!(convert_to_krw(60_000.0, "KRW", 1450.0), Some(60_000.0));
        assert_eq!(convert_to_krw(100.0, "USD", 0.0), None);
        assert_eq!(convert_to_krw(100.0, "JPY", 1450.0), None);
        assert_eq!(convert_to_krw(f64::NAN, "USD", 1450.0), None);
        assert_eq!(convert_to_krw(100.0, "USD", f64::NAN), None);
        assert_eq!(convert_to_krw(100.0, "USD", -1450.0), None);
        assert_eq!(convert_to_krw(f64::INFINITY, "KRW", 1450.0), None);
    }
}

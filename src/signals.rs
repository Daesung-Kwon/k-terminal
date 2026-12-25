//! v1.3.0 시그널 스트립 계산 (RSI14 · 이평선 배열 · 52주 위치).
//! 이미 조회된 캔들 + 52주 고저가만 사용하며 추가 네트워크 호출은 없다.
//! 일봉(1M/3M/1Y 범위)이 조회되면 종목별로 일봉 종가·고저를 메모리에 캐시해
//! 1D/1W(분·시간봉)와 5Y(주봉)·MAX(월봉) 화면에서도 같은 일봉 기준으로 시그널을 계산한다.

use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};

use serde::Serialize;

use crate::models::Candle;

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Signals {
    pub rsi14: Option<f64>,
    pub rsi_state: Option<&'static str>,
    pub ma_trend: Option<&'static str>,
    pub ma_label: &'static str,
    pub pos_52w_pct: Option<f64>,
}

impl Signals {
    pub fn empty() -> Self {
        Signals {
            rsi14: None,
            rsi_state: None,
            ma_trend: None,
            ma_label: "",
            pos_52w_pct: None,
        }
    }
}

#[derive(Debug, Clone, Default)]
struct DailyCache {
    closes: Vec<f64>,
    high: Option<f64>,
    low: Option<f64>,
}

static DAILY: OnceLock<Mutex<HashMap<String, DailyCache>>> = OnceLock::new();

fn cache() -> &'static Mutex<HashMap<String, DailyCache>> {
    DAILY.get_or_init(|| Mutex::new(HashMap::new()))
}

fn round1(v: f64) -> f64 {
    (v * 10.0).round() / 10.0
}

/// Wilder RSI(14). 종가 15개 미만이면 None.
pub fn rsi14(closes: &[f64]) -> Option<f64> {
    let period = 14usize;
    if closes.len() < period + 1 {
        return None;
    }
    let mut gain = 0.0;
    let mut loss = 0.0;
    for i in 1..=period {
        let d = closes[i] - closes[i - 1];
        if d > 0.0 {
            gain += d;
        } else {
            loss -= d;
        }
    }
    let mut avg_gain = gain / period as f64;
    let mut avg_loss = loss / period as f64;
    for i in (period + 1)..closes.len() {
        let d = closes[i] - closes[i - 1];
        let (g, l) = if d > 0.0 { (d, 0.0) } else { (0.0, -d) };
        avg_gain = (avg_gain * (period as f64 - 1.0) + g) / period as f64;
        avg_loss = (avg_loss * (period as f64 - 1.0) + l) / period as f64;
    }
    let rsi = if avg_loss <= 1e-12 {
        if avg_gain <= 1e-12 {
            50.0
        } else {
            100.0
        }
    } else {
        100.0 - 100.0 / (1.0 + avg_gain / avg_loss)
    };
    Some(round1(rsi.clamp(0.0, 100.0)))
}

pub fn rsi_state(rsi: f64) -> &'static str {
    if rsi >= 70.0 {
        "overbought"
    } else if rsi <= 30.0 {
        "oversold"
    } else {
        "neutral"
    }
}

fn sma_last(closes: &[f64], n: usize) -> Option<f64> {
    if closes.len() < n || n == 0 {
        return None;
    }
    let s: f64 = closes[closes.len() - n..].iter().sum();
    Some(s / n as f64)
}

/// 이평선 배열. 반환 (ma_trend, ma_label).
pub fn ma_trend(closes: &[f64]) -> (Option<&'static str>, &'static str) {
    let n = closes.len();
    if n < 20 {
        return (None, "");
    }
    let close = closes[n - 1];
    let ma20 = match sma_last(closes, 20) {
        Some(v) => v,
        None => return (None, ""),
    };
    if n >= 60 {
        let ma60 = match sma_last(closes, 60) {
            Some(v) => v,
            None => return (None, ""),
        };
        if close > ma20 && ma20 > ma60 {
            (Some("bull"), "정배열")
        } else if close < ma20 && ma20 < ma60 {
            (Some("bear"), "역배열")
        } else {
            (Some("mixed"), "혼조")
        }
    } else if close >= ma20 {
        (Some("above_ma20"), "MA20 상회")
    } else {
        (Some("below_ma20"), "MA20 하회")
    }
}

/// 52주 위치(%). high <= low 이면 None.
pub fn pos_52w(current: f64, low52w: f64, high52w: f64) -> Option<f64> {
    if !(high52w > low52w) || !current.is_finite() {
        return None;
    }
    let pct = (current - low52w) / (high52w - low52w) * 100.0;
    Some(round1(pct.clamp(0.0, 100.0)))
}

pub fn is_daily_range(range: &str) -> bool {
    matches!(range.to_ascii_uppercase().as_str(), "1M" | "3M" | "1Y")
}

fn valid_closes(candles: &[Candle]) -> Vec<f64> {
    candles
        .iter()
        .map(|c| c.close)
        .filter(|c| c.is_finite() && *c > 0.0)
        .collect()
}

/// 상세 응답용 시그널 계산.
/// - 일봉 범위(1M/3M/1Y): 이번 응답 캔들로 계산하고 캐시 갱신.
/// - 그 외 범위(1D/1W/5Y/MAX): 캐시된 일봉이 있으면 그것으로 계산(마지막 종가는 현재가로 갱신), 없으면 RSI·이평은 None.
///   주봉·월봉 종가를 일봉 RSI/이평으로 쓰지 않는다.
/// - 52주 고저가: 제공값(Yahoo meta) 우선, 없으면 캐시/일봉 캔들의 고저 범위.
pub fn compute_signals(
    symbol: &str,
    range: &str,
    candles: &[Candle],
    current: Option<f64>,
    low52w: Option<f64>,
    high52w: Option<f64>,
) -> Signals {
    let key = symbol.trim().to_ascii_uppercase();
    let daily = is_daily_range(range);
    let mut closes: Vec<f64>;
    let mut c_high: Option<f64> = None;
    let mut c_low: Option<f64> = None;

    if daily {
        closes = valid_closes(candles);
        if !candles.is_empty() {
            let hi = candles.iter().map(|c| c.high).filter(|v| v.is_finite() && *v > 0.0).fold(f64::MIN, f64::max);
            let lo = candles.iter().map(|c| c.low).filter(|v| v.is_finite() && *v > 0.0).fold(f64::MAX, f64::min);
            if hi > f64::MIN {
                c_high = Some(hi);
            }
            if lo < f64::MAX {
                c_low = Some(lo);
            }
        }
        if !closes.is_empty() {
            if let Ok(mut m) = cache().lock() {
                let e = m.entry(key.clone()).or_default();
                // 더 긴 일봉 이력(3M)을 짧은 이력(1M)으로 덮어쓰지 않되, 최신성은 유지
                if closes.len() >= e.closes.len() || e.closes.is_empty() {
                    e.closes = closes.clone();
                    e.high = c_high;
                    e.low = c_low;
                } else {
                    // 기존 이력의 마지막 값을 최신 종가로 교체
                    if let (Some(last_new), Some(last_old)) = (closes.last().copied(), e.closes.last_mut()) {
                        *last_old = last_new;
                    }
                    closes = e.closes.clone();
                    c_high = match (e.high, c_high) {
                        (Some(a), Some(b)) => Some(a.max(b)),
                        (a, b) => a.or(b),
                    };
                    c_low = match (e.low, c_low) {
                        (Some(a), Some(b)) => Some(a.min(b)),
                        (a, b) => a.or(b),
                    };
                    e.high = c_high;
                    e.low = c_low;
                }
            }
        }
    } else {
        let cached = cache().lock().ok().and_then(|m| m.get(&key).cloned());
        match cached {
            Some(c) => {
                closes = c.closes;
                c_high = c.high;
                c_low = c.low;
                if let (Some(cur), Some(last)) = (current.filter(|v| *v > 0.0), closes.last_mut()) {
                    *last = cur;
                }
            }
            None => closes = Vec::new(),
        }
    }

    let cur = current
        .filter(|v| v.is_finite() && *v > 0.0)
        .or_else(|| closes.last().copied());

    let rsi = rsi14(&closes);
    let (trend, label) = ma_trend(&closes);

    let (lo, hi) = match (low52w, high52w) {
        (Some(l), Some(h)) if l > 0.0 && h > 0.0 => (Some(l), Some(h)),
        _ => (c_low, c_high),
    };
    let pos = match (cur, lo, hi) {
        (Some(c), Some(l), Some(h)) => pos_52w(c, l, h),
        _ => None,
    };

    Signals {
        rsi14: rsi,
        rsi_state: rsi.map(rsi_state),
        ma_trend: trend,
        ma_label: label,
        pos_52w_pct: pos,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn candle(close: f64) -> Candle {
        Candle { ts: 0, open: close, high: close * 1.01, low: close * 0.99, close, volume: 0 }
    }

    #[test]
    fn rsi_rising_is_100() {
        let c: Vec<f64> = (0..30).map(|i| 100.0 + i as f64).collect();
        assert_eq!(rsi14(&c), Some(100.0));
        assert_eq!(rsi_state(100.0), "overbought");
    }

    #[test]
    fn rsi_falling_is_0() {
        let c: Vec<f64> = (0..30).map(|i| 200.0 - i as f64).collect();
        assert_eq!(rsi14(&c), Some(0.0));
        assert_eq!(rsi_state(0.0), "oversold");
    }

    #[test]
    fn rsi_mixed_neutral_and_thresholds() {
        let mut c = Vec::new();
        let mut p = 100.0;
        for i in 0..40 {
            p += if i % 2 == 0 { 1.5 } else { -1.0 };
            c.push(p);
        }
        let r = rsi14(&c).unwrap();
        assert!(r > 30.0 && r < 70.0, "rsi={}", r);
        assert_eq!(rsi_state(r), "neutral");
        assert_eq!(rsi_state(70.0), "overbought");
        assert_eq!(rsi_state(30.0), "oversold");
        assert_eq!(rsi_state(69.9), "neutral");
    }

    #[test]
    fn rsi_insufficient_is_none() {
        let c: Vec<f64> = (0..14).map(|i| 100.0 + i as f64).collect();
        assert_eq!(rsi14(&c), None);
        let c15: Vec<f64> = (0..15).map(|i| 100.0 + i as f64).collect();
        assert!(rsi14(&c15).is_some());
    }

    #[test]
    fn ma_bull_bear_mixed() {
        let up: Vec<f64> = (0..70).map(|i| 100.0 + i as f64).collect();
        assert_eq!(ma_trend(&up), (Some("bull"), "정배열"));
        let down: Vec<f64> = (0..70).map(|i| 200.0 - i as f64).collect();
        assert_eq!(ma_trend(&down), (Some("bear"), "역배열"));
        // 상승 후 급락: close < MA20 이지만 MA20 > MA60 → 혼조
        let mut mixed: Vec<f64> = (0..65).map(|i| 100.0 + i as f64).collect();
        for _ in 0..5 {
            mixed.push(mixed.last().unwrap() - 12.0);
        }
        assert_eq!(ma_trend(&mixed), (Some("mixed"), "혼조"));
    }

    #[test]
    fn ma_20_to_59_and_under_20() {
        let up: Vec<f64> = (0..30).map(|i| 100.0 + i as f64).collect();
        assert_eq!(ma_trend(&up), (Some("above_ma20"), "MA20 상회"));
        let down: Vec<f64> = (0..30).map(|i| 200.0 - i as f64).collect();
        assert_eq!(ma_trend(&down), (Some("below_ma20"), "MA20 하회"));
        let short: Vec<f64> = (0..19).map(|i| 100.0 + i as f64).collect();
        assert_eq!(ma_trend(&short), (None, ""));
    }

    #[test]
    fn pos_52w_cases() {
        assert_eq!(pos_52w(100.0, 100.0, 200.0), Some(0.0));
        assert_eq!(pos_52w(150.0, 100.0, 200.0), Some(50.0));
        assert_eq!(pos_52w(200.0, 100.0, 200.0), Some(100.0));
        assert_eq!(pos_52w(250.0, 100.0, 200.0), Some(100.0));
        assert_eq!(pos_52w(50.0, 100.0, 200.0), Some(0.0));
        assert_eq!(pos_52w(150.0, 200.0, 200.0), None);
        assert_eq!(pos_52w(150.0, 210.0, 200.0), None);
    }

    #[test]
    fn compute_daily_then_intraday_uses_cache() {
        let candles: Vec<Candle> = (0..65).map(|i| candle(100.0 + i as f64)).collect();
        let s = compute_signals("TESTCACHE", "3M", &candles, Some(164.0), Some(90.0), Some(190.0));
        assert_eq!(s.ma_trend, Some("bull"));
        assert_eq!(s.rsi_state, Some("overbought"));
        assert_eq!(s.pos_52w_pct, Some(74.0));
        let intraday: Vec<Candle> = vec![candle(1.0), candle(2.0)];
        let s2 = compute_signals("TESTCACHE", "1D", &intraday, Some(165.0), Some(90.0), Some(190.0));
        assert_eq!(s2.ma_trend, Some("bull"));
        assert!(s2.rsi14.is_some());
        let s3 = compute_signals("NOSUCHCACHE", "1D", &intraday, Some(150.0), Some(100.0), Some(200.0));
        assert_eq!(s3.rsi14, None);
        assert_eq!(s3.ma_trend, None);
        assert_eq!(s3.pos_52w_pct, Some(50.0));
    }

    #[test]
    fn daily_range_includes_one_year_but_not_weekly_or_monthly() {
        assert!(is_daily_range("1M"));
        assert!(is_daily_range("3M"));
        assert!(is_daily_range("1Y"));
        assert!(is_daily_range("1y"));
        assert!(!is_daily_range("1D"));
        assert!(!is_daily_range("1W"));
        assert!(!is_daily_range("5Y"));
        assert!(!is_daily_range("MAX"));
        assert!(!is_daily_range("max"));
    }

    #[test]
    fn one_year_daily_signals_cache_and_survive_five_year_weekly() {
        let daily: Vec<Candle> = (0..80).map(|i| candle(100.0 + i as f64)).collect();
        let s = compute_signals("TEST1YCACHE", "1Y", &daily, Some(179.0), Some(90.0), Some(190.0));
        assert_eq!(s.ma_trend, Some("bull"));
        assert_eq!(s.rsi_state, Some("overbought"));

        // 주봉 종가를 일봉 RSI/이평으로 오인하면 안 된다. 캐시된 일봉을 써야 한다.
        let weekly: Vec<Candle> = vec![candle(1.0), candle(2.0), candle(3.0)];
        let s5 = compute_signals("TEST1YCACHE", "5Y", &weekly, Some(180.0), Some(90.0), Some(190.0));
        assert_eq!(s5.ma_trend, Some("bull"));
        assert!(s5.rsi14.is_some());
        assert_eq!(s5.rsi_state, Some("overbought"));
    }

    #[test]
    fn weekly_and_monthly_without_daily_cache_do_not_crash_or_fake_daily_signals() {
        let weekly: Vec<Candle> = (0..80).map(|i| candle(50.0 + i as f64)).collect();
        let s5 = compute_signals("NOSUCH5Y", "5Y", &weekly, Some(129.0), Some(40.0), Some(140.0));
        assert_eq!(s5.rsi14, None);
        assert_eq!(s5.ma_trend, None);
        assert_eq!(s5.ma_label, "");
        assert_eq!(s5.pos_52w_pct, Some(89.0));

        let monthly: Vec<Candle> = (0..40).map(|i| candle(80.0 + i as f64)).collect();
        let smax = compute_signals("NOSUCHMAX", "MAX", &monthly, Some(119.0), Some(70.0), Some(130.0));
        assert_eq!(smax.rsi14, None);
        assert_eq!(smax.ma_trend, None);
        assert_eq!(smax.ma_label, "");
        assert!(smax.pos_52w_pct.is_some());
    }
}

use std::sync::{Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};

pub const REMOTE_PRESETS_URL: &str =
    "https://raw.githubusercontent.com/simadeit/k-terminal/presets-data/presets/latest.json";

const EMBEDDED_PRESETS_JSON: &str = include_str!("presets_fallback.json");
const CACHE_TTL_SECS: i64 = 600;
const MAX_AGE_DAYS: i64 = 30;
const STALE_AGE_DAYS: i64 = 7;

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PriceLevel {
    pub price: f64,
    pub label: String,
    pub kind: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ChartPreset {
    pub id: String,
    pub ticker: String,
    pub stance: String,
    pub title_ko: String,
    pub summary_ko: String,
    #[serde(default)]
    pub indicators: Vec<String>,
    #[serde(default)]
    pub levels: Vec<PriceLevel>,
    pub author_handle: String,
    #[serde(default)]
    pub author_name: String,
    pub posted_at_kst: String,
    pub source_url: String,
    #[serde(default)]
    pub normalized_ticker: String,
    #[serde(default)]
    pub age_days: i64,
    #[serde(default)]
    pub stale: bool,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PresetFeed {
    pub schema_version: String,
    pub updated_at: String,
    #[serde(default)]
    pub disclaimer: String,
    #[serde(default)]
    pub presets: Vec<ChartPreset>,
}

struct PresetCache {
    etag: Option<String>,
    raw_feed: Option<PresetFeed>,
    last_fetch_ts: i64,
}

static CACHE: OnceLock<Mutex<PresetCache>> = OnceLock::new();

fn cache_lock() -> &'static Mutex<PresetCache> {
    CACHE.get_or_init(|| {
        Mutex::new(PresetCache {
            etag: None,
            raw_feed: None,
            last_fetch_ts: 0,
        })
    })
}

fn now_unix_secs() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

/// Normalize ticker strings so variants match cleanly:
/// - "005930.KS", "005930.KQ", "005930" -> "005930"
/// - "BTC-USD", "KRW-BTC", "BTCUSDT", "BTC" -> "BTC"
/// - "SPY", "NVDA", "TSLA" -> "SPY", "NVDA", "TSLA"
pub fn normalize_ticker(raw: &str) -> String {
    let s = raw.trim().to_ascii_uppercase();
    if let Some(rest) = s.strip_prefix("KRW-") {
        return rest.to_string();
    }
    if let Some(rest) = s.strip_suffix("-USD") {
        return rest.to_string();
    }
    if let Some(rest) = s.strip_suffix("USDT") {
        if !rest.is_empty() {
            return rest.to_string();
        }
    }
    if let Some(rest) = s.strip_suffix(".KS") {
        return rest.to_string();
    }
    if let Some(rest) = s.strip_suffix(".KQ") {
        return rest.to_string();
    }
    s
}

pub fn tickers_match(a: &str, b: &str) -> bool {
    let na = normalize_ticker(a);
    let nb = normalize_ticker(b);
    !na.is_empty() && na == nb
}

/// Convert civil date (YYYY, MM, DD) to days since 1970-01-01 (Howard Hinnant algorithm).
fn days_from_civil(y: i64, m: u32, d: u32) -> i64 {
    let y = y - if m <= 2 { 1 } else { 0 };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = (y - era * 400) as u64;
    let m = m as u64;
    let d = d as u64;
    let doy = (153 * (if m > 2 { m - 3 } else { m + 9 }) + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + (doe as i64) - 719_468
}

/// Parse "YYYY-MM-DD HH:MM KST" or "YYYY-MM-DDTHH:MM:SS+09:00" into Unix seconds (UTC).
pub fn parse_kst_timestamp(s: &str) -> Option<i64> {
    let trimmed = s.trim();
    if trimmed.len() < 10 {
        return None;
    }
    let y: i64 = trimmed.get(0..4)?.parse().ok()?;
    let m: u32 = trimmed.get(5..7)?.parse().ok()?;
    let d: u32 = trimmed.get(8..10)?.parse().ok()?;
    if !(1..=12).contains(&m) || !(1..=31).contains(&d) {
        return None;
    }
    let (hh, mm) = if trimmed.len() >= 16 {
        let h: i64 = trimmed.get(11..13).and_then(|v| v.parse().ok()).unwrap_or(0);
        let min: i64 = trimmed.get(14..16).and_then(|v| v.parse().ok()).unwrap_or(0);
        (h.clamp(0, 23), min.clamp(0, 59))
    } else {
        (0, 0)
    };
    let days = days_from_civil(y, m, d);
    // KST is UTC+9
    let utc_secs = days * 86_400 + hh * 3600 + mm * 60 - 9 * 3600;
    Some(utc_secs)
}

pub fn load_embedded_feed() -> PresetFeed {
    serde_json::from_str(EMBEDDED_PRESETS_JSON).unwrap_or(PresetFeed {
        schema_version: "1.0".to_string(),
        updated_at: String::new(),
        disclaimer: "공개 시장 관점 참고용 프리셋이며 투자 자문이나 매매 권유가 아닙니다."
            .to_string(),
        presets: Vec::new(),
    })
}

/// Parse remote JSON string; on any parse error or empty presets, fall back to embedded feed.
pub fn parse_or_fallback_json(raw_json: &str) -> PresetFeed {
    match serde_json::from_str::<PresetFeed>(raw_json) {
        Ok(feed) if !feed.presets.is_empty() => feed,
        _ => load_embedded_feed(),
    }
}

/// Apply ticker normalization and freshness calculation (age_days, stale, >30d filtering).
pub fn finalize_feed(mut feed: PresetFeed, now_ts: i64) -> PresetFeed {
    let mut active = Vec::with_capacity(feed.presets.len());
    for mut p in feed.presets.into_iter() {
        p.normalized_ticker = normalize_ticker(&p.ticker);
        let age_days = match parse_kst_timestamp(&p.posted_at_kst) {
            Some(posted_ts) => ((now_ts - posted_ts) / 86_400).max(0),
            None => 0,
        };
        if age_days > MAX_AGE_DAYS {
            continue;
        }
        p.age_days = age_days;
        p.stale = age_days > STALE_AGE_DAYS;
        active.push(p);
    }
    feed.presets = active;
    feed
}

/// Fetch remote preset feed with ETag/If-None-Match (5s timeout) and embedded fallback.
pub async fn fetch_preset_feed(client: &reqwest::Client) -> PresetFeed {
    let now_ts = now_unix_secs();

    let (cached_etag, cached_feed, is_fresh) = {
        let guard = cache_lock().lock().unwrap_or_else(|e| e.into_inner());
        let fresh =
            guard.raw_feed.is_some() && (now_ts - guard.last_fetch_ts) < CACHE_TTL_SECS;
        (guard.etag.clone(), guard.raw_feed.clone(), fresh)
    };

    if is_fresh {
        if let Some(feed) = cached_feed {
            return finalize_feed(feed, now_ts);
        }
    }

    let mut req = client
        .get(REMOTE_PRESETS_URL)
        .timeout(Duration::from_secs(5))
        .header("User-Agent", "K-Terminal/1.2");
    if let Some(ref etag) = cached_etag {
        req = req.header("If-None-Match", etag);
    }

    let resolved_raw = match req.send().await {
        Ok(resp) => {
            if resp.status() == reqwest::StatusCode::NOT_MODIFIED {
                let mut guard = cache_lock().lock().unwrap_or_else(|e| e.into_inner());
                guard.last_fetch_ts = now_ts;
                guard.raw_feed.clone().unwrap_or_else(load_embedded_feed)
            } else if resp.status().is_success() {
                let new_etag = resp
                    .headers()
                    .get("etag")
                    .and_then(|v| v.to_str().ok())
                    .map(|s| s.to_string());
                match resp.text().await {
                    Ok(body) => match serde_json::from_str::<PresetFeed>(&body) {
                        Ok(feed) if !feed.presets.is_empty() => {
                            let mut guard =
                                cache_lock().lock().unwrap_or_else(|e| e.into_inner());
                            guard.etag = new_etag;
                            guard.raw_feed = Some(feed.clone());
                            guard.last_fetch_ts = now_ts;
                            feed
                        }
                        _ => cached_feed.unwrap_or_else(load_embedded_feed),
                    },
                    Err(_) => cached_feed.unwrap_or_else(load_embedded_feed),
                }
            } else {
                // e.g. 404 before presets-data branch is published -> fallback cleanly
                let fallback = cached_feed.unwrap_or_else(load_embedded_feed);
                let mut guard = cache_lock().lock().unwrap_or_else(|e| e.into_inner());
                guard.raw_feed = Some(fallback.clone());
                guard.last_fetch_ts = now_ts;
                fallback
            }
        }
        Err(_) => cached_feed.unwrap_or_else(load_embedded_feed),
    };

    finalize_feed(resolved_raw, now_ts)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_embedded_json_parses_five_presets() {
        let feed = load_embedded_feed();
        assert_eq!(feed.schema_version, "1.0");
        assert_eq!(feed.presets.len(), 5);
        assert!(feed.presets.iter().any(|p| tickers_match(&p.ticker, "005930.KS")));
        assert!(feed.presets.iter().any(|p| tickers_match(&p.ticker, "SPY")));
        assert!(feed.presets.iter().any(|p| tickers_match(&p.ticker, "BTC-USD")));
        assert!(feed.presets.iter().any(|p| tickers_match(&p.ticker, "KRW-BTC")));
        assert!(feed.presets.iter().any(|p| tickers_match(&p.ticker, "TSLA")));
        assert!(feed.presets.iter().any(|p| tickers_match(&p.ticker, "NVDA")));
    }

    #[test]
    fn test_ticker_normalization() {
        assert_eq!(normalize_ticker("005930.KS"), "005930");
        assert_eq!(normalize_ticker("005930.KQ"), "005930");
        assert_eq!(normalize_ticker("005930"), "005930");
        assert_eq!(normalize_ticker("KRW-BTC"), "BTC");
        assert_eq!(normalize_ticker("BTC-USD"), "BTC");
        assert_eq!(normalize_ticker("btcusdt"), "BTC");
        assert!(tickers_match("005930.KS", "005930"));
        assert!(tickers_match("KRW-BTC", "BTC"));
        assert!(tickers_match("BTC-USD", "BTC"));
        assert!(!tickers_match("SPY", "QQQ"));
    }

    #[test]
    fn test_freshness_stale_and_expiry() {
        // Reference "now": 2026-12-19 16:00 KST
        let now_ts = parse_kst_timestamp("2026-12-19 16:00 KST").unwrap();
        let feed = load_embedded_feed();
        let finalized = finalize_feed(feed, now_ts);

        // 005930 posted 2026-12-18 09:11 KST -> age 1 day, not stale
        let samsung = finalized
            .presets
            .iter()
            .find(|p| p.normalized_ticker == "005930")
            .expect("samsung preset");
        assert_eq!(samsung.age_days, 1);
        assert!(!samsung.stale);

        // TSLA posted 2026-12-02 15:47 KST -> age 17 days, stale = true
        let tsla = finalized
            .presets
            .iter()
            .find(|p| p.normalized_ticker == "TSLA")
            .expect("tsla preset");
        assert_eq!(tsla.age_days, 17);
        assert!(tsla.stale);

        // 35 days after 2026-12-02 -> TSLA should be hidden (>30 days)
        let future_ts = parse_kst_timestamp("2027-01-06 16:00 KST").unwrap();
        let expired = finalize_feed(load_embedded_feed(), future_ts);
        assert!(
            !expired.presets.iter().any(|p| p.normalized_ticker == "TSLA"),
            "TSLA preset older than 30 days must be filtered out"
        );
        // 005930 posted 2026-12-18 -> 19 days old on 2027-01-06 -> kept & stale
        let s2 = expired
            .presets
            .iter()
            .find(|p| p.normalized_ticker == "005930")
            .expect("samsung still active");
        assert!(s2.stale);
    }

    #[test]
    fn test_corrupted_remote_json_falls_back_to_embedded() {
        let fb1 = parse_or_fallback_json("{not valid json!!!");
        assert_eq!(fb1.presets.len(), 5);

        let fb2 = parse_or_fallback_json(r#"{"schema_version":"1.0","updated_at":"","presets":[]}"#);
        assert_eq!(fb2.presets.len(), 5);
    }

    #[test]
    fn test_neutral_stance_and_author_name_parsing() {
        let raw = r###"{"schema_version":"1.0","updated_at":"2026-12-21T10:47:00+09:00","presets":[
          {"id":"n1","ticker":"BTC","stance":"neutral","title_ko":"중립 관점","summary_ko":"방향성 확인 전 관망","indicators":["RSI"],"levels":[],
           "author_handle":"@neutral_author","author_name":"Neutral Author","posted_at_kst":"2026-12-20 09:00 KST","source_url":"https://x.com/neutral_author/status/1"},
          {"id":"n2","ticker":"TSLA","stance":"bull","title_ko":"이름 없음","summary_ko":"작성자 이름 없음",
           "author_handle":"@noname","posted_at_kst":"2026-12-20 09:00 KST","source_url":""}
        ]}"###;
        let feed = parse_or_fallback_json(raw);
        assert_eq!(feed.presets.len(), 2);
        assert_eq!(feed.presets[0].stance, "neutral");
        assert_eq!(feed.presets[0].author_name, "Neutral Author");
        // author_name 누락 시 빈 문자열 (UI에서 author_handle 폴백)
        assert_eq!(feed.presets[1].author_name, "");
        assert_eq!(feed.presets[1].author_handle, "@noname");
        let json = serde_json::to_string(&feed).unwrap();
        assert!(json.contains("\"author_name\":\"Neutral Author\""));
    }

    #[test]
    fn test_default_remote_presets_url_points_to_simadeit_org() {
        assert_eq!(
            REMOTE_PRESETS_URL,
            "https://raw.githubusercontent.com/simadeit/k-terminal/presets-data/presets/latest.json"
        );
    }
}

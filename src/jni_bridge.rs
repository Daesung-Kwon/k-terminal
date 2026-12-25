use std::collections::HashMap;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::sync::OnceLock;
use std::time::{SystemTime, UNIX_EPOCH};

use jni::objects::{JClass, JString};
use jni::sys::{jint, jlong, jstring};
use jni::JNIEnv;
use serde::Serialize;

use crate::alerts::{evaluate_alerts, AlertRule, TriggeredAlert};
use crate::eco::{upcoming_eco_events, EcoEvent};
use crate::market::us_market_session;
use crate::models::{BoardKind, Candle, MetricItem, NewsItem, Quote, SourceKind, SparkPoint};
use crate::presets::{metric_guide, KR_BOARD, MACRO_CRYPTO_BOARD, US_BOARD};
use crate::providers::fundamentals::Fundamentals;
use crate::providers::yahoo::{resolve_session_open, YahooExtraMeta};
use crate::providers::{FreePublicProvider, MarketDataProvider};
use crate::search::{dictionary, search_symbols};
use crate::signals::{compute_signals, Signals};
use crate::themes::{compute_theme_summaries, ThemeSummary};

static RUNTIME: OnceLock<tokio::runtime::Runtime> = OnceLock::new();
static PROVIDER: OnceLock<Result<FreePublicProvider, String>> = OnceLock::new();

fn shared_provider() -> Result<&'static FreePublicProvider, String> {
    PROVIDER
        .get_or_init(|| FreePublicProvider::try_default().map_err(|e| e.to_string()))
        .as_ref()
        .map_err(|e| e.clone())
}

fn runtime() -> &'static tokio::runtime::Runtime {
    RUNTIME.get_or_init(|| {
        tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .build()
            .expect("failed to build tokio runtime")
    })
}

fn now_ts() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

#[derive(Serialize)]
struct BoardsPayload {
    ok: bool,
    updated_ts: i64,
    error: Option<String>,
    us_session: String,
    us_session_ko: String,
    usd_krw: Option<f64>,
    us: Vec<Quote>,
    kr: Vec<Quote>,
    macro_crypto: Vec<Quote>,
    headlines: Vec<NewsItem>,
    themes: Vec<ThemeSummary>,
    eco_events: Vec<EcoEvent>,
}

#[derive(Serialize)]
struct SearchItemPayload {
    symbol: String,
    name_ko: String,
    board: String,
    source: String,
}

#[derive(Serialize)]
struct SearchPayload {
    ok: bool,
    items: Vec<SearchItemPayload>,
}

#[derive(Serialize)]
struct DetailPayload {
    ok: bool,
    error: Option<String>,
    range: String,
    quote: Option<Quote>,
    prev_close: Option<f64>,
    open: Option<f64>,
    day_high: Option<f64>,
    day_low: Option<f64>,
    volume: Option<u64>,
    points: Vec<SparkPoint>,
    candles: Vec<Candle>,
    metrics: Vec<MetricItem>,
    news: Vec<NewsItem>,
    /// v1.3.0 시그널 스트립 (RSI14 · 이평선 배열 · 52주 위치)
    signals: Signals,
}

#[derive(Serialize)]
struct AlertEvalPayload {
    ok: bool,
    triggered: Vec<TriggeredAlert>,
    rules: Vec<AlertRule>,
}

fn format_commas(n: u64) -> String {
    let s = n.to_string();
    let bytes = s.as_bytes();
    let mut out = String::with_capacity(s.len() + s.len() / 3);
    for (i, &b) in bytes.iter().enumerate() {
        if i > 0 && (bytes.len() - i) % 3 == 0 {
            out.push(',');
        }
        out.push(b as char);
    }
    out
}

fn format_price_val(price: f64, currency: &str) -> String {
    if currency.eq_ignore_ascii_case("KRW") || price >= 10_000.0 {
        format_commas(price.round().max(0.0) as u64)
    } else {
        format!("{:.2}", price)
    }
}

fn format_volume_for_symbol(v: u64, currency: &str, symbol: &str) -> String {
    if v == 0 {
        return "-".to_string();
    }
    let upper = symbol.to_ascii_uppercase();
    if let Some(coin) = upper.strip_prefix("KRW-") {
        let base = if v >= 100_000_000 {
            format!("{:.1}억", v as f64 / 100_000_000.0)
        } else if v >= 10_000 {
            format!("{:.1}만", v as f64 / 10_000.0)
        } else {
            format_commas(v)
        };
        return format!("{} {}", base, coin);
    }
    format_volume_compact(v, currency)
}

fn format_volume_compact(v: u64, currency: &str) -> String {
    if currency.eq_ignore_ascii_case("KRW") {
        if v >= 100_000_000 {
            format!("{:.1}억", v as f64 / 100_000_000.0)
        } else if v >= 10_000 {
            format!("{:.1}만", v as f64 / 10_000.0)
        } else {
            format_commas(v)
        }
    } else if v >= 1_000_000_000 {
        format!("{:.1}B", v as f64 / 1_000_000_000.0)
    } else if v >= 1_000_000 {
        format!("{:.1}M", v as f64 / 1_000_000.0)
    } else if v >= 1_000 {
        format!("{:.1}K", v as f64 / 1_000.0)
    } else {
        format_commas(v)
    }
}

pub fn build_metrics(
    extra: &YahooExtraMeta,
    fund: &Fundamentals,
    quote: Option<&Quote>,
) -> Vec<MetricItem> {
    let currency = quote.map(|q| q.currency.as_str()).unwrap_or("");
    let w52 = match (extra.fifty_two_week_low, extra.fifty_two_week_high) {
        (Some(lo), Some(hi)) => format!(
            "{} / {}",
            format_price_val(lo, currency),
            format_price_val(hi, currency)
        ),
        _ => "-".to_string(),
    };
    let symbol = quote.map(|q| q.symbol.as_str()).unwrap_or("");
    let vol = extra
        .volume
        .filter(|&v| v > 0)
        .or_else(|| quote.and_then(|q| q.volume).filter(|&v| v > 0))
        .map(|v| format_volume_for_symbol(v, currency, symbol))
        .unwrap_or_else(|| "-".to_string());
    let prev = extra
        .prev_close
        .filter(|&v| v > 0.0)
        .map(|v| format_price_val(v, currency))
        .unwrap_or_else(|| "-".to_string());
    let chg = quote
        .map(|q| {
            let sign = if q.change_pct > 0.005 {
                "+"
            } else if q.change_pct < -0.005 {
                "-"
            } else {
                ""
            };
            format!(
                "{}{} ({}{:.2}%)",
                sign,
                format_price_val(q.change.abs(), currency),
                sign,
                q.change_pct.abs()
            )
        })
        .unwrap_or_else(|| "-".to_string());

    let defs = [
        ("PER", "PER", fund.per.clone().unwrap_or_else(|| "-".to_string())),
        ("PBR", "PBR", fund.pbr.clone().unwrap_or_else(|| "-".to_string())),
        ("EPS", "EPS", fund.eps.clone().unwrap_or_else(|| "-".to_string())),
        ("MCAP", "시총", fund.market_cap.clone().unwrap_or_else(|| "-".to_string())),
        ("DIV", "배당", fund.dividend_yield.clone().unwrap_or_else(|| "-".to_string())),
        ("52W", "52주 범위", w52),
        ("VOL", "거래량", vol),
        ("PREV", "전일종가", prev),
        ("CHG", "등락폭", chg),
    ];

    defs.into_iter()
        .map(|(code, label_ko, value)| MetricItem {
            code: code.to_string(),
            label_ko: label_ko.to_string(),
            value,
            guide_ko: metric_guide(code).unwrap_or("").to_string(),
        })
        .collect()
}

async fn fetch_boards_with_provider<P: MarketDataProvider>(provider: &P, ts: i64) -> BoardsPayload {
    let sess = us_market_session(ts);
    let eco_events = upcoming_eco_events(ts, 16);

    let mut yahoo_pairs: Vec<(&str, &str)> = Vec::new();
    let mut upbit_markets: Vec<&str> = Vec::new();

    for entry in US_BOARD
        .iter()
        .chain(KR_BOARD.iter())
        .chain(MACRO_CRYPTO_BOARD.iter())
    {
        match entry.source {
            SourceKind::Yahoo => yahoo_pairs.push((entry.symbol, entry.name_ko)),
            SourceKind::Upbit => upbit_markets.push(entry.symbol),
        }
    }

    let (yahoo_res, upbit_res, headlines) = tokio::join!(
        provider.fetch_yahoo_quotes(&yahoo_pairs),
        async {
            if upbit_markets.is_empty() {
                Ok(vec![])
            } else {
                provider.fetch_upbit_quotes(&upbit_markets).await
            }
        },
        provider.fetch_board_headlines(),
    );

    let mut map: HashMap<String, Quote> = HashMap::new();
    let mut errors: Vec<String> = Vec::new();

    for (sym, res) in yahoo_res {
        match res {
            Ok(chart) => {
                map.insert(sym, chart.quote);
            }
            Err(e) => {
                if !sym.is_empty() {
                    errors.push(format!("{}: {}", sym, e));
                }
            }
        }
    }

    match upbit_res {
        Ok(quotes) => {
            for q in quotes {
                map.insert(q.symbol.clone(), q);
            }
        }
        Err(e) => errors.push(format!("Upbit: {}", e)),
    }

    let collect_board = |entries: &[crate::models::SymbolEntry]| -> Vec<Quote> {
        entries
            .iter()
            .filter_map(|e| map.get(e.symbol).cloned())
            .collect()
    };

    let us = collect_board(US_BOARD);
    let kr = collect_board(KR_BOARD);
    let macro_crypto = collect_board(MACRO_CRYPTO_BOARD);
    let total = us.len() + kr.len() + macro_crypto.len();

    let usd_krw = map
        .get("KRW=X")
        .map(|q| q.price)
        .filter(|&p| p > 0.0);

    let all_quotes: Vec<Quote> = us
        .iter()
        .chain(kr.iter())
        .chain(macro_crypto.iter())
        .cloned()
        .collect();
    let themes = compute_theme_summaries(&all_quotes);

    BoardsPayload {
        ok: total > 0,
        updated_ts: ts,
        error: if errors.is_empty() {
            None
        } else {
            Some(format!("{}건 실패", errors.len()))
        },
        us_session: sess.as_code().to_string(),
        us_session_ko: sess.label_ko().to_string(),
        usd_krw,
        us,
        kr,
        macro_crypto,
        headlines,
        themes,
        eco_events,
    }
}

pub fn fetch_boards_json_str() -> String {
    let ts = now_ts();
    let payload = runtime().block_on(async {
        let provider = match shared_provider() {
            Ok(p) => p,
            Err(e) => {
                let sess = us_market_session(ts);
                return BoardsPayload {
                    ok: false,
                    updated_ts: ts,
                    error: Some(format!("HTTP 클라이언트 오류: {}", e)),
                    us_session: sess.as_code().to_string(),
                    us_session_ko: sess.label_ko().to_string(),
                    usd_krw: None,
                    us: vec![],
                    kr: vec![],
                    macro_crypto: vec![],
                    headlines: vec![],
                    themes: compute_theme_summaries(&[]),
                    eco_events: upcoming_eco_events(ts, 16),
                };
            }
        };
        fetch_boards_with_provider(provider, ts).await
    });

    serde_json::to_string(&payload).unwrap_or_else(|_| {
        r#"{"ok":false,"updated_ts":0,"error":"직렬화 실패","us_session":"CLOSED","us_session_ko":"휴장","usd_krw":null,"us":[],"kr":[],"macro_crypto":[],"headlines":[],"themes":[],"eco_events":[]}"#.to_string()
    })
}

pub fn search_symbols_json_str(query: &str) -> String {
    let items = search_symbols(query)
        .into_iter()
        .map(|e| SearchItemPayload {
            symbol: e.symbol.to_string(),
            name_ko: e.name_ko.to_string(),
            board: match e.board {
                BoardKind::Us => "US",
                BoardKind::Kr => "KR",
                BoardKind::MacroCrypto => "MACRO",
            }
            .to_string(),
            source: match e.source {
                SourceKind::Yahoo => "Yahoo",
                SourceKind::Upbit => "Upbit",
            }
            .to_string(),
        })
        .collect();

    let payload = SearchPayload { ok: true, items };
    serde_json::to_string(&payload).unwrap_or_else(|_| r#"{"ok":false,"items":[]}"#.to_string())
}

pub fn fetch_detail_json_str(symbol: &str, range: &str) -> String {
    let sym = symbol.trim();
    let rng = if range.trim().is_empty() { "1D" } else { range.trim() };

    let entry_opt = dictionary()
        .into_iter()
        .find(|e| e.symbol.eq_ignore_ascii_case(sym));
    let name_ko = entry_opt.map(|e| e.name_ko).unwrap_or(sym);
    let source = entry_opt
        .map(|e| e.source)
        .unwrap_or_else(|| {
            if sym.to_ascii_uppercase().starts_with("KRW-") {
                SourceKind::Upbit
            } else {
                SourceKind::Yahoo
            }
        });

    let payload = runtime().block_on(async {
        let provider = match shared_provider() {
            Ok(p) => p,
            Err(e) => {
                return DetailPayload {
                    ok: false,
                    error: Some(format!("HTTP 클라이언트 오류: {}", e)),
                    range: rng.to_string(),
                    quote: None,
                    prev_close: None,
                    open: None,
                    day_high: None,
                    day_low: None,
                    volume: None,
                    points: vec![],
                    candles: vec![],
                    metrics: build_metrics(&YahooExtraMeta::default(), &Fundamentals::default(), None),
                    news: vec![],
                    signals: Signals::empty(),
                };
            }
        };

        match source {
            SourceKind::Upbit => {
                let market = sym.to_ascii_uppercase();
                let markets = [market.as_str()];
                let (ticker_res, candles_res, news) = tokio::join!(
                    provider.fetch_upbit_quotes(&markets),
                    provider.fetch_upbit_candles(&market, rng),
                    provider.fetch_symbol_news(name_ko),
                );
                let quote = ticker_res.ok().and_then(|mut v| v.pop());
                let (candles, points) = candles_res.unwrap_or_default();
                let mut extra = YahooExtraMeta::default();
                if let Some(q) = &quote {
                    extra.prev_close = Some(q.price - q.change);
                    extra.volume = q.volume;
                }
                if let Some(last) = candles.last() {
                    extra.open = resolve_session_open(rng, &candles, Some(last.open));
                    extra.day_high = Some(candles.iter().map(|c| c.high).fold(f64::MIN, f64::max));
                    extra.day_low = Some(candles.iter().map(|c| c.low).fold(f64::MAX, f64::min));
                }
                let metrics = build_metrics(&extra, &Fundamentals::default(), quote.as_ref());
                let upbit_signals = {
                    let cur = quote.as_ref().map(|q| q.price);
                    compute_signals(&market, rng, &candles, cur, None, None)
                };
                DetailPayload {
                    ok: quote.is_some(),
                    error: if quote.is_some() { None } else { Some("업비트 조회 실패".into()) },
                    range: rng.to_string(),
                    prev_close: extra.prev_close,
                    open: extra.open,
                    day_high: extra.day_high,
                    day_low: extra.day_low,
                    volume: extra.volume,
                    quote,
                    points,
                    candles,
                    metrics,
                    news,
                    signals: upbit_signals,
                }
            }
            SourceKind::Yahoo => {
                let (chart_res, fund, news) = tokio::join!(
                    provider.fetch_yahoo_detail(sym, name_ko, rng),
                    provider.fetch_fundamentals(sym),
                    provider.fetch_symbol_news(name_ko),
                );
                match chart_res {
                    Ok((chart, extra)) => {
                        let metrics = build_metrics(&extra, &fund, Some(&chart.quote));
                        let yahoo_signals = compute_signals(
                            sym,
                            rng,
                            &chart.candles,
                            Some(chart.quote.price),
                            extra.fifty_two_week_low,
                            extra.fifty_two_week_high,
                        );
                        DetailPayload {
                            ok: true,
                            error: None,
                            range: rng.to_string(),
                            prev_close: extra.prev_close,
                            open: extra.open,
                            day_high: extra.day_high,
                            day_low: extra.day_low,
                            volume: extra.volume,
                            quote: Some(chart.quote),
                            points: chart.points,
                            candles: chart.candles,
                            metrics,
                            news,
                            signals: yahoo_signals,
                        }
                    }
                    Err(e) => DetailPayload {
                        ok: false,
                        error: Some(format!("시세 조회 실패: {}", e)),
                        range: rng.to_string(),
                        quote: None,
                        prev_close: None,
                        open: None,
                        day_high: None,
                        day_low: None,
                        volume: None,
                        points: vec![],
                        candles: vec![],
                        metrics: build_metrics(&YahooExtraMeta::default(), &fund, None),
                        news,
                        signals: Signals::empty(),
                    },
                }
            }
        }
    });

    serde_json::to_string(&payload).unwrap_or_else(|_| {
        r#"{"ok":false,"error":"직렬화 실패","range":"1D","points":[],"candles":[],"metrics":[],"news":[]}"#.to_string()
    })
}

pub fn evaluate_alerts_json_str(quotes_json: &str, rules_json: &str, ts: i64) -> String {
    let quotes: Vec<Quote> = serde_json::from_str(quotes_json).unwrap_or_default();
    let mut rules: Vec<AlertRule> = serde_json::from_str(rules_json).unwrap_or_default();
    let effective_ts = if ts > 0 { ts } else { now_ts() };
    let triggered = evaluate_alerts(&quotes, &mut rules, effective_ts);
    let payload = AlertEvalPayload {
        ok: true,
        triggered,
        rules,
    };
    serde_json::to_string(&payload)
        .unwrap_or_else(|_| r#"{"ok":false,"triggered":[],"rules":[]}"#.to_string())
}

pub fn get_preset_feed_json_str() -> String {
    let feed = match shared_provider() {
        Ok(provider) => runtime().block_on(provider.fetch_preset_feed()),
        Err(_) => crate::providers::presets::finalize_feed(
            crate::providers::presets::load_embedded_feed(),
            now_ts(),
        ),
    };
    serde_json::to_string(&feed).unwrap_or_else(|_| {
        r#"{"schema_version":"1.0","updated_at":"","disclaimer":"","presets":[]}"#.to_string()
    })
}

fn to_jstring(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s)
        .map(|js| js.into_raw())
        .unwrap_or(std::ptr::null_mut())
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_fetchBoardsJson(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let out = catch_unwind(AssertUnwindSafe(fetch_boards_json_str))
        .unwrap_or_else(|_| r#"{"ok":false,"updated_ts":0,"error":"내부 패닉","us_session":"CLOSED","us_session_ko":"휴장","usd_krw":null,"us":[],"kr":[],"macro_crypto":[],"headlines":[],"themes":[],"eco_events":[]}"#.to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_searchSymbolsJson(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
) -> jstring {
    let q: String = env
        .get_string(&query)
        .map(|s| s.into())
        .unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| search_symbols_json_str(&q)))
        .unwrap_or_else(|_| r#"{"ok":false,"items":[]}"#.to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_fetchDetailJson(
    mut env: JNIEnv,
    _class: JClass,
    symbol: JString,
    range: JString,
) -> jstring {
    let sym: String = env
        .get_string(&symbol)
        .map(|s| s.into())
        .unwrap_or_default();
    let rng: String = env
        .get_string(&range)
        .map(|s| s.into())
        .unwrap_or_else(|_| "1D".to_string());
    let out = catch_unwind(AssertUnwindSafe(|| fetch_detail_json_str(&sym, &rng)))
        .unwrap_or_else(|_| r#"{"ok":false,"error":"내부 패닉","range":"1D","points":[],"candles":[],"metrics":[],"news":[]}"#.to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_evaluateAlertsJson(
    mut env: JNIEnv,
    _class: JClass,
    quotes_json: JString,
    rules_json: JString,
    now_ts_arg: jlong,
) -> jstring {
    let qj: String = env
        .get_string(&quotes_json)
        .map(|s| s.into())
        .unwrap_or_else(|_| "[]".to_string());
    let rj: String = env
        .get_string(&rules_json)
        .map(|s| s.into())
        .unwrap_or_else(|_| "[]".to_string());
    let out = catch_unwind(AssertUnwindSafe(|| evaluate_alerts_json_str(&qj, &rj, now_ts_arg as i64)))
        .unwrap_or_else(|_| r#"{"ok":false,"triggered":[],"rules":[]}"#.to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_getPresetFeedJson(
    mut env: JNIEnv,
    _class: JClass,
) -> jstring {
    let out = catch_unwind(AssertUnwindSafe(get_preset_feed_json_str)).unwrap_or_else(|_| {
        r#"{"schema_version":"1.0","updated_at":"","disclaimer":"","presets":[]}"#.to_string()
    });
    to_jstring(&mut env, &out)
}

/// v1.2.2 기사 도입부 미리보기. 반환 JSON: {"ok":bool,"excerpt":String,"reason":String}
fn article_preview_json_str(url: &str) -> String {
    let preview = runtime().block_on(crate::providers::article_preview::get_article_preview(url));
    serde_json::to_string(&preview)
        .unwrap_or_else(|_| r#"{"ok":false,"excerpt":"","reason":"serialize"}"#.to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_getArticlePreviewJson(
    mut env: JNIEnv,
    _class: JClass,
    url: JString,
) -> jstring {
    let u: String = env.get_string(&url).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| article_preview_json_str(&u)))
        .unwrap_or_else(|_| r#"{"ok":false,"excerpt":"","reason":"panic"}"#.to_string());
    to_jstring(&mut env, &out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_search_symbols_json_contains_samsung() {
        let json = search_symbols_json_str("ㅅㅅ");
        let v: serde_json::Value = serde_json::from_str(&json).expect("valid json");
        assert_eq!(v["ok"], true);
        let items = v["items"].as_array().expect("items array");
        assert!(items.iter().any(|i| i["symbol"] == "005930.KS"));
    }

    #[test]
    fn test_evaluate_alerts_json_str_roundtrip() {
        let quotes = r#"[{"symbol":"TSLA","name_ko":"테슬라","price":420.0,"change":15.0,"change_pct":3.7,"currency":"USD","delayed":false,"updated_ts":1000}]"#;
        let rules = r#"[{"id":"a1","symbol":"TSLA","name":"테슬라","kind":"PctMove","threshold":3.0,"cooldown_min":15,"last_triggered_ts":0,"enabled":true}]"#;
        let out = evaluate_alerts_json_str(quotes, rules, 5000);
        let v: serde_json::Value = serde_json::from_str(&out).expect("valid json");
        assert_eq!(v["ok"], true);
        assert_eq!(v["triggered"].as_array().unwrap().len(), 1);
        assert_eq!(v["rules"][0]["last_triggered_ts"], 5000);
    }

    #[test]
    fn test_build_metrics_returns_8_items_with_fundamentals() {
        let extra = YahooExtraMeta {
            prev_close: Some(245.0),
            fifty_two_week_low: Some(150.0),
            fifty_two_week_high: Some(300.0),
            volume: Some(12_345_678),
            ..Default::default()
        };
        let fund = Fundamentals {
            per: Some("12.3배".into()),
            pbr: Some("1.1배".into()),
            eps: Some("4,500원".into()),
            market_cap: Some("350조".into()),
                    dividend_yield: None,
        };
        let quote = Quote {
            symbol: "005930.KS".into(),
            name_ko: "삼성전자".into(),
            price: 60000.0,
            change: 1000.0,
            change_pct: 1.69,
            currency: "KRW".into(),
            delayed: true,
            updated_ts: 0,
            volume: Some(12_345_678),
            sparkline: vec![],
            session: None,
        };
        let metrics = build_metrics(&extra, &fund, Some(&quote));
        assert_eq!(metrics.len(), 9);
        assert_eq!(metrics[0].code, "PER");
        assert_eq!(metrics[0].value, "12.3배");
        assert!(!metrics[0].guide_ko.starts_with("PER:"));
        assert_eq!(metrics[6].code, "VOL");
        assert_eq!(metrics[6].value, "1234.6만");
    }
}

#[cfg(test)]
mod metrics_v111_tests {
    use super::*;

    #[test]
    fn test_build_metrics_div_fx_zero_vol_and_crypto_unit() {
        let fx_q = Quote {
            symbol: "KRW=X".to_string(),
            name_ko: "원/달러".to_string(),
            price: 1347.0,
            change: 7.14,
            change_pct: 0.53,
            currency: "KRW".to_string(),
            delayed: true,
            updated_ts: 0,
            volume: Some(0),
            sparkline: vec![],
            session: None,
        };
        let extra_zero = YahooExtraMeta {
            volume: Some(0),
            ..Default::default()
        };
        let m_fx = build_metrics(&extra_zero, &Fundamentals::default(), Some(&fx_q));
        assert_eq!(m_fx.iter().find(|x| x.code == "VOL").unwrap().value, "-");

        let btc_q = Quote {
            symbol: "KRW-BTC".to_string(),
            name_ko: "비트코인".to_string(),
            price: 130_000_000.0,
            change: 1_000_000.0,
            change_pct: 0.77,
            currency: "KRW".to_string(),
            delayed: false,
            updated_ts: 0,
            volume: Some(2345),
            sparkline: vec![],
            session: None,
        };
        let fund = Fundamentals {
            per: Some("15.06배".into()),
            pbr: Some("12.74배".into()),
            eps: Some("9.38".into()),
            market_cap: Some("3조 3,893억 USD".into()),
            dividend_yield: Some("0.73%".into()),
        };
        let m_btc = build_metrics(&YahooExtraMeta::default(), &fund, Some(&btc_q));
        assert_eq!(m_btc.iter().find(|x| x.code == "VOL").unwrap().value, "2,345 BTC");
        assert_eq!(m_btc.iter().find(|x| x.code == "DIV").unwrap().value, "0.73%");
        assert!(!m_btc.iter().find(|x| x.code == "DIV").unwrap().guide_ko.is_empty());
    }
}

// ---------------- v1.4.0 벤치마크 겹쳐보기 · ECO 마커 · 렌즈 한글화 ----------------

fn parse_candles_json(raw: &str) -> Vec<Candle> {
    serde_json::from_str::<Vec<Candle>>(raw).unwrap_or_default()
}

/// 입력: 자산/벤치마크 캔들 JSON 배열([{"ts","open","high","low","close","volume"}...]).
/// 반환: {"ok":true,...,"aligned_points":[{"timestamp","asset_index","asset_pct","benchmark_pct"}]} 또는 {"ok":false}
pub fn benchmark_overlay_json_str(asset_json: &str, bench_json: &str, bench_symbol: &str, bench_label: &str) -> String {
    let asset = parse_candles_json(asset_json);
    let bench = parse_candles_json(bench_json);
    match crate::benchmark::compute_benchmark_overlay(&asset, &bench, bench_symbol, bench_label) {
        Some(series) => {
            let mut v = serde_json::to_value(&series).unwrap_or(serde_json::Value::Null);
            if let Some(obj) = v.as_object_mut() {
                obj.insert("ok".to_string(), serde_json::Value::Bool(true));
                serde_json::to_string(&v).unwrap_or_else(|_| r#"{"ok":false}"#.to_string())
            } else {
                r#"{"ok":false}"#.to_string()
            }
        }
        None => r#"{"ok":false}"#.to_string(),
    }
}

/// 반환: {"symbol":"SPY","label":"SPY"} / {"symbol":"QQQ",...} / {"symbol":"^KS11","label":"코스피"}
pub fn benchmark_for_symbol_json_str(symbol: &str) -> String {
    let (s, l) = crate::benchmark::benchmark_for_symbol(symbol);
    serde_json::json!({ "symbol": s, "label": l }).to_string()
}

/// 과거 포함 전체 ECO 일정 + 선택 종목 실적을 캔들 인덱스에 매핑. 반환: ChartEventMarker 배열 JSON
pub fn eco_markers_json_str(candles_json: &str, symbol: &str) -> String {
    let candles = parse_candles_json(candles_json);
    let events = crate::eco::all_eco_calendar_events();
    let markers = crate::eco_markers::map_eco_events_to_candles(&candles, &events, symbol);
    serde_json::to_string(&markers).unwrap_or_else(|_| "[]".to_string())
}

/// 입력: 문자열 JSON 배열. 반환: 한글 매핑된 문자열 JSON 배열
pub fn localize_indicators_json_str(raw: &str) -> String {
    let items: Vec<String> = serde_json::from_str(raw).unwrap_or_default();
    let out: Vec<String> = items
        .iter()
        .map(|s| crate::presets::localize_indicator_label(s))
        .collect();
    serde_json::to_string(&out).unwrap_or_else(|_| "[]".to_string())
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_computeBenchmarkOverlayJson(
    mut env: JNIEnv,
    _class: JClass,
    asset: JString,
    bench: JString,
    bench_symbol: JString,
    bench_label: JString,
) -> jstring {
    let a: String = env.get_string(&asset).map(|s| s.into()).unwrap_or_default();
    let b: String = env.get_string(&bench).map(|s| s.into()).unwrap_or_default();
    let bs: String = env.get_string(&bench_symbol).map(|s| s.into()).unwrap_or_default();
    let bl: String = env.get_string(&bench_label).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| benchmark_overlay_json_str(&a, &b, &bs, &bl)))
        .unwrap_or_else(|_| r#"{"ok":false}"#.to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_benchmarkForSymbolJson(
    mut env: JNIEnv,
    _class: JClass,
    symbol: JString,
) -> jstring {
    let s: String = env.get_string(&symbol).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| benchmark_for_symbol_json_str(&s)))
        .unwrap_or_else(|_| r#"{"symbol":"SPY","label":"SPY"}"#.to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_mapEcoMarkersJson(
    mut env: JNIEnv,
    _class: JClass,
    candles: JString,
    symbol: JString,
) -> jstring {
    let c: String = env.get_string(&candles).map(|s| s.into()).unwrap_or_default();
    let s: String = env.get_string(&symbol).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| eco_markers_json_str(&c, &s))).unwrap_or_else(|_| "[]".to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_localizeIndicatorsJson(
    mut env: JNIEnv,
    _class: JClass,
    raw: JString,
) -> jstring {
    let s: String = env.get_string(&raw).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| localize_indicators_json_str(&s))).unwrap_or_else(|_| "[]".to_string());
    to_jstring(&mut env, &out)
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_formatPresetUpdatedLabel(
    mut env: JNIEnv,
    _class: JClass,
    updated_at: JString,
) -> jstring {
    let s: String = env.get_string(&updated_at).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| crate::presets::format_preset_updated_label(&s))).unwrap_or_default();
    to_jstring(&mut env, &out)
}

/// 입력: 캔들 JSON 배열, 구간 수(0이면 기본 16).
/// 반환: VolumeProfile JSON. 빈 입력은 {"ok":false,...,"bins":[]}.
/// 기존 Detail JSON 계약은 변경하지 않는다.
pub fn volume_profile_json_str(candles_json: &str, bin_count: i64) -> String {
    let candles = parse_candles_json(candles_json);
    let bins = if bin_count <= 0 {
        crate::volume_profile::DEFAULT_BIN_COUNT
    } else {
        bin_count as usize
    };
    let profile = crate::volume_profile::compute_volume_profile(&candles, bins);
    serde_json::to_string(&profile).unwrap_or_else(|_| {
        r#"{"ok":false,"bin_count":0,"price_low":0.0,"price_high":0.0,"poc_price":null,"poc_index":null,"total_volume":0.0,"bins":[]}"#.to_string()
    })
}

#[no_mangle]
pub extern "system" fn Java_com_kterminal_app_CoreBridge_computeVolumeProfileJson(
    mut env: JNIEnv,
    _class: JClass,
    candles: JString,
    bin_count: jint,
) -> jstring {
    let c: String = env.get_string(&candles).map(|s| s.into()).unwrap_or_default();
    let out = catch_unwind(AssertUnwindSafe(|| volume_profile_json_str(&c, bin_count as i64))).unwrap_or_else(|_| {
        r#"{"ok":false,"bin_count":0,"price_low":0.0,"price_high":0.0,"poc_price":null,"poc_index":null,"total_volume":0.0,"bins":[]}"#.to_string()
    });
    to_jstring(&mut env, &out)
}

#[cfg(test)]
mod v140_jni_tests {
    use super::*;

    #[test]
    fn test_v140_bridge_json_roundtrips() {
        let a = r#"[{"ts":1000000,"open":1,"high":1,"low":1,"close":100.0,"volume":0},{"ts":1086400,"open":1,"high":1,"low":1,"close":110.0,"volume":0}]"#;
        let b = r#"[{"ts":1000000,"open":1,"high":1,"low":1,"close":50.0,"volume":0},{"ts":1086400,"open":1,"high":1,"low":1,"close":52.0,"volume":0}]"#;
        let v: serde_json::Value = serde_json::from_str(&benchmark_overlay_json_str(a, b, "SPY", "SPY")).unwrap();
        assert_eq!(v["ok"], true);
        assert!((v["relative_alpha_pct"].as_f64().unwrap() - 6.0).abs() < 1e-9);
        assert_eq!(benchmark_overlay_json_str("[]", b, "SPY", "SPY"), r#"{"ok":false}"#);
        assert!(benchmark_for_symbol_json_str("005930.KS").contains("코스피"));
        let loc: Vec<String> = serde_json::from_str(&localize_indicators_json_str(r#"["200WMA","RSI"]"#)).unwrap();
        assert_eq!(loc, vec!["200주선".to_string(), "RSI".to_string()]);
        let m: serde_json::Value = serde_json::from_str(&eco_markers_json_str("[]", "TSLA")).unwrap();
        assert!(m.as_array().unwrap().is_empty());
        assert_eq!(crate::presets::format_preset_updated_label("2026-12-21T10:47:00+09:00"), "업데이트 12/21 10:47 KST");
    }

    #[test]
    fn test_volume_profile_json_roundtrip_keeps_detail_contract_separate() {
        let candles = r#"[{"ts":1,"open":100,"high":110,"low":100,"close":105,"volume":10},{"ts":2,"open":190,"high":200,"low":190,"close":195,"volume":100}]"#;
        let v: serde_json::Value = serde_json::from_str(&volume_profile_json_str(candles, 10)).unwrap();
        assert_eq!(v["ok"], true);
        assert_eq!(v["bin_count"], 10);
        assert_eq!(v["poc_index"], 9);
        assert!((v["poc_price"].as_f64().unwrap() - 195.0).abs() < 1e-9);
        let bins = v["bins"].as_array().unwrap();
        assert_eq!(bins.len(), 10);
        for b in bins {
            let r = b["ratio"].as_f64().unwrap();
            assert!((0.0..=1.0).contains(&r));
        }
        let empty: serde_json::Value = serde_json::from_str(&volume_profile_json_str("[]", 16)).unwrap();
        assert_eq!(empty["ok"], false);
        assert!(empty["bins"].as_array().unwrap().is_empty());
        let default_bins: serde_json::Value = serde_json::from_str(&volume_profile_json_str(candles, 0)).unwrap();
        assert_eq!(default_bins["bin_count"], 16);
    }
}

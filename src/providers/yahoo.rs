use std::time::{SystemTime, UNIX_EPOCH};
use crate::market::{us_market_session, UsMarketSession};
use crate::models::{Candle, KtermError, Quote, SparkPoint};
use serde_json::Value;

fn current_utc_ts() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

fn is_us_equity(symbol: &str, currency: &str) -> bool {
    currency.eq_ignore_ascii_case("USD")
        && !symbol.starts_with('^')
        && !symbol.contains('=')
        && !symbol.contains('.')
}

#[derive(Debug, Clone)]
pub struct YahooChart {
    pub quote: Quote,
    pub points: Vec<SparkPoint>,
    pub candles: Vec<Candle>,
    pub prev_close: f64,
}

fn encode_symbol(symbol: &str) -> String {
    let mut out = String::new();
    for ch in symbol.chars() {
        match ch {
            '^' => out.push_str("%5E"),
            '=' => out.push_str("%3D"),
            _ if ch.is_ascii_alphanumeric() || ch == '.' || ch == '-' => out.push(ch),
            _ => {
                for b in ch.to_string().bytes() {
                    out.push('%');
                    out.push_str(&format!("{:02X}", b));
                }
            }
        }
    }
    out
}

fn resolve_prev_close(meta: &Value, points: &[SparkPoint]) -> f64 {
    if let Some(pc) = meta
        .get("regularMarketPreviousClose")
        .and_then(|v| v.as_f64())
        .or_else(|| meta.get("previousClose").and_then(|v| v.as_f64()))
    {
        if pc > 0.0 {
            return pc;
        }
    }

    let granularity = meta
        .get("dataGranularity")
        .and_then(|v| v.as_str())
        .unwrap_or("1d");

    if matches!(granularity, "1d" | "1wk" | "1mo") {
        if points.len() >= 2 {
            let prev = points[points.len() - 2].close;
            if prev > 0.0 {
                return prev;
            }
        }
    } else if matches!(granularity, "1h" | "60m") {
        if let Some(last) = points.last() {
            let last_day = last.ts.div_euclid(86_400);
            if let Some(prev_day_pt) = points
                .iter()
                .rev()
                .find(|p| p.ts.div_euclid(86_400) < last_day && p.close > 0.0)
            {
                return prev_day_pt.close;
            }
        }
    }

    meta.get("chartPreviousClose")
        .and_then(|v| v.as_f64())
        .unwrap_or(0.0)
}

pub fn parse_yahoo_chart(json: &str, symbol: &str, name_ko: &str) -> Result<YahooChart, KtermError> {
    parse_yahoo_chart_at(json, symbol, name_ko, current_utc_ts())
}

pub fn parse_yahoo_chart_at(json: &str, symbol: &str, name_ko: &str, now_ts: i64) -> Result<YahooChart, KtermError> {
    let val: Value = serde_json::from_str(json).map_err(|e| KtermError::Parse(e.to_string()))?;

    let chart = val
        .get("chart")
        .ok_or_else(|| KtermError::NoData(symbol.to_owned()))?;
    let result = chart
        .get("result")
        .and_then(|v| v.as_array())
        .filter(|v| !v.is_empty());

    let result = match result {
        Some(r) => r,
        None => return Err(KtermError::NoData(symbol.to_owned())),
    };

    if chart["error"].as_object().is_some() {
        return Err(KtermError::NoData(symbol.to_owned()));
    }

    let first = &result[0];
    let meta = first
        .get("meta")
        .ok_or_else(|| KtermError::Parse("missing meta".to_string()))?;

    let price: f64 = meta["regularMarketPrice"]
        .as_f64()
        .ok_or_else(|| KtermError::Parse("missing regularMarketPrice".to_string()))?;

    let timestamps: Vec<i64> = first["timestamp"]
        .as_array()
        .map(|a| a.iter().filter_map(|v| v.as_i64()).collect::<Vec<i64>>())
        .ok_or_else(|| KtermError::Parse("missing timestamp array".to_string()))?;

    let quote_obj = first["indicators"]["quote"]
        .as_array()
        .and_then(|q| q.first())
        .ok_or_else(|| KtermError::Parse("missing quote indicator".to_string()))?;

    let close_prices: Vec<Option<f64>> = quote_obj
        .get("close")
        .and_then(|c| c.as_array())
        .map(|a| a.iter().map(|v| v.as_f64()).collect())
        .ok_or_else(|| KtermError::Parse("missing close array".to_string()))?;

    let open_prices: Vec<Option<f64>> = quote_obj
        .get("open")
        .and_then(|c| c.as_array())
        .map(|a| a.iter().map(|v| v.as_f64()).collect())
        .unwrap_or_default();

    let high_prices: Vec<Option<f64>> = quote_obj
        .get("high")
        .and_then(|c| c.as_array())
        .map(|a| a.iter().map(|v| v.as_f64()).collect())
        .unwrap_or_default();

    let low_prices: Vec<Option<f64>> = quote_obj
        .get("low")
        .and_then(|c| c.as_array())
        .map(|a| a.iter().map(|v| v.as_f64()).collect())
        .unwrap_or_default();

    let volumes: Vec<Option<u64>> = quote_obj
        .get("volume")
        .and_then(|c| c.as_array())
        .map(|a| a.iter().map(|v| v.as_u64()).collect())
        .unwrap_or_default();

    let mut points = Vec::with_capacity(timestamps.len());
    let mut candles = Vec::with_capacity(timestamps.len());

    for (i, &ts) in timestamps.iter().enumerate() {
        let Some(c) = close_prices.get(i).and_then(|v| *v) else {
            continue;
        };
        points.push(SparkPoint { ts, close: c });
        let o = open_prices.get(i).and_then(|v| *v).unwrap_or(c);
        let h = high_prices
            .get(i)
            .and_then(|v| *v)
            .unwrap_or_else(|| o.max(c));
        let l = low_prices
            .get(i)
            .and_then(|v| *v)
            .unwrap_or_else(|| o.min(c));
        let vol = volumes.get(i).and_then(|v| *v).unwrap_or(0);
        candles.push(Candle {
            ts,
            open: o,
            high: h,
            low: l,
            close: c,
            volume: vol,
        });
    }

    let currency = meta["currency"].as_str().unwrap_or("").to_string();
    let (effective_price, session_opt) = if is_us_equity(symbol, &currency) {
        let sess = us_market_session(now_ts);
        let p = match sess {
            UsMarketSession::Pre => meta
                .get("preMarketPrice")
                .and_then(|v| v.as_f64())
                .filter(|&v| v > 0.0)
                .unwrap_or(price),
            UsMarketSession::Post => meta
                .get("postMarketPrice")
                .and_then(|v| v.as_f64())
                .filter(|&v| v > 0.0)
                .unwrap_or(price),
            _ => price,
        };
        (p, Some(sess.as_code().to_string()))
    } else {
        (price, None)
    };

    let prev_close = resolve_prev_close(meta, &points);
    let change = effective_price - prev_close;
    let change_pct = if prev_close != 0.0 {
        change / prev_close * 100.0
    } else {
        0.0
    };
    let updated_ts: i64 = meta["regularMarketTime"].as_i64().unwrap_or(0);
    let volume = meta
        .get("regularMarketVolume")
        .and_then(|v| v.as_u64())
        .filter(|&v| v > 0)
        .or_else(|| candles.last().map(|c| c.volume).filter(|&v| v > 0));

    let spark_start = points.len().saturating_sub(20);
    let sparkline: Vec<f64> = points[spark_start..].iter().map(|p| p.close).collect();

    let quote = Quote {
        symbol: symbol.to_owned(),
        name_ko: name_ko.to_owned(),
        price: effective_price,
        change,
        change_pct,
        currency,
        delayed: true,
        updated_ts,
        volume,
        sparkline,
        session: session_opt,
    };

    Ok(YahooChart {
        quote,
        points,
        candles,
        prev_close,
    })
}

/// 보드용 URL: 1개월 일봉(약 20거래일) -> 추가 호출 없이 12~20개 스파크라인 + 전일 종가 + 거래량 추출
pub fn yahoo_chart_url(symbol: &str) -> String {
    let encoded = encode_symbol(symbol);
    format!(
        "https://query1.finance.yahoo.com/v8/finance/chart/{encoded}?interval=1d&range=1mo"
    )
}

pub async fn fetch_yahoo_chart(
    client: &reqwest::Client,
    symbol: &str,
    name_ko: &str,
) -> Result<YahooChart, KtermError> {
    let url = yahoo_chart_url(symbol);
    let resp = client
        .get(&url)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        )
        .timeout(std::time::Duration::from_secs(8))
        .send()
        .await?;

    if !resp.status().is_success() {
        return Err(KtermError::Parse(format!(
            "HTTP error: {}",
            resp.status()
        )));
    }

    let body = resp.text().await.map_err(|e| KtermError::Parse(e.to_string()))?;
    parse_yahoo_chart(&body, symbol, name_ko)
}

pub async fn fetch_yahoo_many(
    client: &reqwest::Client,
    symbols: &[(&str, &str)],
) -> Vec<(String, Result<YahooChart, KtermError>)> {
    let mut handles = Vec::new();
    for &(symbol, name_ko) in symbols {
        let c = client.clone();
        let sym = symbol.to_owned();
        let name = name_ko.to_owned();
        handles.push(tokio::spawn(async move {
            let res = fetch_yahoo_chart(&c, &sym, &name).await;
            (sym, res)
        }));
    }

    let mut out = Vec::with_capacity(handles.len());
    for handle in handles {
        match handle.await {
            Ok(pair) => out.push(pair),
            Err(e) => out.push((String::new(), Err(KtermError::Parse(e.to_string())))),
        }
    }
    out
}

#[derive(Debug, Clone, Default)]
pub struct YahooExtraMeta {
    pub prev_close: Option<f64>,
    pub open: Option<f64>,
    pub day_high: Option<f64>,
    pub day_low: Option<f64>,
    pub fifty_two_week_high: Option<f64>,
    pub fifty_two_week_low: Option<f64>,
    pub volume: Option<u64>,
}

pub fn yahoo_chart_url_with_range(symbol: &str, range: &str) -> String {
    let encoded = encode_symbol(symbol);
    let (interval, y_range) = match range.to_ascii_uppercase().as_str() {
        "1D" => ("15m", "1d"),
        "1W" => ("1h", "5d"),
        "1M" => ("1d", "1mo"),
        "3M" => ("1d", "3mo"),
        _ => ("15m", "1d"),
    };
    format!(
        "https://query1.finance.yahoo.com/v8/finance/chart/{encoded}?interval={interval}&range={y_range}"
    )
}

pub fn parse_yahoo_extra_meta(json: &str) -> YahooExtraMeta {
    let mut out = YahooExtraMeta::default();
    let Ok(v) = serde_json::from_str::<serde_json::Value>(json) else {
        return out;
    };
    let Some(res0) = v.pointer("/chart/result/0") else {
        return out;
    };
    if let Some(meta) = res0.get("meta") {
        out.prev_close = meta
            .get("regularMarketPreviousClose")
            .and_then(|x| x.as_f64())
            .or_else(|| meta.get("previousClose").and_then(|x| x.as_f64()))
            .or_else(|| meta.get("chartPreviousClose").and_then(|x| x.as_f64()));
        out.day_high = meta.get("regularMarketDayHigh").and_then(|x| x.as_f64());
        out.day_low = meta.get("regularMarketDayLow").and_then(|x| x.as_f64());
        out.fifty_two_week_high = meta.get("fiftyTwoWeekHigh").and_then(|x| x.as_f64());
        out.fifty_two_week_low = meta.get("fiftyTwoWeekLow").and_then(|x| x.as_f64());
        out.volume = meta.get("regularMarketVolume").and_then(|x| x.as_u64());
    }
    if let Some(arr) = res0
        .pointer("/indicators/quote/0/open")
        .and_then(|x| x.as_array())
    {
        for item in arr.iter().rev() {
            if let Some(val) = item.as_f64() {
                out.open = Some(val);
                break;
            }
        }
    }
    out
}

pub async fn fetch_yahoo_chart_range(
    client: &reqwest::Client,
    symbol: &str,
    name_ko: &str,
    range: &str,
) -> Result<(YahooChart, YahooExtraMeta), KtermError> {
    let url = yahoo_chart_url_with_range(symbol, range);
    let resp = client
        .get(&url)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        )
        .timeout(std::time::Duration::from_secs(8))
        .send()
        .await?;

    if !resp.status().is_success() {
        return Err(KtermError::Parse(format!("HTTP error: {}", resp.status())));
    }

    let body = resp.text().await.map_err(|e| KtermError::Parse(e.to_string()))?;
    let chart = parse_yahoo_chart(&body, symbol, name_ko)?;
    let mut extra = parse_yahoo_extra_meta(&body);
    // 등락률 기준 통일: extra.prev_close도 chart.prev_close와 일치시킴
    if chart.prev_close > 0.0 {
        extra.prev_close = Some(chart.prev_close);
    }
    if extra.volume.is_none() {
        extra.volume = chart.quote.volume;
    }
    Ok((chart, extra))
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE_DAILY_5D: &str = r#"{
      "chart": {
        "result": [{
          "meta": {
            "symbol": "TSLA",
            "currency": "USD",
            "dataGranularity": "1d",
            "regularMarketPrice": 250.0,
            "regularMarketTime": 1766000000,
            "regularMarketVolume": 52400000,
            "chartPreviousClose": 220.0
          },
          "timestamp": [1765500000, 1765600000, 1765700000, 1765800000, 1766000000],
          "indicators": {
            "quote": [{
              "open": [225.0, 230.0, 238.0, 240.0, 246.0],
              "high": [232.0, 239.0, 243.0, 248.0, 252.0],
              "low": [223.0, 228.0, 236.0, 239.0, 244.0],
              "close": [230.0, 238.0, 241.0, 245.0, 250.0],
              "volume": [40000000, 41000000, 42000000, 45000000, 52400000]
            }]
          }
        }],
        "error": null
      }
    }"#;

    #[test]
    fn test_daily_prev_close_eliminates_chart_previous_close_drift() {
        let chart = parse_yahoo_chart(SAMPLE_DAILY_5D, "TSLA", "테슬라").expect("parse ok");
        // chartPreviousClose는 220.0(5일전)이지만 직전 거래일 종가는 245.0이어야 함
        assert!((chart.prev_close - 245.0).abs() < 1e-9);
        assert!((chart.quote.change - 5.0).abs() < 1e-9);
        assert!((chart.quote.change_pct - (5.0 / 245.0 * 100.0)).abs() < 1e-6);
        assert_eq!(chart.quote.volume, Some(52_400_000));
        assert_eq!(chart.quote.sparkline.len(), 5);
        assert_eq!(chart.candles.len(), 5);
        assert!((chart.candles[4].high - 252.0).abs() < 1e-9);
    }

    #[test]
    fn test_parse_empty_result_returns_no_data() {
        let json = r#"{"chart":{"result":[],"error":null}}"#;
        let err = parse_yahoo_chart(json, "BAD", "잘못됨").unwrap_err();
        assert!(matches!(err, KtermError::NoData(_)));
    }

    #[test]
    fn test_pre_and_post_market_price_override() {
        let json = r#"{
            "chart": {
                "result": [{
                    "meta": {
                        "currency": "USD",
                        "regularMarketPrice": 250.0,
                        "regularMarketPreviousClose": 240.0,
                        "preMarketPrice": 255.0,
                        "postMarketPrice": 248.0,
                        "regularMarketTime": 1700000000
                    },
                    "timestamp": [1700000000],
                    "indicators": { "quote": [{ "close": [250.0] }] }
                }],
                "error": null
            }
        }"#;
        // 2026-12-18 13:30 UTC = 08:30 EST -> PRE
        let pre_ts = crate::market::days_from_civil(2026, 12, 18) * 86_400 + 13 * 3600 + 30 * 60;
        let pre_chart = parse_yahoo_chart_at(json, "TSLA", "테슬라", pre_ts).unwrap();
        assert_eq!(pre_chart.quote.price, 255.0);
        assert_eq!(pre_chart.quote.session.as_deref(), Some("PRE"));

        // 2026-12-18 21:30 UTC = 16:30 EST -> POST
        let post_ts = crate::market::days_from_civil(2026, 12, 18) * 86_400 + 21 * 3600 + 30 * 60;
        let post_chart = parse_yahoo_chart_at(json, "TSLA", "테슬라", post_ts).unwrap();
        assert_eq!(post_chart.quote.price, 248.0);
        assert_eq!(post_chart.quote.session.as_deref(), Some("POST"));

        // 2026-12-18 15:00 UTC = 10:00 EST -> REG
        let reg_ts = crate::market::days_from_civil(2026, 12, 18) * 86_400 + 15 * 3600;
        let reg_chart = parse_yahoo_chart_at(json, "TSLA", "테슬라", reg_ts).unwrap();
        assert_eq!(reg_chart.quote.price, 250.0);
        assert_eq!(reg_chart.quote.session.as_deref(), Some("REG"));
    }
}

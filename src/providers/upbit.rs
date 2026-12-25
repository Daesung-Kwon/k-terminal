use serde::Deserialize;

use crate::models::{Candle, KtermError, Quote, SparkPoint};

const UPBIT_TICKER_URL: &str = "https://api.upbit.com/v1/ticker";

#[derive(Debug, Deserialize)]
struct UpbitTicker {
    market: String,
    trade_price: f64,
    #[serde(default)]
    opening_price: f64,
    #[serde(default)]
    high_price: f64,
    #[serde(default)]
    low_price: f64,
    #[serde(default)]
    prev_closing_price: f64,
    signed_change_price: f64,
    signed_change_rate: f64,
    #[serde(default)]
    acc_trade_volume_24h: f64,
    timestamp: i64,
}

#[derive(Debug, Deserialize)]
struct UpbitCandleRaw {
    timestamp: i64,
    opening_price: f64,
    high_price: f64,
    low_price: f64,
    trade_price: f64,
    candle_acc_trade_volume: f64,
}

pub fn name_ko_for_market(market: &str) -> &'static str {
    match market {
        "KRW-BTC" => "비트코인",
        "KRW-ETH" => "이더리움",
        "KRW-SOL" => "솔라나",
        _ => "코인",
    }
}

pub fn parse_upbit_ticker(json: &str) -> Result<Vec<Quote>, KtermError> {
    let items: Vec<UpbitTicker> =
        serde_json::from_str(json).map_err(|e| KtermError::Parse(e.to_string()))?;

    if items.is_empty() {
        return Err(KtermError::NoData("upbit ticker empty".into()));
    }

    let quotes = items
        .iter()
        .map(|t| {
            let mut spark = Vec::new();
            if t.prev_closing_price > 0.0 {
                spark.push(t.prev_closing_price);
            }
            if t.opening_price > 0.0 {
                spark.push(t.opening_price);
            }
            if t.low_price > 0.0 && t.high_price > 0.0 {
                spark.push(t.low_price);
                spark.push(t.high_price);
            }
            spark.push(t.trade_price);

            let vol = if t.acc_trade_volume_24h > 0.0 {
                Some(t.acc_trade_volume_24h.round() as u64)
            } else {
                None
            };

            Quote {
                symbol: t.market.clone(),
                name_ko: name_ko_for_market(&t.market).to_string(),
                price: t.trade_price,
                change: t.signed_change_price,
                change_pct: t.signed_change_rate * 100.0,
                currency: "KRW".into(),
                delayed: false,
                updated_ts: t.timestamp / 1000,
                volume: vol,
                sparkline: spark,
                session: None,
            }
        })
        .collect();

    Ok(quotes)
}

pub fn parse_upbit_candles(json: &str) -> Result<Vec<Candle>, KtermError> {
    let raw: Vec<UpbitCandleRaw> =
        serde_json::from_str(json).map_err(|e| KtermError::Parse(e.to_string()))?;
    let mut candles: Vec<Candle> = raw
        .into_iter()
        .map(|c| Candle {
            ts: c.timestamp / 1000,
            open: c.opening_price,
            high: c.high_price,
            low: c.low_price,
            close: c.trade_price,
            volume: c.candle_acc_trade_volume.round().max(0.0) as u64,
        })
        .collect();
    candles.reverse();
    Ok(candles)
}

/// 업비트 캔들 URL. 1회 호출 상한 200봉을 넘기지 않는다.
pub fn upbit_candles_url(market: &str, range: &str) -> String {
    match range.to_ascii_uppercase().as_str() {
        "1D" => format!("https://api.upbit.com/v1/candles/minutes/60?market={market}&count=24"),
        "1W" => format!("https://api.upbit.com/v1/candles/minutes/240?market={market}&count=30"),
        "1M" => format!("https://api.upbit.com/v1/candles/days?market={market}&count=30"),
        "3M" => format!("https://api.upbit.com/v1/candles/days?market={market}&count=90"),
        "1Y" => format!("https://api.upbit.com/v1/candles/days?market={market}&count=200"),
        "5Y" => format!("https://api.upbit.com/v1/candles/weeks?market={market}&count=200"),
        "MAX" => format!("https://api.upbit.com/v1/candles/months?market={market}&count=200"),
        _ => format!("https://api.upbit.com/v1/candles/minutes/60?market={market}&count=16"),
    }
}

pub async fn fetch_upbit_candles(
    client: &reqwest::Client,
    market: &str,
    range: &str,
) -> Result<(Vec<Candle>, Vec<SparkPoint>), KtermError> {
    let url = upbit_candles_url(market, range);

    let resp = client
        .get(&url)
        .timeout(std::time::Duration::from_secs(5))
        .send()
        .await
        .map_err(KtermError::Network)?;

    if !resp.status().is_success() {
        return Err(KtermError::Parse(format!("HTTP error: {}", resp.status())));
    }

    let body = resp.text().await.map_err(|e| KtermError::Parse(e.to_string()))?;
    let candles = parse_upbit_candles(&body)?;
    let points = candles
        .iter()
        .map(|c| SparkPoint {
            ts: c.ts,
            close: c.close,
        })
        .collect();
    Ok((candles, points))
}

pub async fn fetch_upbit(client: &reqwest::Client, markets: &[&str]) -> Result<Vec<Quote>, KtermError> {
    let query = markets.join(",");
    let url = format!("{}?markets={}", UPBIT_TICKER_URL, query);

    let resp = client
        .get(&url)
        .timeout(std::time::Duration::from_secs(8))
        .send()
        .await
        .map_err(KtermError::Network)?;

    if !resp.status().is_success() {
        return Err(KtermError::Parse(format!("HTTP error: {}", resp.status())));
    }

    let body = resp.text().await.map_err(|e| KtermError::Parse(e.to_string()))?;
    let mut quotes = parse_upbit_ticker(&body)?;

    // Upbit 3개 코인의 최근 16개 시간봉 종가를 병렬로 가져와 고밀도 스파크라인 채우기 (실패 시 기존 fallback 유지)
    let mut handles = Vec::with_capacity(quotes.len());
    for q in &quotes {
        let c = client.clone();
        let m = q.symbol.clone();
        handles.push(tokio::spawn(async move {
            let res = fetch_upbit_candles(&c, &m, "BOARD").await;
            (m, res)
        }));
    }

    for handle in handles {
        if let Ok((m, Ok((candles, _)))) = handle.await {
            if candles.len() >= 2 {
                if let Some(q) = quotes.iter_mut().find(|x| x.symbol == m) {
                    q.sparkline = candles.iter().map(|c| c.close).collect();
                }
            }
        }
    }

    Ok(quotes)
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE_JSON: &str = r#"[{"market":"KRW-BTC","trade_price":135000000.0,"opening_price":136600000.0,"prev_closing_price":136680000.0,"signed_change_price":-1680000.0,"signed_change_rate":-0.0123,"acc_trade_volume_24h":3210.4,"timestamp":1766000000000},{"market":"KRW-SOL","trade_price":280000.0,"signed_change_price":14000.0,"signed_change_rate":0.05,"acc_trade_volume_24h":125000.2,"timestamp":1766000000000}]"#;

    #[test]
    fn test_parse_upbit_ticker_with_sol_and_volume() {
        let quotes = parse_upbit_ticker(SAMPLE_JSON).expect("parse should succeed");
        assert_eq!(quotes.len(), 2);

        let btc = &quotes[0];
        assert_eq!(btc.symbol, "KRW-BTC");
        assert_eq!(btc.name_ko, "비트코인");
        assert_eq!(btc.volume, Some(3210));
        assert!(!btc.sparkline.is_empty());

        let sol = &quotes[1];
        assert_eq!(sol.symbol, "KRW-SOL");
        assert_eq!(sol.name_ko, "솔라나");
        assert_eq!(sol.volume, Some(125000));
    }

    #[test]
    fn test_parse_upbit_candles_reverses_chronological() {
        let json = r#"[{"timestamp":1766003600000,"opening_price":100.0,"high_price":110.0,"low_price":95.0,"trade_price":105.0,"candle_acc_trade_volume":12.4},{"timestamp":1766000000000,"opening_price":90.0,"high_price":102.0,"low_price":88.0,"trade_price":100.0,"candle_acc_trade_volume":10.1}]"#;
        let candles = parse_upbit_candles(json).expect("candles ok");
        assert_eq!(candles.len(), 2);
        assert!(candles[0].ts < candles[1].ts);
    }

    #[test]
    fn test_parse_invalid_json_returns_err() {
        assert!(parse_upbit_ticker("{").is_err());
    }

    #[test]
    fn upbit_candles_url_maps_ranges_with_count_cap() {
        assert_eq!(
            upbit_candles_url("KRW-BTC", "1D"),
            "https://api.upbit.com/v1/candles/minutes/60?market=KRW-BTC&count=24"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "1W"),
            "https://api.upbit.com/v1/candles/minutes/240?market=KRW-BTC&count=30"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "1M"),
            "https://api.upbit.com/v1/candles/days?market=KRW-BTC&count=30"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "3M"),
            "https://api.upbit.com/v1/candles/days?market=KRW-BTC&count=90"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "1Y"),
            "https://api.upbit.com/v1/candles/days?market=KRW-BTC&count=200"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "5y"),
            "https://api.upbit.com/v1/candles/weeks?market=KRW-BTC&count=200"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "MAX"),
            "https://api.upbit.com/v1/candles/months?market=KRW-BTC&count=200"
        );
        assert_eq!(
            upbit_candles_url("KRW-BTC", "BOARD"),
            "https://api.upbit.com/v1/candles/minutes/60?market=KRW-BTC&count=16"
        );
    }
}

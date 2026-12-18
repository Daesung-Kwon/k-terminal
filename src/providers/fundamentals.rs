use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

use serde_json::Value;

const CACHE_TTL: Duration = Duration::from_secs(600); // 10분 메모리 캐시
const REQ_TIMEOUT: Duration = Duration::from_secs(4);

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Fundamentals {
    pub per: Option<String>,
    pub pbr: Option<String>,
    pub eps: Option<String>,
    pub market_cap: Option<String>,
}

static FUND_CACHE: OnceLock<Mutex<HashMap<String, (Instant, Fundamentals)>>> = OnceLock::new();

fn cache() -> &'static Mutex<HashMap<String, (Instant, Fundamentals)>> {
    FUND_CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn clean_val(v: Option<&str>) -> Option<String> {
    let s = v?.trim();
    if s.is_empty() || s == "N/A" || s == "-" {
        None
    } else {
        Some(s.replace('·', " ").replace('–', "-").replace('—', "-"))
    }
}

pub fn parse_naver_integration(json: &str) -> Fundamentals {
    let mut out = Fundamentals::default();
    let Ok(val) = serde_json::from_str::<Value>(json) else {
        return out;
    };
    let Some(infos) = val.get("totalInfos").and_then(|x| x.as_array()) else {
        return out;
    };

    for item in infos {
        let code = item.get("code").and_then(|x| x.as_str()).unwrap_or("");
        let value = clean_val(item.get("value").and_then(|x| x.as_str()));
        match code {
            "per" => out.per = value,
            "pbr" => out.pbr = value,
            "eps" => out.eps = value,
            "marketValue" => out.market_cap = value,
            _ => {}
        }
    }
    out
}

pub fn parse_yahoo_quote_summary(json: &str) -> Fundamentals {
    let mut out = Fundamentals::default();
    let Ok(val) = serde_json::from_str::<Value>(json) else {
        return out;
    };
    let Some(res0) = val.pointer("/quoteSummary/result/0") else {
        return out;
    };

    out.per = clean_val(res0.pointer("/summaryDetail/trailingPE/fmt").and_then(|x| x.as_str()))
        .or_else(|| clean_val(res0.pointer("/summaryDetail/forwardPE/fmt").and_then(|x| x.as_str())));
    out.pbr = clean_val(res0.pointer("/defaultKeyStatistics/priceToBook/fmt").and_then(|x| x.as_str()));
    out.eps = clean_val(res0.pointer("/defaultKeyStatistics/trailingEps/fmt").and_then(|x| x.as_str()));
    out.market_cap = clean_val(res0.pointer("/price/marketCap/fmt").and_then(|x| x.as_str()))
        .or_else(|| clean_val(res0.pointer("/summaryDetail/marketCap/fmt").and_then(|x| x.as_str())));
    out
}

fn extract_kr_code(symbol: &str) -> Option<&str> {
    let upper = symbol.trim();
    let code = upper
        .strip_suffix(".KS")
        .or_else(|| upper.strip_suffix(".KQ"))
        .or_else(|| upper.strip_suffix(".ks"))
        .or_else(|| upper.strip_suffix(".kq"))?;
    if code.len() == 6 && code.chars().all(|c| c.is_ascii_digit()) {
        Some(code)
    } else {
        None
    }
}

fn is_us_equity(symbol: &str) -> bool {
    !symbol.is_empty()
        && !symbol.starts_with('^')
        && !symbol.contains('=')
        && !symbol.contains('.')
        && !symbol.starts_with("KRW-")
}

pub async fn fetch_fundamentals(client: &reqwest::Client, symbol: &str) -> Fundamentals {
    let key = symbol.to_ascii_uppercase();
    if let Ok(guard) = cache().lock() {
        if let Some((ts, cached)) = guard.get(&key) {
            if ts.elapsed() < CACHE_TTL {
                return cached.clone();
            }
        }
    }

    let result = if let Some(code) = extract_kr_code(symbol) {
        let url = format!("https://m.stock.naver.com/api/stock/{}/integration", code);
        match client
            .get(&url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36",
            )
            .timeout(REQ_TIMEOUT)
            .send()
            .await
        {
            Ok(resp) if resp.status().is_success() => match resp.text().await {
                Ok(body) => parse_naver_integration(&body),
                Err(_) => Fundamentals::default(),
            },
            _ => Fundamentals::default(),
        }
    } else if is_us_equity(symbol) {
        let url = format!(
            "https://query1.finance.yahoo.com/v10/finance/quoteSummary/{}?modules=defaultKeyStatistics,summaryDetail,price",
            symbol
        );
        match client
            .get(&url)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
            )
            .timeout(REQ_TIMEOUT)
            .send()
            .await
        {
            Ok(resp) if resp.status().is_success() => match resp.text().await {
                Ok(body) => parse_yahoo_quote_summary(&body),
                Err(_) => Fundamentals::default(),
            },
            _ => Fundamentals::default(),
        }
    } else {
        Fundamentals::default()
    };

    if let Ok(mut guard) = cache().lock() {
        guard.insert(key, (Instant::now(), result.clone()));
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE_NAVER: &str = r#"{
      "totalInfos": [
        {"code": "marketValue", "value": "345조 1,200억원"},
        {"code": "per", "value": "12.34배"},
        {"code": "pbr", "value": "1.12배"},
        {"code": "eps", "value": "4,560원"}
      ]
    }"#;

    #[test]
    fn test_parse_naver_integration() {
        let f = parse_naver_integration(SAMPLE_NAVER);
        assert_eq!(f.market_cap.as_deref(), Some("345조 1,200억원"));
        assert_eq!(f.per.as_deref(), Some("12.34배"));
        assert_eq!(f.pbr.as_deref(), Some("1.12배"));
        assert_eq!(f.eps.as_deref(), Some("4,560원"));
    }

    #[test]
    fn test_extract_kr_code() {
        assert_eq!(extract_kr_code("005930.KS"), Some("005930"));
        assert_eq!(extract_kr_code("TSLA"), None);
        assert_eq!(extract_kr_code("^KS11"), None);
    }
}

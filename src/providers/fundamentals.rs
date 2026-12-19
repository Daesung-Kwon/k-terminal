use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

use serde_json::Value;

const CACHE_TTL: Duration = Duration::from_secs(600); // 10분 메모리 캐시
const CRUMB_TTL: Duration = Duration::from_secs(1800); // 30분 Yahoo crumb 캐시
const REQ_TIMEOUT: Duration = Duration::from_secs(4);
const DESKTOP_UA: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
const MOBILE_UA: &str = "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct Fundamentals {
    pub per: Option<String>,
    pub pbr: Option<String>,
    pub eps: Option<String>,
    pub market_cap: Option<String>,
    pub dividend_yield: Option<String>,
}

impl Fundamentals {
    pub fn is_empty(&self) -> bool {
        self.per.is_none()
            && self.pbr.is_none()
            && self.eps.is_none()
            && self.market_cap.is_none()
            && self.dividend_yield.is_none()
    }
}

static FUND_CACHE: OnceLock<Mutex<HashMap<String, (Instant, Fundamentals)>>> = OnceLock::new();
static YAHOO_AUTH: OnceLock<Mutex<Option<(Instant, String, String)>>> = OnceLock::new();

fn cache() -> &'static Mutex<HashMap<String, (Instant, Fundamentals)>> {
    FUND_CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn yahoo_auth_cache() -> &'static Mutex<Option<(Instant, String, String)>> {
    YAHOO_AUTH.get_or_init(|| Mutex::new(None))
}

fn cache_get(map: &HashMap<String, (Instant, Fundamentals)>, key: &str) -> Option<Fundamentals> {
    let (ts, cached) = map.get(key)?;
    if ts.elapsed() < CACHE_TTL && !cached.is_empty() {
        Some(cached.clone())
    } else {
        None
    }
}

fn cache_put_if_non_empty(
    map: &mut HashMap<String, (Instant, Fundamentals)>,
    key: String,
    val: &Fundamentals,
) {
    if !val.is_empty() {
        map.insert(key, (Instant::now(), val.clone()));
    }
}

fn clean_val(v: Option<&str>) -> Option<String> {
    let s = v?.trim();
    if s.is_empty() || s.eq_ignore_ascii_case("N/A") || s == "-" {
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
    let infos = val
        .get("totalInfos")
        .and_then(|x| x.as_array())
        .or_else(|| val.get("stockItemTotalInfos").and_then(|x| x.as_array()));
    let Some(infos) = infos else {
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
            "dividendYieldRatio" => out.dividend_yield = value,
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
        .or_else(|| clean_val(res0.pointer("/summaryDetail/marketCap/fmt").and_then(|x| x.as_str())))
        .map(|s| {
            if s.starts_with('$') || s.contains("USD") || s.contains('원') || s.contains('억') || s.contains('조') {
                s
            } else {
                format!("${}", s)
            }
        });
    out.dividend_yield = clean_val(
        res0.pointer("/summaryDetail/dividendYield/fmt")
            .and_then(|x| x.as_str()),
    );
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

/// 네이버 해외주식 API 코드 후보 목록 (실측 기준: NASDAQ 9종목 .O, SPY 무접미사).
pub fn naver_us_codes(symbol: &str) -> Vec<String> {
    let sym = symbol.trim().to_ascii_uppercase();
    match sym.as_str() {
        "SPY" => vec!["SPY".to_string(), "SPY.K".to_string(), "SPY.N".to_string()],
        "TSLA" | "NVDA" | "AAPL" | "MSFT" | "PLTR" | "AMZN" | "META" | "GOOGL" | "QQQ" => {
            vec![format!("{}.O", sym), sym.clone(), format!("{}.N", sym)]
        }
        _ => vec![
            format!("{}.O", sym),
            format!("{}.N", sym),
            sym.clone(),
            format!("{}.K", sym),
        ],
    }
}

async fn fetch_naver_overseas(client: &reqwest::Client, symbol: &str) -> Fundamentals {
    for code in naver_us_codes(symbol) {
        let url = format!("https://api.stock.naver.com/stock/{}/basic", code);
        let resp = client
            .get(&url)
            .header("User-Agent", DESKTOP_UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Referer", "https://m.stock.naver.com/")
            .timeout(REQ_TIMEOUT)
            .send()
            .await;
        if let Ok(r) = resp {
            if r.status().is_success() {
                if let Ok(body) = r.text().await {
                    let parsed = parse_naver_integration(&body);
                    if !parsed.is_empty() {
                        return parsed;
                    }
                }
            }
        }
    }
    Fundamentals::default()
}

fn encode_query_param(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for b in s.bytes() {
        match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(b as char);
            }
            _ => {
                out.push_str(&format!("%{:02X}", b));
            }
        }
    }
    out
}

async fn get_yahoo_cookie_crumb(client: &reqwest::Client) -> Option<(String, String)> {
    if let Ok(guard) = yahoo_auth_cache().lock() {
        if let Some((ts, cookie, crumb)) = guard.as_ref() {
            if ts.elapsed() < CRUMB_TTL {
                return Some((cookie.clone(), crumb.clone()));
            }
        }
    }

    let fc_resp = client
        .get("https://fc.yahoo.com")
        .header("User-Agent", DESKTOP_UA)
        .timeout(REQ_TIMEOUT)
        .send()
        .await
        .ok()?;

    let mut cookies = Vec::new();
    for val in fc_resp.headers().get_all(reqwest::header::SET_COOKIE) {
        if let Ok(s) = val.to_str() {
            if let Some(pair) = s.split(';').next() {
                let p = pair.trim();
                if !p.is_empty() {
                    cookies.push(p.to_string());
                }
            }
        }
    }
    if cookies.is_empty() {
        return None;
    }
    let cookie_header = cookies.join("; ");

    let crumb_resp = client
        .get("https://query2.finance.yahoo.com/v1/test/getcrumb")
        .header("User-Agent", DESKTOP_UA)
        .header("Cookie", &cookie_header)
        .timeout(REQ_TIMEOUT)
        .send()
        .await
        .ok()?;

    if !crumb_resp.status().is_success() {
        return None;
    }
    let crumb = crumb_resp.text().await.ok()?.trim().to_string();
    if crumb.is_empty() || crumb.starts_with('<') {
        return None;
    }

    if let Ok(mut guard) = yahoo_auth_cache().lock() {
        *guard = Some((Instant::now(), cookie_header.clone(), crumb.clone()));
    }
    Some((cookie_header, crumb))
}

async fn fetch_yahoo_quote_summary_fallback(
    client: &reqwest::Client,
    symbol: &str,
) -> Fundamentals {
    let auth = get_yahoo_cookie_crumb(client).await;
    let hosts = ["query2.finance.yahoo.com", "query1.finance.yahoo.com"];

    for host in hosts {
        let url = match &auth {
            Some((_, crumb)) => format!(
                "https://{}/v10/finance/quoteSummary/{}?modules=defaultKeyStatistics,summaryDetail,price&crumb={}",
                host,
                symbol,
                encode_query_param(crumb)
            ),
            None => format!(
                "https://{}/v10/finance/quoteSummary/{}?modules=defaultKeyStatistics,summaryDetail,price",
                host, symbol
            ),
        };

        let mut req = client
            .get(&url)
            .header("User-Agent", DESKTOP_UA)
            .timeout(REQ_TIMEOUT);
        if let Some((cookie, _)) = &auth {
            req = req.header("Cookie", cookie);
        }

        if let Ok(resp) = req.send().await {
            if resp.status().is_success() {
                if let Ok(body) = resp.text().await {
                    let parsed = parse_yahoo_quote_summary(&body);
                    if !parsed.is_empty() {
                        return parsed;
                    }
                }
            }
        }
    }
    Fundamentals::default()
}

pub async fn fetch_fundamentals(client: &reqwest::Client, symbol: &str) -> Fundamentals {
    let key = symbol.to_ascii_uppercase();
    if let Ok(guard) = cache().lock() {
        if let Some(cached) = cache_get(&guard, &key) {
            return cached;
        }
    }

    let result = if let Some(code) = extract_kr_code(symbol) {
        let url = format!("https://m.stock.naver.com/api/stock/{}/integration", code);
        match client
            .get(&url)
            .header("User-Agent", MOBILE_UA)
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
        // 1순위: 네이버 해외주식 API, 2순위: Yahoo quoteSummary (cookie+crumb + query2 폴백)
        let naver = fetch_naver_overseas(client, symbol).await;
        if !naver.is_empty() {
            naver
        } else {
            fetch_yahoo_quote_summary_fallback(client, symbol).await
        }
    } else {
        Fundamentals::default()
    };

    // 실패 응답(Fundamentals::default())은 캐시에 저장 금지
    if !result.is_empty() {
        if let Ok(mut guard) = cache().lock() {
            cache_put_if_non_empty(&mut guard, key, &result);
        }
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE_NAVER_KR: &str = r#"{
      "totalInfos": [
        {"code": "marketValue", "value": "1,039조 4,683억"},
        {"code": "per", "value": "5.59배"},
        {"code": "pbr", "value": "1.91배"},
        {"code": "eps", "value": "31,809원"},
        {"code": "dividendYieldRatio", "value": "3.30%"}
      ]
    }"#;

    const SAMPLE_NAVER_US_STOCK: &str = r#"{
      "stockItemTotalInfos": [
        {"code": "marketValue", "value": "3조 3,893억 USD"},
        {"code": "per", "value": "15.06배"},
        {"code": "pbr", "value": "12.74배"},
        {"code": "eps", "value": "9.38"},
        {"code": "dividendYieldRatio", "value": "0.73%"}
      ]
    }"#;

    const SAMPLE_NAVER_US_ETF: &str = r#"{
      "stockItemTotalInfos": [
        {"code": "marketValue", "value": "4,744억 USD"},
        {"code": "per", "value": "N/A"},
        {"code": "pbr", "value": "N/A"},
        {"code": "eps", "value": "N/A"},
        {"code": "dividendYieldRatio", "value": "0.46%"}
      ]
    }"#;

    const SAMPLE_YAHOO_SUMMARY: &str = r#"{
      "quoteSummary": {
        "result": [{
          "summaryDetail": {
            "trailingPE": {"fmt": "37.64"},
            "dividendYield": {"fmt": "0.33%"}
          },
          "defaultKeyStatistics": {
            "priceToBook": {"fmt": "43.79"},
            "trailingEps": {"fmt": "8.97"}
          },
          "price": {
            "marketCap": {"fmt": "4.91T"}
          }
        }]
      }
    }"#;

    #[test]
    fn test_parse_naver_integration() {
        let f = parse_naver_integration(SAMPLE_NAVER_KR);
        assert_eq!(f.market_cap.as_deref(), Some("1,039조 4,683억"));
        assert_eq!(f.per.as_deref(), Some("5.59배"));
        assert_eq!(f.pbr.as_deref(), Some("1.91배"));
        assert_eq!(f.eps.as_deref(), Some("31,809원"));
        assert_eq!(f.dividend_yield.as_deref(), Some("3.30%"));
        assert!(!f.is_empty());
    }

    #[test]
    fn test_parse_naver_overseas_stock_and_etf() {
        let nvda = parse_naver_integration(SAMPLE_NAVER_US_STOCK);
        assert_eq!(nvda.market_cap.as_deref(), Some("3조 3,893억 USD"));
        assert_eq!(nvda.per.as_deref(), Some("15.06배"));
        assert_eq!(nvda.pbr.as_deref(), Some("12.74배"));
        assert_eq!(nvda.eps.as_deref(), Some("9.38"));
        assert_eq!(nvda.dividend_yield.as_deref(), Some("0.73%"));

        let qqq = parse_naver_integration(SAMPLE_NAVER_US_ETF);
        assert_eq!(qqq.market_cap.as_deref(), Some("4,744억 USD"));
        assert_eq!(qqq.per, None);
        assert_eq!(qqq.pbr, None);
        assert_eq!(qqq.eps, None);
        assert_eq!(qqq.dividend_yield.as_deref(), Some("0.46%"));
        assert!(!qqq.is_empty());
    }

    #[test]
    fn test_parse_yahoo_quote_summary_with_dividend() {
        let f = parse_yahoo_quote_summary(SAMPLE_YAHOO_SUMMARY);
        assert_eq!(f.per.as_deref(), Some("37.64"));
        assert_eq!(f.pbr.as_deref(), Some("43.79"));
        assert_eq!(f.eps.as_deref(), Some("8.97"));
        assert_eq!(f.market_cap.as_deref(), Some("$4.91T"));
        assert_eq!(f.dividend_yield.as_deref(), Some("0.33%"));
    }

    #[test]
    fn test_failure_response_not_cached() {
        let mut map = HashMap::new();
        let empty = Fundamentals::default();
        assert!(empty.is_empty());
        cache_put_if_non_empty(&mut map, "TSLA".to_string(), &empty);
        assert!(cache_get(&map, "TSLA").is_none());
        assert!(map.is_empty());

        let valid = parse_naver_integration(SAMPLE_NAVER_US_STOCK);
        cache_put_if_non_empty(&mut map, "NVDA".to_string(), &valid);
        assert_eq!(cache_get(&map, "NVDA"), Some(valid));
    }

    #[test]
    fn test_naver_us_codes() {
        assert_eq!(naver_us_codes("TSLA")[0], "TSLA.O");
        assert_eq!(naver_us_codes("QQQ")[0], "QQQ.O");
        assert_eq!(naver_us_codes("SPY")[0], "SPY");
    }

    #[test]
    fn test_extract_kr_code() {
        assert_eq!(extract_kr_code("005930.KS"), Some("005930"));
        assert_eq!(extract_kr_code("TSLA"), None);
        assert_eq!(extract_kr_code("^KS11"), None);
    }
}

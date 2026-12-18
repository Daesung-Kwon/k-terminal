use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

use crate::market::days_from_civil;
use crate::models::NewsItem;

const CACHE_TTL: Duration = Duration::from_secs(300); // 5분 메모리 캐시
const REQ_TIMEOUT: Duration = Duration::from_secs(4);
const BOARD_RSS_URL: &str = "https://news.google.com/rss/search?q=%EC%A6%9D%EC%8B%9C+OR+%EC%BD%94%EC%8A%A4%ED%94%BC+OR+%EB%82%98%EC%8A%A4%EB%8B%A5&hl=ko&gl=KR&ceid=KR:ko";

static NEWS_CACHE: OnceLock<Mutex<HashMap<String, (Instant, Vec<NewsItem>)>>> = OnceLock::new();

fn cache() -> &'static Mutex<HashMap<String, (Instant, Vec<NewsItem>)>> {
    NEWS_CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn url_encode_utf8(s: &str) -> String {
    let mut out = String::with_capacity(s.len() * 3);
    for b in s.as_bytes() {
        match *b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(*b as char);
            }
            b' ' => out.push('+'),
            _ => {
                out.push('%');
                out.push_str(&format!("{:02X}", b));
            }
        }
    }
    out
}

fn extract_tag<'a>(block: &'a str, tag: &str) -> Option<&'a str> {
    let open = format!("<{}>", tag);
    let close = format!("</{}>", tag);
    let start = block.find(&open)? + open.len();
    let rest = &block[start..];
    let end = rest.find(&close)?;
    Some(&rest[..end])
}

fn strip_cdata(s: &str) -> &str {
    let trimmed = s.trim();
    if let Some(inner) = trimmed.strip_prefix("<![CDATA[") {
        if let Some(clean) = inner.strip_suffix("]]>") {
            return clean.trim();
        }
    }
    trimmed
}

fn unescape_xml(s: &str) -> String {
    s.replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

/// CDO 금지 문자(·, –, —) 치환 및 공백 정리
fn sanitize_headline(s: &str) -> String {
    let unescaped = unescape_xml(strip_cdata(s));
    let replaced = unescaped
        .replace('·', " ")
        .replace('–', "-")
        .replace('—', "-")
        .replace(['\n', '\r'], " ");
    replaced.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn parse_month_abbr(m: &str) -> Option<u32> {
    match m.to_ascii_lowercase().as_str() {
        "jan" => Some(1),
        "feb" => Some(2),
        "mar" => Some(3),
        "apr" => Some(4),
        "may" => Some(5),
        "jun" => Some(6),
        "jul" => Some(7),
        "aug" => Some(8),
        "sep" => Some(9),
        "oct" => Some(10),
        "nov" => Some(11),
        "dec" => Some(12),
        _ => None,
    }
}

/// Parse RFC-2822 pubDate (e.g. "Fri, 18 Dec 2026 11:10:00 GMT" or "+0900") into UTC unix timestamp.
pub fn parse_pub_date_ts(raw: &str) -> Option<i64> {
    let s = strip_cdata(raw);
    let tokens: Vec<&str> = s.split_whitespace().collect();
    // Typical: ["Fri,", "18", "Dec", "2026", "11:10:00", "GMT"] or without weekday
    let start_idx = if tokens.first().map(|t| t.ends_with(',')).unwrap_or(false) {
        1
    } else {
        0
    };
    if tokens.len() < start_idx + 4 {
        return None;
    }
    let day: u32 = tokens[start_idx].parse().ok()?;
    let month: u32 = parse_month_abbr(tokens[start_idx + 1])?;
    let year: i32 = tokens[start_idx + 2].parse().ok()?;
    let time_parts: Vec<&str> = tokens[start_idx + 3].split(':').collect();
    if time_parts.len() < 2 {
        return None;
    }
    let hh: i64 = time_parts[0].parse().ok()?;
    let mm: i64 = time_parts[1].parse().ok()?;
    let ss: i64 = time_parts.get(2).and_then(|v| v.parse().ok()).unwrap_or(0);
    if !(1..=31).contains(&day) || !(0..24).contains(&hh) || !(0..60).contains(&mm) || !(0..60).contains(&ss) {
        return None;
    }

    let tz_offset_sec: i64 = match tokens.get(start_idx + 4).copied() {
        Some("GMT") | Some("UTC") | Some("+0000") | None => 0,
        Some("KST") => 9 * 3600,
        Some(tz) if tz.len() == 5 && (tz.starts_with('+') || tz.starts_with('-')) => {
            let sign = if tz.starts_with('-') { -1 } else { 1 };
            let th: i64 = tz[1..3].parse().unwrap_or(0);
            let tm: i64 = tz[3..5].parse().unwrap_or(0);
            sign * (th * 3600 + tm * 60)
        }
        _ => 0,
    };

    let days = days_from_civil(year, month, day);
    Some(days * 86_400 + hh * 3600 + mm * 60 + ss - tz_offset_sec)
}

/// RFC-2822 pubDate (예: "Fri, 18 Dec 2026 11:10:00 GMT") -> KST "HH:mm"
pub fn format_pub_date_kst(raw: &str) -> String {
    if let Some(ts) = parse_pub_date_ts(raw) {
        let kst_sec = (ts + 9 * 3600).rem_euclid(86_400);
        let hh = kst_sec / 3600;
        let mm = (kst_sec % 3600) / 60;
        return format!("{:02}:{:02}", hh, mm);
    }
    let s = strip_cdata(raw);
    for tok in s.split_whitespace() {
        let parts: Vec<&str> = tok.split(':').collect();
        if parts.len() == 3 {
            if let (Ok(hh), Ok(mm)) = (parts[0].parse::<u32>(), parts[1].parse::<u32>()) {
                if hh < 24 && mm < 60 {
                    let is_gmt = s.contains("GMT") || s.contains("+0000") || s.contains("UTC");
                    let kst_h = if is_gmt { (hh + 9) % 24 } else { hh };
                    return format!("{:02}:{:02}", kst_h, mm);
                }
            }
        }
    }
    String::new()
}

pub fn parse_rss_items(xml: &str, max_items: usize) -> Vec<NewsItem> {
    let mut parsed: Vec<(usize, NewsItem)> = Vec::new();
    let mut cursor = xml;
    let mut idx = 0usize;

    // Parse up to 30 items before sorting so newest-first truly captures latest headlines
    while parsed.len() < 30 {
        let Some(start) = cursor.find("<item>") else {
            break;
        };
        let after_start = &cursor[start + 6..];
        let Some(end) = after_start.find("</item>") else {
            break;
        };
        let block = &after_start[..end];
        cursor = &after_start[end + 7..];

        if let Some(raw_title) = extract_tag(block, "title") {
            let title = sanitize_headline(raw_title);
            if !title.is_empty() {
                let raw_pub = extract_tag(block, "pubDate");
                let pub_ts = raw_pub.and_then(parse_pub_date_ts);
                let pub_date = raw_pub.map(format_pub_date_kst).unwrap_or_default();
                parsed.push((idx, NewsItem { title, pub_date, pub_ts }));
                idx += 1;
            }
        }
    }

    // Sort newest first by pub_ts; if unparseable (None), keep original relative order after parsed items
    parsed.sort_by(|(idx_a, a), (idx_b, b)| match (a.pub_ts, b.pub_ts) {
        (Some(ta), Some(tb)) => tb.cmp(&ta).then_with(|| idx_a.cmp(idx_b)),
        (Some(_), None) => std::cmp::Ordering::Less,
        (None, Some(_)) => std::cmp::Ordering::Greater,
        (None, None) => idx_a.cmp(idx_b),
    });

    parsed.into_iter().take(max_items).map(|(_, item)| item).collect()
}

async fn fetch_rss_cached(
    client: &reqwest::Client,
    cache_key: &str,
    url: &str,
    max_items: usize,
) -> Vec<NewsItem> {
    if let Ok(guard) = cache().lock() {
        if let Some((ts, items)) = guard.get(cache_key) {
            if ts.elapsed() < CACHE_TTL {
                return items.clone();
            }
        }
    }

    let fetched = match client
        .get(url)
        .header(
            "User-Agent",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36",
        )
        .timeout(REQ_TIMEOUT)
        .send()
        .await
    {
        Ok(resp) if resp.status().is_success() => match resp.text().await {
            Ok(xml) => parse_rss_items(&xml, max_items),
            Err(_) => vec![],
        },
        _ => vec![],
    };

    if !fetched.is_empty() {
        if let Ok(mut guard) = cache().lock() {
            guard.insert(cache_key.to_string(), (Instant::now(), fetched.clone()));
        }
    }

    fetched
}

pub async fn fetch_board_headlines(client: &reqwest::Client) -> Vec<NewsItem> {
    fetch_rss_cached(client, "__board__", BOARD_RSS_URL, 8).await
}

pub async fn fetch_symbol_news(client: &reqwest::Client, name_ko: &str) -> Vec<NewsItem> {
    let query = format!("{} 주식", name_ko.trim());
    let encoded = url_encode_utf8(&query);
    let url = format!(
        "https://news.google.com/rss/search?q={}&hl=ko&gl=KR&ceid=KR:ko",
        encoded
    );
    let key = format!("sym:{}", name_ko.trim());
    fetch_rss_cached(client, &key, &url, 6).await
}

#[cfg(test)]
mod tests {
    use super::*;

    const SAMPLE_RSS: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0"><channel>
<title>Google News</title>
<item>
  <title>오래된 뉴스</title>
  <pubDate>Fri, 18 Dec 2026 09:05:00 GMT</pubDate>
</item>
<item>
  <title><![CDATA[코스피·코스닥 동반 상승 &amp; 외국인 순매수 - 한국경제]]></title>
  <pubDate>Fri, 18 Dec 2026 11:15:00 GMT</pubDate>
</item>
<item>
  <title>시각 미상 뉴스</title>
  <pubDate>invalid-date</pubDate>
</item>
</channel></rss>"#;

    #[test]
    fn test_parse_rss_items_newest_first() {
        let items = parse_rss_items(SAMPLE_RSS, 5);
        assert_eq!(items.len(), 3);
        assert_eq!(items[0].title, "코스피 코스닥 동반 상승 & 외국인 순매수 - 한국경제");
        assert!(!items[0].title.contains('·'));
        assert_eq!(items[0].pub_date, "20:15");
        assert_eq!(items[1].title, "오래된 뉴스");
        assert_eq!(items[1].pub_date, "18:05");
        assert_eq!(items[2].title, "시각 미상 뉴스");
        assert!(items[2].pub_ts.is_none());
    }

    #[test]
    fn test_parse_rss_respects_max() {
        let items = parse_rss_items(SAMPLE_RSS, 1);
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].pub_date, "20:15");
    }
}

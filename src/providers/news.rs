use std::collections::HashMap;
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, Instant};

use crate::market::{civil_from_days, days_from_civil};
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
    // "Mon, 21 ..." (분리) 또는 "Mon,21 ..." (요일과 일자가 붙은 형식, 예: 파이낸셜뉴스)
    let glued_day: Option<&str> = tokens.first().and_then(|t| t.split_once(',')).map(|(_, d)| d).filter(|d| !d.is_empty());
    let start_idx = if tokens.first().map(|t| t.ends_with(',')).unwrap_or(false) {
        1
    } else {
        0
    };
    if tokens.len() < start_idx + 4 {
        return None;
    }
    let day: u32 = match glued_day {
        Some(d) => d.parse().ok()?,
        None => tokens[start_idx].parse().ok()?,
    };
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
        // "+0900" 및 "+09:00"(매일경제) 형식 모두 처리
        Some(tz) if (tz.len() == 5 || tz.len() == 6) && (tz.starts_with('+') || tz.starts_with('-')) => {
            let sign = if tz.starts_with('-') { -1 } else { 1 };
            let th: i64 = tz[1..3].parse().unwrap_or(0);
            let tm: i64 = tz[3..].trim_start_matches(':').parse().unwrap_or(0);
            sign * (th * 3600 + tm * 60)
        }
        _ => 0,
    };

    let days = days_from_civil(year, month, day);
    Some(days * 86_400 + hh * 3600 + mm * 60 + ss - tz_offset_sec)
}

fn now_unix_ts() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0)
}

/// 당일(KST)은 `HH:MM`, 전일 이전은 `MM/DD HH:MM`.
pub fn format_news_list_time(ts: i64, now_ts: i64) -> String {
    let kst = ts + 9 * 3600;
    let now_kst = now_ts + 9 * 3600;
    let days = kst.div_euclid(86_400);
    let now_days = now_kst.div_euclid(86_400);
    let tod = kst.rem_euclid(86_400);
    let hh = tod / 3600;
    let mm = (tod % 3600) / 60;
    if days == now_days {
        format!("{:02}:{:02}", hh, mm)
    } else {
        let (_y, month, day) = civil_from_days(days);
        format!("{:02}/{:02} {:02}:{:02}", month, day, hh, mm)
    }
}

/// RFC-2822 pubDate (예: "Fri, 18 Dec 2026 11:10:00 GMT") -> KST 목록 시각
pub fn format_pub_date_kst(raw: &str) -> String {
    format_pub_date_kst_at(raw, now_unix_ts())
}

pub fn format_pub_date_kst_at(raw: &str, now_ts: i64) -> String {
    if let Some(ts) = parse_pub_date_ts(raw) {
        return format_news_list_time(ts, now_ts);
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

const SUMMARY_MAX_CHARS: usize = 600;

/// 속성 포함 여는 태그(<source url="...">)도 허용해 태그 본문을 추출
fn extract_tag_loose<'a>(block: &'a str, tag: &str) -> Option<&'a str> {
    let open = format!("<{}", tag);
    let close = format!("</{}>", tag);
    let mut from = 0usize;
    while let Some(rel) = block[from..].find(&open) {
        let start = from + rel;
        let after = &block[start + open.len()..];
        let boundary_ok = after
            .chars()
            .next()
            .map(|c| c == '>' || c == '/' || c.is_whitespace())
            .unwrap_or(false);
        if boundary_ok {
            let gt = after.find('>')?;
            if after[..gt].ends_with('/') {
                return Some("");
            }
            let content = &after[gt + 1..];
            let end = content.find(&close)?;
            return Some(&content[..end]);
        }
        from = start + open.len();
    }
    None
}

/// Atom <link href="..."/> 형태에서 href 속성 추출
fn extract_link_href(block: &str) -> Option<String> {
    let mut from = 0usize;
    while let Some(rel) = block[from..].find("<link") {
        let start = from + rel;
        let after = &block[start..];
        let gt = after.find('>')?;
        let tag = &after[..gt];
        if let Some(h) = tag.find("href=") {
            let rest = &tag[h + 5..];
            if let Some(quote) = rest.chars().next() {
                if quote == '"' || quote == '\'' {
                    let body = &rest[quote.len_utf8()..];
                    if let Some(end) = body.find(quote) {
                        let v = unescape_xml(body[..end].trim());
                        if !v.is_empty() {
                            return Some(v);
                        }
                    }
                }
            }
        }
        from = start + 5;
    }
    None
}

fn decode_numeric_entities(s: &str) -> String {
    if !s.contains("&#") {
        return s.to_string();
    }
    let mut out = String::with_capacity(s.len());
    let mut rest = s;
    while let Some(pos) = rest.find("&#") {
        out.push_str(&rest[..pos]);
        let tail = &rest[pos + 2..];
        let end = tail.find(';').filter(|&e| e <= 8);
        let decoded = end.and_then(|e| {
            let body = &tail[..e];
            let code = if let Some(hex) = body.strip_prefix(['x', 'X']) {
                u32::from_str_radix(hex, 16).ok()
            } else {
                body.parse::<u32>().ok()
            }?;
            char::from_u32(code).map(|c| (c, e))
        });
        match decoded {
            Some((c, e)) => {
                out.push(c);
                rest = &tail[e + 1..];
            }
            None => {
                out.push_str("&#");
                rest = tail;
            }
        }
    }
    out.push_str(rest);
    out
}

pub(crate) fn decode_entities(s: &str) -> String {
    let base = unescape_xml(s).replace("&nbsp;", " ").replace("&#160;", " ");
    decode_numeric_entities(&base)
}

pub(crate) fn strip_html_tags(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut in_tag = false;
    for c in s.chars() {
        match c {
            '<' => {
                in_tag = true;
            }
            '>' if in_tag => {
                in_tag = false;
            }
            _ if !in_tag => out.push(c),
            _ => {}
        }
    }
    out
}

fn truncate_chars(s: &str, max_chars: usize) -> String {
    if s.chars().count() <= max_chars {
        return s.to_string();
    }
    let mut out: String = s.chars().take(max_chars.saturating_sub(1)).collect();
    out.push('…');
    out
}

fn normalize_cmp(s: &str) -> String {
    s.split_whitespace().collect::<Vec<_>>().join(" ").to_lowercase()
}

/// RSS <description> / Atom <summary> 원문을 팝업용 요약으로 정리.
/// HTML 제거, 엔티티 디코딩, 공백 정리, 최대 600자. 요약이 없거나 제목(및 언론사명)과 같으면 "".
pub fn clean_summary(raw: &str, title: &str, source: &str) -> String {
    let mut text = strip_cdata(raw).to_string();
    // Google News 등은 HTML이 엔티티로 한 번 더 이스케이프되어 들어오므로 최대 2회 디코딩
    for _ in 0..2 {
        text = decode_entities(&text);
        if !text.contains('<') {
            break;
        }
        text = strip_html_tags(&text);
    }
    text = strip_html_tags(&text);
    let text = decode_entities(&text);
    let cleaned = text.split_whitespace().collect::<Vec<_>>().join(" ");
    if cleaned.is_empty() {
        return String::new();
    }

    let n_sum = normalize_cmp(&cleaned);
    let n_title = normalize_cmp(title);
    let n_src = normalize_cmp(source);
    let title_wo_src = if !n_src.is_empty() && n_title.ends_with(&format!(" - {}", n_src)) {
        n_title[..n_title.len() - n_src.len() - 3].trim_end().to_string()
    } else {
        n_title.clone()
    };
    let mut redundant = n_sum == n_title || n_sum == title_wo_src;
    if !redundant && !n_src.is_empty() {
        redundant = n_sum == format!("{} {}", title_wo_src, n_src)
            || n_sum == format!("{} {}", n_title, n_src)
            || n_sum == format!("{} - {}", title_wo_src, n_src);
    }
    if redundant {
        return String::new();
    }
    truncate_chars(&cleaned, SUMMARY_MAX_CHARS)
}

fn parse_news_block(block: &str, idx: usize) -> Option<(usize, NewsItem)> {
    let raw_title = extract_tag_loose(block, "title")?;
    let title = sanitize_headline(raw_title);
    if title.is_empty() {
        return None;
    }
    let raw_pub = extract_tag_loose(block, "pubDate")
        .or_else(|| extract_tag_loose(block, "published"))
        .or_else(|| extract_tag_loose(block, "updated"));
    let pub_ts = raw_pub.and_then(parse_pub_date_ts);
    let pub_date = raw_pub.map(format_pub_date_kst).unwrap_or_default();
    let source = extract_tag_loose(block, "source")
        .map(|s| {
            decode_entities(strip_cdata(s))
                .split_whitespace()
                .collect::<Vec<_>>()
                .join(" ")
        })
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| {
            title
                .rsplit_once(" - ")
                .map(|(_, src)| src.trim().to_string())
                .unwrap_or_default()
        });
    let link = extract_tag_loose(block, "link")
        .map(|s| decode_entities(strip_cdata(s)).trim().to_string())
        .filter(|s| !s.is_empty())
        .or_else(|| extract_link_href(block))
        .unwrap_or_default();
    let raw_summary = extract_tag_loose(block, "description")
        .filter(|s| !strip_cdata(s).trim().is_empty())
        .or_else(|| extract_tag_loose(block, "content:encoded").filter(|s| !s.trim().is_empty()))
        .or_else(|| extract_tag_loose(block, "summary"))
        .or_else(|| extract_tag_loose(block, "content"))
        .unwrap_or("");
    let summary = clean_summary(raw_summary, &title, &source);
    Some((
        idx,
        NewsItem {
            title,
            pub_date,
            pub_ts,
            summary,
            link,
            source,
        },
    ))
}

pub fn parse_rss_items(xml: &str, max_items: usize) -> Vec<NewsItem> {
    let mut parsed: Vec<(usize, NewsItem)> = Vec::new();
    let mut cursor = xml;
    let mut idx = 0usize;

    // RSS <item> 우선, 없으면 Atom <entry>
    let (open_tag, close_tag) = if xml.contains("<item>") || xml.contains("<item ") {
        ("<item", "</item>")
    } else {
        ("<entry", "</entry>")
    };

    // Parse up to 30 items before sorting so newest-first truly captures latest headlines
    while parsed.len() < 30 {
        let Some(start) = cursor.find(open_tag) else {
            break;
        };
        let after_open = &cursor[start + open_tag.len()..];
        let Some(gt) = after_open.find('>') else {
            break;
        };
        let after_start = &after_open[gt + 1..];
        let Some(end) = after_start.find(close_tag) else {
            break;
        };
        let block = &after_start[..end];
        cursor = &after_start[end + close_tag.len()..];

        if let Some(item) = parse_news_block(block, idx) {
            parsed.push(item);
            idx += 1;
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

/// v1.2.2 직접 원문 링크 + 요약 제공 RSS (2026-12-21 실측 HTTP 200, 유효 XML)
/// (캐시 키, URL, 언론사명)
const DIRECT_BOARD_FEEDS: &[(&str, &str, &str)] = &[
    ("direct:mk_stock", "https://www.mk.co.kr/rss/50200011/", "매일경제"),
    ("direct:yna_market", "https://www.yna.co.kr/rss/market.xml", "연합뉴스"),
    ("direct:asiae_stock", "https://www.asiae.co.kr/rss/stock.htm", "아시아경제"),
    ("direct:cnbc_finance", "https://search.cnbc.com/rs/search/combinedcms/view.xml?partnerId=wrss01&id=10000664", "CNBC"),
];
const BOARD_MAX_ITEMS: usize = 8;
/// 직접 피드가 충분할 때 Google 뉴스(보조) 항목에 허용하는 최대 칸 수
const GOOGLE_SUPPLEMENT_SLOTS: usize = 2;

fn dedup_key(item: &NewsItem) -> String {
    let t = normalize_cmp(&item.title);
    let src = normalize_cmp(&item.source);
    if !src.is_empty() {
        if let Some(stripped) = t.strip_suffix(&format!(" - {}", src)) {
            return stripped.trim().to_string();
        }
    }
    t
}

/// 직접 피드 항목을 우선 배치하고, Google 뉴스 항목은 보조(최대 GOOGLE_SUPPLEMENT_SLOTS)로 채운 뒤
/// 제목 정규화 중복을 제거하고 최신순으로 정렬한다. 직접 피드가 모두 실패하면 Google 뉴스만으로 폴백.
pub fn merge_board_headlines(direct: Vec<NewsItem>, google: Vec<NewsItem>, max_items: usize) -> Vec<NewsItem> {
    let mut seen = std::collections::HashSet::new();
    let mut direct_unique: Vec<NewsItem> = Vec::new();
    for item in direct {
        let key = dedup_key(&item);
        if key.is_empty() || !seen.insert(key) {
            continue;
        }
        direct_unique.push(item);
    }
    direct_unique.sort_by(|a, b| b.pub_ts.unwrap_or(i64::MIN).cmp(&a.pub_ts.unwrap_or(i64::MIN)));

    let mut google_unique: Vec<NewsItem> = Vec::new();
    for item in google {
        let key = dedup_key(&item);
        if key.is_empty() || !seen.insert(key) {
            continue;
        }
        google_unique.push(item);
    }
    google_unique.sort_by(|a, b| b.pub_ts.unwrap_or(i64::MIN).cmp(&a.pub_ts.unwrap_or(i64::MIN)));

    let mut merged: Vec<NewsItem> = if direct_unique.is_empty() {
        google_unique
    } else {
        let google_slots = GOOGLE_SUPPLEMENT_SLOTS.min(google_unique.len()).min(max_items);
        let direct_slots = max_items.saturating_sub(google_slots.min(google_unique.len()));
        let mut m: Vec<NewsItem> = direct_unique.into_iter().take(direct_slots).collect();
        m.extend(google_unique.into_iter().take(max_items.saturating_sub(m.len())));
        m
    };
    merged.sort_by(|a, b| b.pub_ts.unwrap_or(i64::MIN).cmp(&a.pub_ts.unwrap_or(i64::MIN)));
    merged.truncate(max_items);
    merged
}

async fn fetch_direct_feed(client: &reqwest::Client, key: &str, url: &str, source: &str) -> Vec<NewsItem> {
    let mut items = fetch_rss_cached(client, key, url, 12).await;
    for item in items.iter_mut() {
        if item.source.trim().is_empty() {
            item.source = source.to_string();
        }
    }
    items
}

pub async fn fetch_board_headlines(client: &reqwest::Client) -> Vec<NewsItem> {
    let (mk, yna, asiae, cnbc, google) = tokio::join!(
        fetch_direct_feed(client, DIRECT_BOARD_FEEDS[0].0, DIRECT_BOARD_FEEDS[0].1, DIRECT_BOARD_FEEDS[0].2),
        fetch_direct_feed(client, DIRECT_BOARD_FEEDS[1].0, DIRECT_BOARD_FEEDS[1].1, DIRECT_BOARD_FEEDS[1].2),
        fetch_direct_feed(client, DIRECT_BOARD_FEEDS[2].0, DIRECT_BOARD_FEEDS[2].1, DIRECT_BOARD_FEEDS[2].2),
        fetch_direct_feed(client, DIRECT_BOARD_FEEDS[3].0, DIRECT_BOARD_FEEDS[3].1, DIRECT_BOARD_FEEDS[3].2),
        fetch_rss_cached(client, "__board__", BOARD_RSS_URL, 8)
    );
    let mut direct: Vec<NewsItem> = Vec::new();
    for list in [mk, yna, asiae, cnbc] {
        direct.extend(list);
    }
    // 피드 간 교차 정렬 전에 최신순으로 합침
    direct.sort_by(|a, b| b.pub_ts.unwrap_or(i64::MIN).cmp(&a.pub_ts.unwrap_or(i64::MIN)));
    merge_board_headlines(direct, google, BOARD_MAX_ITEMS)
}

pub async fn fetch_symbol_news(client: &reqwest::Client, name_ko: &str) -> Vec<NewsItem> {
    let query = format!("{} 주식", name_ko.trim());
    let encoded = url_encode_utf8(&query);
    let url = format!(
        "https://news.google.com/rss/search?q={}&hl=ko&gl=KR&ceid=KR:ko",
        encoded
    );
    let key = format!("sym:{}", name_ko.trim());
    dedup_news_items(fetch_rss_cached(client, &key, &url, 6).await)
}

/// 제목(공백·말줄임·매체명) 정규화 후 동일 기사는 앞선 1건만 남긴다.
pub fn dedup_news_items(items: Vec<NewsItem>) -> Vec<NewsItem> {
    let mut seen = std::collections::HashSet::new();
    let mut out = Vec::with_capacity(items.len());
    for item in items {
        let key = normalize_news_title(&item.title, &item.source);
        if key.is_empty() || !seen.insert(key) {
            continue;
        }
        out.push(item);
    }
    out
}

pub fn normalize_news_title(title: &str, source: &str) -> String {
    let cleaned = title
        .replace('…', " ")
        .replace("...", " ")
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ")
        .to_lowercase();
    let src = source.split_whitespace().collect::<Vec<_>>().join(" ").to_lowercase();
    if !src.is_empty() {
        if let Some(stripped) = cleaned.strip_suffix(&format!(" - {}", src)) {
            return stripped.trim().to_string();
        }
    }
    cleaned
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
        assert_eq!(
            items[0].pub_date,
            format_news_list_time(items[0].pub_ts.unwrap(), now_unix_ts())
        );
        assert_eq!(items[1].title, "오래된 뉴스");
        assert_eq!(
            items[1].pub_date,
            format_news_list_time(items[1].pub_ts.unwrap(), now_unix_ts())
        );
        assert_eq!(items[2].title, "시각 미상 뉴스");
        assert!(items[2].pub_ts.is_none());
    }

    #[test]
    fn test_parse_rss_respects_max() {
        let items = parse_rss_items(SAMPLE_RSS, 1);
        assert_eq!(items.len(), 1);
        assert_eq!(
            items[0].pub_date,
            format_news_list_time(items[0].pub_ts.unwrap(), now_unix_ts())
        );
    }

    const SUMMARY_RSS: &str = r###"<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0"><channel>
<item>
  <title>연준 금리 동결 - 한국경제</title>
  <link>https://example.com/a1</link>
  <pubDate>Fri, 18 Dec 2026 11:15:00 GMT</pubDate>
  <description><![CDATA[<p>연준이 기준금리를 <b>동결</b>했다.&nbsp;&nbsp;시장은 &quot;완화적&quot; 발언에 &#51452;&#47785;했고 &#xC0C1;&#xC2B9;했다.</p>]]></description>
  <source url="https://www.hankyung.com">한국경제</source>
</item>
<item>
  <title>[주간증시전망]굵직한 이벤트 넘긴 코스피 - 뉴시스</title>
  <link>https://news.google.com/rss/articles/abc</link>
  <pubDate>Fri, 18 Dec 2026 10:15:00 GMT</pubDate>
  <description>&lt;a href="https://news.google.com/rss/articles/abc" target="_blank"&gt;[주간증시전망]굵직한 이벤트 넘긴 코스피&lt;/a&gt;&amp;nbsp;&amp;nbsp;&lt;font color="#6f6f6f"&gt;뉴시스&lt;/font&gt;</description>
  <source url="https://www.newsis.com">뉴시스</source>
</item>
<item>
  <title>요약 없는 기사 - 매일경제</title>
  <pubDate>Fri, 18 Dec 2026 09:15:00 GMT</pubDate>
</item>
</channel></rss>"###;

    #[test]
    fn test_summary_html_strip_entity_decode_and_fields() {
        let items = parse_rss_items(SUMMARY_RSS, 5);
        assert_eq!(items.len(), 3);
        let a = items.iter().find(|i| i.link == "https://example.com/a1").unwrap();
        assert_eq!(
            a.summary,
            "연준이 기준금리를 동결했다. 시장은 \"완화적\" 발언에 주목했고 상승했다."
        );
        assert!(!a.summary.contains('<'));
        assert_eq!(a.source, "한국경제");
    }

    #[test]
    fn test_summary_same_as_title_or_missing_is_empty() {
        let items = parse_rss_items(SUMMARY_RSS, 5);
        let g = items.iter().find(|i| i.source == "뉴시스").unwrap();
        assert_eq!(g.summary, "");
        assert_eq!(g.link, "https://news.google.com/rss/articles/abc");
        let m = items.iter().find(|i| i.source == "매일경제").unwrap();
        assert_eq!(m.summary, "");
        assert_eq!(m.link, "");
        assert_eq!(clean_summary("같은 제목", "같은 제목", ""), "");
        assert_eq!(clean_summary("", "제목", ""), "");
    }

    #[test]
    fn test_summary_truncates_to_600_chars_utf8_safe() {
        let long = "가나다라마 ".repeat(300);
        let out = clean_summary(&long, "제목", "");
        assert_eq!(out.chars().count(), 600);
        assert!(out.ends_with('…'));
        let exact = "한".repeat(600);
        assert_eq!(clean_summary(&exact, "제목", "").chars().count(), 600);
        assert!(!clean_summary(&exact, "제목", "").ends_with('…'));
    }

    #[test]
    fn test_atom_summary_and_link_href() {
        let atom = r###"<feed xmlns="http://www.w3.org/2005/Atom">
<entry>
  <title>반도체 수출 증가</title>
  <link rel="alternate" href="https://example.com/atom1"/>
  <updated>Fri, 18 Dec 2026 01:00:00 GMT</updated>
  <summary>12월 반도체 수출이 전년 대비 늘었다.</summary>
</entry>
</feed>"###;
        let items = parse_rss_items(atom, 5);
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].summary, "12월 반도체 수출이 전년 대비 늘었다.");
        assert_eq!(items[0].link, "https://example.com/atom1");
    }

    #[test]
    fn test_direct_rss_pubdate_colon_tz_and_glued_weekday() {
        // 매일경제 "+09:00"
        let a = parse_pub_date_ts("Mon, 21 Dec 2026 10:48:59 +09:00").unwrap();
        let b = parse_pub_date_ts("Mon, 21 Dec 2026 10:48:59 +0900").unwrap();
        assert_eq!(a, b);
        assert_eq!(
            format_pub_date_kst_at("Mon, 21 Dec 2026 10:48:59 +09:00", a),
            "10:48"
        );
        assert_eq!(
            format_pub_date_kst_at("Mon, 21 Dec 2026 10:48:59 +09:00", a + 86_400),
            "12/21 10:48"
        );
        // 파이낸셜뉴스 "Mon,21 ..."
        let c = parse_pub_date_ts("Mon,21 Dec 2026 08:17:34 +0900").unwrap();
        let d = parse_pub_date_ts("Mon, 21 Dec 2026 08:17:34 +0900").unwrap();
        assert_eq!(c, d);
    }

    const DIRECT_RSS: &str = r###"<?xml version="1.0" encoding="UTF-8"?>
<rss version="2.0"><channel>
<title><![CDATA[매일경제 : 증권]]></title>
<item>
  <title><![CDATA[LG CNS, 가트너 선정 전문기업에]]></title>
  <link><![CDATA[https://www.mk.co.kr/news/stock/12239120]]></link>
  <pubDate>Mon, 21 Dec 2026 11:40:28 +09:00</pubDate>
  <description><![CDATA[LG CNS가 한국 기업 중 처음으로 글로벌 시장조사업체 가트너의 피지컬 인공지능(AI) 서비스 시장 평가 보고서에 이름을 올렸다.]]></description>
</item>
<item>
  <title><![CDATA[반도체 수출 최대]]></title>
  <link><![CDATA[https://www.mk.co.kr/news/stock/1]]></link>
  <pubDate>Mon, 21 Dec 2026 09:00:00 +09:00</pubDate>
  <description><![CDATA[]]></description>
  <content:encoded><![CDATA[<p>12월 반도체 <b>수출</b>이 역대 최대치를 기록했다고 업계가 전했다.</p>]]></content:encoded>
</item>
</channel></rss>"###;

    #[test]
    fn test_direct_rss_parsing_and_summary_cleaning() {
        let items = parse_rss_items(DIRECT_RSS, 10);
        assert_eq!(items.len(), 2);
        assert_eq!(items[0].link, "https://www.mk.co.kr/news/stock/12239120");
        assert!(items[0].summary.starts_with("LG CNS가 한국 기업 중 처음으로"));
        assert!(items[0].summary.chars().count() >= 50);
        assert_eq!(
            items[0].pub_date,
            format_news_list_time(items[0].pub_ts.unwrap(), now_unix_ts())
        );
        assert_eq!(items[1].summary, "12월 반도체 수출이 역대 최대치를 기록했다고 업계가 전했다.");
        assert!(!items[1].summary.contains('<'));
    }

    fn ni(title: &str, ts: i64, source: &str, link: &str) -> NewsItem {
        NewsItem {
            title: title.to_string(),
            pub_date: String::new(),
            pub_ts: Some(ts),
            summary: String::new(),
            link: link.to_string(),
            source: source.to_string(),
        }
    }

    #[test]
    fn test_merge_prefers_direct_dedups_and_sorts_newest_first() {
        let direct = vec![
            ni("코스피 2600 회복", 300, "매일경제", "https://www.mk.co.kr/a"),
            ni("환율 연고점", 100, "연합뉴스", "https://www.yna.co.kr/b"),
            ni("코스피 2600 회복", 290, "아시아경제", "https://view.asiae.co.kr/c"),
        ];
        let google = vec![
            ni("코스피 2600 회복 - 한국경제", 310, "한국경제", "https://news.google.com/rss/articles/x"),
            ni("뉴욕증시 상승", 400, "뉴스1", "https://news.google.com/rss/articles/y"),
            ni("유가 하락", 50, "SBS Biz", "https://news.google.com/rss/articles/z"),
        ];
        let merged = merge_board_headlines(direct, google, 8);
        let titles: Vec<&str> = merged.iter().map(|i| i.title.as_str()).collect();
        assert_eq!(titles, vec!["뉴욕증시 상승", "코스피 2600 회복", "환율 연고점", "유가 하락"]);
        // 중복 제목은 직접 링크 항목 유지
        assert_eq!(merged[1].link, "https://www.mk.co.kr/a");
    }

    #[test]
    fn test_merge_limits_google_supplement_and_falls_back() {
        let direct: Vec<NewsItem> = (0..10).map(|i| ni(&format!("직접 {}", i), 1000 - i, "매일경제", "https://www.mk.co.kr/x")).collect();
        let google: Vec<NewsItem> = (0..5).map(|i| ni(&format!("구글 {}", i), 2000 - i, "뉴스1", "https://news.google.com/g")).collect();
        let merged = merge_board_headlines(direct, google.clone(), 8);
        assert_eq!(merged.len(), 8);
        assert_eq!(merged.iter().filter(|i| i.link.contains("mk.co.kr")).count(), 6);
        assert_eq!(merged.iter().filter(|i| i.link.contains("google")).count(), 2);

        let fallback = merge_board_headlines(vec![], google, 8);
        assert_eq!(fallback.len(), 5);
        assert!(fallback.iter().all(|i| i.link.contains("google")));
        assert_eq!(fallback[0].title, "구글 0");
    }

    #[test]
    fn test_dedup_news_items_normalizes_title_ellipsis_and_source() {
        let items = vec![
            ni("테슬라 실적 발표 - 한국경제", 300, "한국경제", "https://a"),
            ni("테슬라  실적 발표...", 290, "매일경제", "https://b"),
            ni("테슬라 신공장", 280, "연합뉴스", "https://c"),
        ];
        let out = dedup_news_items(items);
        assert_eq!(out.len(), 2);
        assert_eq!(out[0].title, "테슬라 실적 발표 - 한국경제");
        assert_eq!(out[1].title, "테슬라 신공장");
    }

    #[test]
    fn test_format_news_list_time_today_and_previous_day() {
        let today = parse_pub_date_ts("Fri, 25 Dec 2026 04:50:00 GMT").unwrap(); // 13:50 KST
        let yesterday = parse_pub_date_ts("Thu, 24 Dec 2026 05:44:00 GMT").unwrap(); // 14:44 KST
        let now = parse_pub_date_ts("Fri, 25 Dec 2026 07:00:00 GMT").unwrap();
        assert_eq!(format_news_list_time(today, now), "13:50");
        assert_eq!(format_news_list_time(yesterday, now), "12/24 14:44");
    }
}

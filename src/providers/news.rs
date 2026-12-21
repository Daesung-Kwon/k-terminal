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

fn decode_entities(s: &str) -> String {
    let base = unescape_xml(s).replace("&nbsp;", " ").replace("&#160;", " ");
    decode_numeric_entities(&base)
}

fn strip_html_tags(s: &str) -> String {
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
        .filter(|s| !s.trim().is_empty())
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
}

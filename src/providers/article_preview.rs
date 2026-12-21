//! v1.2.2 온디맨드 기사 도입부 텍스트 발췌 (WebView 없이 도입부 3~5문장만, 최대 650자).
use std::collections::{HashMap, VecDeque};
use std::sync::{Mutex, OnceLock};
use std::time::Duration;

use serde::Serialize;

use super::news::{decode_entities, strip_html_tags};

const PREVIEW_TIMEOUT: Duration = Duration::from_secs(4);
const MAX_BODY_BYTES: usize = 256 * 1024;
const MAX_REDIRECTS: usize = 5;
const CACHE_MAX: usize = 20;
const EXCERPT_MAX_CHARS: usize = 650;
const MAX_SENTENCES: usize = 5;
const MIN_SENTENCE_CHARS: usize = 20;
/// 본문 문장이 이보다 적으면 og:description / meta description 으로 보완
const MIN_BODY_CHARS: usize = 40;

const UA: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

#[derive(Serialize, Clone, Debug, PartialEq)]
pub struct ArticlePreview {
    pub ok: bool,
    pub excerpt: String,
    pub reason: String,
}

impl ArticlePreview {
    fn ok(excerpt: String, reason: &str) -> Self {
        Self { ok: true, excerpt, reason: reason.to_string() }
    }
    fn fail(reason: &str) -> Self {
        Self { ok: false, excerpt: String::new(), reason: reason.to_string() }
    }
}

static CACHE: OnceLock<Mutex<(VecDeque<String>, HashMap<String, ArticlePreview>)>> = OnceLock::new();

fn cache() -> &'static Mutex<(VecDeque<String>, HashMap<String, ArticlePreview>)> {
    CACHE.get_or_init(|| Mutex::new((VecDeque::new(), HashMap::new())))
}

fn cache_get(url: &str) -> Option<ArticlePreview> {
    let guard = cache().lock().ok()?;
    guard.1.get(url).cloned()
}

fn cache_put(url: &str, v: &ArticlePreview) {
    if let Ok(mut guard) = cache().lock() {
        let (order, map) = &mut *guard;
        if !map.contains_key(url) {
            order.push_back(url.to_string());
        }
        map.insert(url.to_string(), v.clone());
        while order.len() > CACHE_MAX {
            if let Some(old) = order.pop_front() {
                map.remove(&old);
            }
        }
    }
}

fn host_of(url: &str) -> String {
    let rest = url.split_once("://").map(|(_, r)| r).unwrap_or(url);
    let host = rest.split(['/', '?', '#']).next().unwrap_or("");
    host.rsplit('@').next().unwrap_or("").split(':').next().unwrap_or("").to_ascii_lowercase()
}

pub fn is_google_news_url(url: &str) -> bool {
    let h = host_of(url);
    h == "news.google.com" || h.ends_with(".news.google.com")
}

/// 256 KB 상한에서 잘린 바이트를 UTF-8 손실 허용으로 문자열화 (멀티바이트 중간 절단 안전)
pub fn decode_limited_bytes(bytes: &[u8]) -> String {
    let slice = if bytes.len() > MAX_BODY_BYTES { &bytes[..MAX_BODY_BYTES] } else { bytes };
    String::from_utf8_lossy(slice).into_owned()
}

fn find_ci(hay: &str, needle_lower: &str, from: usize) -> Option<usize> {
    if from >= hay.len() {
        return None;
    }
    // ASCII 소문자화는 바이트 길이를 바꾸지 않으므로 인덱스를 그대로 쓸 수 있다.
    let lower = hay[from..].to_ascii_lowercase();
    lower.find(needle_lower).map(|p| p + from)
}

/// <script>, <style> 등 블록을 내용째 제거
fn remove_blocks(html: &str, tag: &str) -> String {
    let open = format!("<{}", tag);
    let close = format!("</{}>", tag);
    let mut out = String::with_capacity(html.len());
    let mut pos = 0usize;
    loop {
        let Some(start) = find_ci(html, &open, pos) else {
            out.push_str(&html[pos..]);
            break;
        };
        let after = &html[start + open.len()..];
        let boundary_ok = after.chars().next().map(|c| c == '>' || c.is_whitespace() || c == '/').unwrap_or(true);
        if !boundary_ok {
            out.push_str(&html[pos..start + open.len()]);
            pos = start + open.len();
            continue;
        }
        out.push_str(&html[pos..start]);
        match find_ci(html, &close, start + open.len()) {
            Some(end) => pos = end + close.len(),
            None => break, // 닫는 태그 없이 잘린 경우 나머지 버림
        }
    }
    out
}

fn strip_inline_tags(fragment: &str) -> String {
    const INLINE: &[&str] = &["a", "b", "strong", "i", "em", "span", "u", "font", "small", "mark", "sub", "sup", "code"];
    let mut out = String::with_capacity(fragment.len());
    let mut pos = 0usize;
    while let Some(rel) = fragment[pos..].find('<') {
        let start = pos + rel;
        out.push_str(&fragment[pos..start]);
        let Some(end_rel) = fragment[start..].find('>') else {
            pos = start;
            break;
        };
        let end = start + end_rel + 1;
        let inner = fragment[start + 1..end - 1].trim().trim_start_matches('/').trim();
        let name: String = inner.chars().take_while(|c| c.is_ascii_alphanumeric()).collect::<String>().to_ascii_lowercase();
        if !INLINE.contains(&name.as_str()) {
            out.push_str(&fragment[start..end]);
        }
        pos = end;
    }
    out.push_str(&fragment[pos..]);
    out
}

fn clean_text(fragment: &str) -> String {
    // 인라인 태그(<a>, <b> 등)는 공백 없이 이어 붙여 "교보증권 은" 같은 조사 분리를 막는다
    let fragment = strip_inline_tags(fragment);
    let no_tags = strip_html_tags(&fragment);
    let decoded = decode_entities(&decode_entities(&no_tags));
    let joined = decoded.replace('\u{a0}', " ").split_whitespace().collect::<Vec<_>>().join(" ");
    join_detached_particles(&joined)
}

/// Inline link followed by a line break can detach a Korean particle; rejoin it.
fn join_detached_particles(s: &str) -> String {
    const PARTICLES: &[&str] = &[
        "은", "는", "이", "가", "을", "를", "의", "에", "에서", "에게", "와", "과", "도", "만", "로", "으로", "까지", "부터", "보다", "처럼", "이라는", "라는",
    ];
    let words: Vec<&str> = s.split(' ').collect();
    let mut out: Vec<String> = Vec::with_capacity(words.len());
    for w in words {
        if !out.is_empty() && PARTICLES.contains(&w) {
            let prev_ok = out.last().and_then(|p| p.chars().last()).map(|c| c.is_alphanumeric() || c == ')' || c == ']').unwrap_or(false);
            if prev_ok {
                if let Some(last) = out.last_mut() {
                    last.push_str(w);
                    continue;
                }
            }
        }
        out.push(w.to_string());
    }
    out.join(" ")
}

/// 여는 태그의 끝('>') 다음 위치. 256 KB 절단으로 '>'가 없으면 None.
fn tag_end(html: &str, start: usize) -> Option<usize> {
    html[start..].find('>').map(|p| start + p + 1)
}

/// 인라인 종목정보 레이어(아시아경제 <span id="layerPop" class="lay_feature">...</span>)를 중첩 span 깊이를 세어 제거
fn remove_inline_layer(html: &str) -> String {
    let mut out = html.to_string();
    loop {
        let Some(marker) = find_ci(&out, r#"id="layerpop""#, 0).or_else(|| find_ci(&out, r#"class="lay_feature""#, 0)) else {
            break;
        };
        // 마커가 속한 여는 <span 찾기
        let Some(start) = out[..marker].to_ascii_lowercase().rfind("<span") else { break };
        let Some(mut pos) = tag_end(&out, start) else { break };
        let mut depth = 1usize;
        let mut end = out.len();
        while depth > 0 {
            let next_open = find_ci(&out, "<span", pos);
            let next_close = find_ci(&out, "</span>", pos);
            match (next_open, next_close) {
                (_, None) => break,
                (Some(o), Some(c)) if o < c => {
                    depth += 1;
                    pos = o + 5;
                }
                (_, Some(c)) => {
                    depth -= 1;
                    pos = c + 7;
                    if depth == 0 {
                        end = pos;
                    }
                }
            }
        }
        out.replace_range(start..end, " ");
    }
    out
}

fn collect_paragraphs(scope: &str) -> Vec<String> {
    let mut out = Vec::new();
    let mut pos = 0usize;
    while let Some(start) = find_ci(scope, "<p", pos) {
        let after = &scope[start + 2..];
        let boundary_ok = after.chars().next().map(|c| c == '>' || c.is_whitespace()).unwrap_or(false);
        if !boundary_ok {
            pos = start + 2;
            continue;
        }
        let Some(content_start) = tag_end(scope, start) else { break };
        let end = find_ci(scope, "</p>", content_start).unwrap_or(scope.len());
        // 닫는 태그 없이 다음 <p 가 먼저 나오면 거기까지
        let next_p = find_ci(scope, "<p", content_start).filter(|&n| n < end).unwrap_or(end);
        let text = clean_text(&scope[content_start..next_p]);
        if !text.is_empty() {
            out.push(text);
        }
        pos = next_p.max(content_start);
        if pos >= scope.len() {
            break;
        }
    }
    out
}

/// 본문 영역 후보: itemprop=articleBody > <article> > 문서 전체
fn body_scopes(html: &str) -> Vec<(usize, usize)> {
    let mut scopes = Vec::new();
    for marker in ["itemprop=\"articlebody\"", "itemprop='articlebody'", "itemprop=articlebody"] {
        if let Some(p) = find_ci(html, marker, 0) {
            if let Some(s) = tag_end(html, p) {
                scopes.push((s, html.len()));
            }
        }
    }
    let mut from = 0usize;
    while let Some(p) = find_ci(html, "<article", from) {
        if let Some(s) = tag_end(html, p) {
            let e = find_ci(html, "</article>", s).unwrap_or(html.len());
            scopes.push((s, e));
        }
        from = p + 8;
        if scopes.len() > 6 {
            break;
        }
    }
    scopes.push((0, html.len()));
    scopes
}

fn is_noise(p: &str) -> bool {
    const NOISE: &[&str] = &[
        "저작권", "무단 전재", "무단전재", "재배포", "재판매", "AI 학습", "구독", "기자 =", "▶", "☞", "ⓒ",
        "©", "copyright", "all rights reserved", "newsletter", "sign up", "subscribe", "자료사진",
        "제공.", "관련 기사", "추천 기사", "function(", "var ", "google 검색에서", "제보는", "자동화된 기술로 생성",
    ];
    let lower = p.to_lowercase();
    if NOISE.iter().any(|n| lower.contains(&n.to_lowercase())) {
        return true;
    }
    // 기자 서명: "xxx@yyy.com 홍길동 기자" 또는 "... 기자"로 끝나는 짧은 줄
    if p.contains('@') && p.contains("기자") {
        return true;
    }
    if p.chars().count() < 40 && (p.ends_with(" 기자") || p.ends_with("기자]") || p.ends_with("특파원")) {
        return true;
    }
    // 사진 설명만 있는 줄: "[...]" 로 끝나는 짧은 줄
    if p.starts_with('[') && p.ends_with(']') && p.chars().count() < 60 {
        return true;
    }
    // 코드/스크립트 잔여물
    if p.contains("document.") || p.contains("};") {
        return true;
    }
    false
}

/// "(서울=연합뉴스) 홍길동 기자 = " 형태의 바이라인 접두 제거
fn strip_byline(s: &str) -> String {
    let t = s.trim_start_matches(['▲', '△', '■', '□', '◆', '◇', '●', '○', ' ']);
    if t.starts_with('(') {
        if let Some(close) = t.find(')') {
            if close < 60 && t[..close].contains('=') {
                let rest = &t[close + 1..];
                if let Some(eq) = rest.find(" = ") {
                    if eq < 40 {
                        return rest[eq + 3..].trim().to_string();
                    }
                }
                return rest.trim().to_string();
            }
        }
    }
    t.trim().to_string()
}

fn split_sentences(text: &str) -> Vec<String> {
    let chars: Vec<char> = text.chars().collect();
    let mut out = Vec::new();
    let mut cur = String::new();
    let mut i = 0usize;
    while i < chars.len() {
        let c = chars[i];
        cur.push(c);
        let is_end = matches!(c, '.' | '!' | '?' | '。');
        if is_end {
            // 소수점(3.5%)이나 영문 약어 내부 점은 문장 끝으로 보지 않음
            let prev_digit = i > 0 && chars[i - 1].is_ascii_digit();
            let next_digit = chars.get(i + 1).map(|n| n.is_ascii_digit()).unwrap_or(false);
            let next_ok = chars.get(i + 1).map(|n| n.is_whitespace() || matches!(n, '"' | '”' | '’' | '\'' | ')' | ']')).unwrap_or(true);
            if !(c == '.' && prev_digit && next_digit) && next_ok {
                // 뒤따르는 닫는 따옴표 포함
                while let Some(&n) = chars.get(i + 1) {
                    if matches!(n, '"' | '”' | '’' | '\'' | ')' | ']') {
                        cur.push(n);
                        i += 1;
                    } else {
                        break;
                    }
                }
                let s = cur.trim().to_string();
                if !s.is_empty() {
                    out.push(s);
                }
                cur.clear();
            }
        }
        i += 1;
    }
    let tail = cur.trim().to_string();
    if !tail.is_empty() {
        out.push(tail);
    }
    out
}

fn truncate_utf8_chars(s: &str, max_chars: usize) -> String {
    if s.chars().count() <= max_chars {
        return s.to_string();
    }
    let mut out: String = s.chars().take(max_chars.saturating_sub(1)).collect();
    out = out.trim_end().to_string();
    out.push('…');
    out
}

/// 문단 목록에서 도입부 문장 선택: 정상 문장(20자 이상) 앞 3~5문장, 최대 650자
fn build_excerpt_from_paragraphs(paras: &[String]) -> String {
    let mut sentences: Vec<String> = Vec::new();
    for p in paras {
        let cleaned = strip_byline(p);
        if is_noise(&cleaned) {
            continue;
        }
        for s in split_sentences(&cleaned) {
            let s = strip_byline(&s);
            if s.chars().count() < MIN_SENTENCE_CHARS || is_noise(&s) {
                continue;
            }
            sentences.push(s);
            if sentences.len() >= MAX_SENTENCES {
                break;
            }
        }
        if sentences.len() >= MAX_SENTENCES {
            break;
        }
    }
    sentences.join(" ")
}

fn extract_meta_description(html: &str) -> Option<String> {
    for key in ["og:description", "\"description\"", "'description'"] {
        let mut from = 0usize;
        while let Some(p) = find_ci(html, "<meta", from) {
            let Some(end) = tag_end(html, p) else { break };
            let tag = &html[p..end];
            let tag_lower = tag.to_ascii_lowercase();
            let matches = if key == "og:description" {
                tag_lower.contains("og:description")
            } else {
                tag_lower.contains("name=\"description\"") || tag_lower.contains("name='description'") || tag_lower.contains("name=description")
            };
            if matches {
                if let Some(c) = tag_lower.find("content=") {
                    let rest = &tag[c + 8..];
                    let value = match rest.chars().next() {
                        Some(q @ '"') | Some(q @ '\'') => {
                            let body = &rest[q.len_utf8()..];
                            body.find(q).map(|e| &body[..e]).unwrap_or(body)
                        }
                        _ => rest.trim_end_matches('>').split_whitespace().next().unwrap_or(""),
                    };
                    let text = clean_text(value);
                    if !text.is_empty() {
                        return Some(text);
                    }
                }
            }
            from = end;
        }
    }
    None
}

/// HTML에서 도입부 발췌. 반환: (발췌문, 출처 "body" | "meta")
pub fn extract_excerpt(html: &str) -> Option<(String, &'static str)> {
    if html.trim().is_empty() {
        return None;
    }
    let mut cleaned = html.to_string();
    for tag in ["script", "style", "noscript", "nav", "header", "footer", "aside", "figcaption", "figure", "form"] {
        cleaned = remove_blocks(&cleaned, tag);
    }
    cleaned = remove_inline_layer(&cleaned);
    // HTML 주석 제거
    while let Some(s) = cleaned.find("<!--") {
        match cleaned[s..].find("-->") {
            Some(e) => cleaned.replace_range(s..s + e + 3, " "),
            None => {
                cleaned.truncate(s);
                break;
            }
        }
    }

    let mut best = String::new();
    for (s, e) in body_scopes(&cleaned) {
        if s >= e || s > cleaned.len() {
            continue;
        }
        let scope = &cleaned[s..e.min(cleaned.len())];
        let paras = collect_paragraphs(scope);
        let ex = build_excerpt_from_paragraphs(&paras);
        if ex.chars().count() >= MIN_BODY_CHARS {
            best = ex;
            break;
        }
    }

    if !best.is_empty() {
        return Some((truncate_utf8_chars(&best, EXCERPT_MAX_CHARS), "body"));
    }
    if let Some(meta) = extract_meta_description(html) {
        let meta = strip_byline(&meta);
        if meta.chars().count() >= MIN_SENTENCE_CHARS && !is_noise(&meta) {
            return Some((truncate_utf8_chars(&meta, EXCERPT_MAX_CHARS), "meta"));
        }
    }
    None
}

fn preview_client() -> Option<&'static reqwest::Client> {
    static CLIENT: OnceLock<Option<reqwest::Client>> = OnceLock::new();
    CLIENT
        .get_or_init(|| {
            reqwest::Client::builder()
                .redirect(reqwest::redirect::Policy::limited(MAX_REDIRECTS))
                .timeout(PREVIEW_TIMEOUT)
                .build()
                .ok()
        })
        .as_ref()
}

async fn fetch_preview(url: &str) -> ArticlePreview {
    let Some(client) = preview_client() else {
        return ArticlePreview::fail("client");
    };
    let resp = match client
        .get(url)
        .header("User-Agent", UA)
        .header("Accept", "text/html,application/xhtml+xml")
        .header("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
        .timeout(PREVIEW_TIMEOUT)
        .send()
        .await
    {
        Ok(r) => r,
        Err(e) => {
            return ArticlePreview::fail(if e.is_timeout() { "timeout" } else { "network" });
        }
    };
    if !resp.status().is_success() {
        return ArticlePreview::fail(&format!("http {}", resp.status().as_u16()));
    }
    if is_google_news_url(resp.url().as_str()) {
        return ArticlePreview::fail("google redirect unsupported");
    }
    let mut resp = resp;
    let mut buf: Vec<u8> = Vec::with_capacity(64 * 1024);
    loop {
        match resp.chunk().await {
            Ok(Some(chunk)) => {
                let remain = MAX_BODY_BYTES - buf.len();
                if chunk.len() >= remain {
                    buf.extend_from_slice(&chunk[..remain]);
                    break;
                }
                buf.extend_from_slice(&chunk);
            }
            Ok(None) => break,
            Err(_) => break, // 부분 수신분으로 추출 시도
        }
        if buf.len() >= MAX_BODY_BYTES {
            break;
        }
    }
    if buf.is_empty() {
        return ArticlePreview::fail("empty body");
    }
    let html = decode_limited_bytes(&buf);
    match extract_excerpt(&html) {
        Some((excerpt, src)) => ArticlePreview::ok(excerpt, src),
        None => ArticlePreview::fail("no excerpt"),
    }
}

pub async fn get_article_preview(url: &str) -> ArticlePreview {
    let url = url.trim();
    if !(url.starts_with("http://") || url.starts_with("https://")) {
        return ArticlePreview::fail("invalid url");
    }
    if is_google_news_url(url) {
        return ArticlePreview::fail("google redirect unsupported");
    }
    if let Some(hit) = cache_get(url) {
        return hit;
    }
    let result = fetch_preview(url).await;
    // 성공 결과만 캐시 (일시적 네트워크 실패는 다음 열람 때 재시도)
    if result.ok {
        cache_put(url, &result);
    }
    result
}

#[cfg(test)]
mod tests {
    use super::*;

    const ARTICLE_HTML: &str = r#"<html><head><title>기사</title>
<style>.a{color:red}</style>
<script>var x = "<p>스크립트 안의 가짜 문장입니다. 추출되면 안 됩니다.</p>";</script>
<meta property="og:description" content="메타 설명 문장입니다. 본문이 없을 때 사용됩니다.">
</head><body>
<nav><p>홈 증권 경제 국제 오피니언 메뉴 영역 문장입니다.</p></nav>
<div class="promo"><p>짧은 홍보</p></div>
<article>
<p>(서울=연합뉴스) 홍길동 기자 = 코스피가 21일 외국인 매수세에 힘입어 2,600선을 회복했다. 기관도 사흘 연속 순매수를 이어갔다.</p>
<figure><figcaption><p>서울 중구 하나은행 딜링룸 모습. 사진 설명 문장입니다.</p></figcaption></figure>
<p>한국거래소에 따르면 코스피는 전 거래일보다 1.25% 오른 2,612.40에 장을 마쳤다. 상승 종목 수는 520개였다.</p>
<p>전문가들은 반도체 업종의 실적 기대가 지수 상승을 이끌었다고 분석했다.</p>
<p>다만 환율 변동성이 커지고 있어 단기 조정 가능성에도 유의해야 한다는 의견이 나왔다.</p>
<p>여섯 번째 문단은 도입부 범위 밖이라 포함되지 않아야 하는 문장입니다.</p>
<p>abc@example.com 홍길동 기자</p>
</article>
<aside><p>관련 기사 목록에 있는 다른 기사 제목 문장입니다.</p></aside>
<footer><p>저작권자 (c) 예시뉴스, 무단 전재 및 재배포 금지 문구입니다.</p></footer>
</body></html>"#;

    #[test]
    fn test_extract_body_lead_sentences_and_strip_script_style() {
        let (ex, src) = extract_excerpt(ARTICLE_HTML).unwrap();
        assert_eq!(src, "body");
        assert!(ex.starts_with("코스피가 21일 외국인 매수세에 힘입어 2,600선을 회복했다."), "{}", ex);
        assert!(ex.contains("1.25% 오른"), "decimal point must not split: {}", ex);
        assert!(!ex.contains("스크립트"));
        assert!(!ex.contains("메뉴 영역"));
        assert!(!ex.contains("사진 설명"));
        assert!(!ex.contains("관련 기사"));
        assert!(!ex.contains("무단 전재"));
        assert!(!ex.contains("홍길동 기자"));
        assert!(!ex.contains("여섯 번째 문단"), "max 5 sentences: {}", ex);
        assert!(!ex.contains('<'));
    }

    #[test]
    fn test_og_description_fallback_when_no_paragraphs() {
        let html = r#"<html><head><meta content="환율이 장중 연고점을 새로 썼다. 당국은 시장 상황을 점검했다." property="og:description"></head><body><div>본문 없음</div></body></html>"#;
        let (ex, src) = extract_excerpt(html).unwrap();
        assert_eq!(src, "meta");
        assert_eq!(ex, "환율이 장중 연고점을 새로 썼다. 당국은 시장 상황을 점검했다.");

        let html2 = r#"<html><head><meta name="description" content="미국 뉴욕증시가 기술주 강세로 상승 마감했다고 통신들이 전했다."></head><body></body></html>"#;
        let (ex2, src2) = extract_excerpt(html2).unwrap();
        assert_eq!(src2, "meta");
        assert!(ex2.starts_with("미국 뉴욕증시가"));
    }

    #[test]
    fn test_excerpt_truncates_to_650_chars_utf8_safe() {
        let sentence = format!("{}다. ", "가나다라마바사아자차".repeat(16));
        let html = format!("<article><p>{}</p></article>", sentence.repeat(10));
        let (ex, _) = extract_excerpt(&html).unwrap();
        assert!(ex.chars().count() <= 650);
        assert!(ex.chars().count() > 600);
        assert!(ex.ends_with('…'));
        // UTF-8 경계 확인: 문자열 자체가 유효해야 함
        assert!(std::str::from_utf8(ex.as_bytes()).is_ok());
    }

    #[test]
    fn test_limited_bytes_cut_inside_multibyte_and_empty_html() {
        let mut bytes = b"<article><p>".to_vec();
        bytes.extend("가".repeat(MAX_BODY_BYTES).into_bytes());
        bytes.truncate(MAX_BODY_BYTES + 1); // 상한 초과 + 3바이트 문자 중간에서 잘림
        let s = decode_limited_bytes(&bytes);
        // 손실 치환 문자(U+FFFD, 3바이트) 1개까지 허용
        assert!(s.len() <= MAX_BODY_BYTES + 3);
        assert!(s.starts_with("<article><p>"));
        assert!(extract_excerpt(&s).is_some());
        assert!(extract_excerpt("").is_none());
        assert!(extract_excerpt("   ").is_none());
        assert!(extract_excerpt("<html><body><script>only script</script></body></html>").is_none());
        // 256 KB 절단으로 닫는 태그가 없는 경우에도 패닉 없이 처리
        let truncated = "<article><p>첫 문장은 충분히 길게 작성된 기사 도입부 문장입니다. 두 번째 문장도 충분히 길게 작성되었습니다.</p><p>잘린 문단";
        let (ex, _) = extract_excerpt(truncated).unwrap();
        assert!(ex.starts_with("첫 문장은"));
    }

    #[test]
    fn test_google_news_url_rejected_and_json_shape() {
        assert!(is_google_news_url("https://news.google.com/rss/articles/abc?oc=5"));
        assert!(!is_google_news_url("https://www.yna.co.kr/view/AKR1"));
        let rt = tokio::runtime::Builder::new_current_thread().enable_all().build().unwrap();
        let v = rt.block_on(get_article_preview("https://news.google.com/rss/articles/abc"));
        assert!(!v.ok);
        assert_eq!(v.excerpt, "");
        assert_eq!(v.reason, "google redirect unsupported");
        let bad = rt.block_on(get_article_preview("javascript:alert(1)"));
        assert!(!bad.ok);
        assert_eq!(bad.reason, "invalid url");
    }

    #[test]
    fn test_cache_evicts_oldest_over_20() {
        for i in 0..25 {
            cache_put(&format!("https://example.com/cache-test/{}", i), &ArticlePreview::ok(format!("excerpt {}", i), "body"));
        }
        assert!(cache_get("https://example.com/cache-test/0").is_none());
        assert!(cache_get("https://example.com/cache-test/4").is_none());
        assert!(cache_get("https://example.com/cache-test/5").is_some());
        assert!(cache_get("https://example.com/cache-test/24").is_some());
        let guard = cache().lock().unwrap();
        assert!(guard.0.len() <= CACHE_MAX);
    }
}

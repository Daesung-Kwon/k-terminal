use serde::{Deserialize, Serialize};
use thiserror::Error;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum BoardKind {
    Us,
    Kr,
    MacroCrypto,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum SourceKind {
    Yahoo,
    Upbit,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Quote {
    pub symbol: String,
    pub name_ko: String,
    pub price: f64,
    pub change: f64,
    pub change_pct: f64,
    pub currency: String,
    pub delayed: bool,
    pub updated_ts: i64,
    #[serde(default)]
    pub volume: Option<u64>,
    #[serde(default)]
    pub sparkline: Vec<f64>,
    #[serde(default)]
    pub session: Option<String>,
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct SparkPoint {
    pub ts: i64,
    pub close: f64,
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
pub struct Candle {
    pub ts: i64,
    pub open: f64,
    pub high: f64,
    pub low: f64,
    pub close: f64,
    pub volume: u64,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct NewsItem {
    pub title: String,
    pub pub_date: String,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub pub_ts: Option<i64>,
    /// v1.2.1 기사 상세 팝업용 RSS 요약 (없으면 "")
    #[serde(default)]
    pub summary: String,
    /// v1.2.1 기사 원문 링크 (없으면 "")
    #[serde(default)]
    pub link: String,
    /// v1.2.1 언론사명 (없으면 "")
    #[serde(default)]
    pub source: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct MetricItem {
    pub code: String,
    pub label_ko: String,
    pub value: String,
    pub guide_ko: String,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct StockDetail {
    pub quote: Quote,
    pub points: Vec<SparkPoint>,
    pub candles: Vec<Candle>,
    pub metrics: Vec<MetricItem>,
    pub news: Vec<NewsItem>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct SymbolEntry {
    pub symbol: &'static str,
    pub name_ko: &'static str,
    pub chosung: &'static str,
    pub board: BoardKind,
    pub source: SourceKind,
}

#[derive(Debug, Error)]
pub enum KtermError {
    #[error("network error: {0}")]
    Network(#[from] reqwest::Error),
    #[error("parse error: {0}")]
    Parse(String),
    #[error("no data for {0}")]
    NoData(String),
}

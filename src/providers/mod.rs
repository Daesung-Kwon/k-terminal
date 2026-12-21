use std::sync::OnceLock;
pub mod fundamentals;
pub mod article_preview;
pub mod news;
pub mod presets;
pub mod upbit;
pub mod yahoo;

use crate::models::{Candle, KtermError, NewsItem, Quote, SparkPoint};
use crate::providers::fundamentals::Fundamentals;
use crate::providers::yahoo::{YahooChart, YahooExtraMeta};

#[allow(async_fn_in_trait)]
pub trait MarketDataProvider {
    async fn fetch_yahoo_quotes(&self, symbols: &[(&str, &str)]) -> Vec<(String, Result<YahooChart, KtermError>)>;
    async fn fetch_upbit_quotes(&self, markets: &[&str]) -> Result<Vec<Quote>, KtermError>;
    async fn fetch_board_headlines(&self) -> Vec<NewsItem>;
    async fn fetch_symbol_news(&self, name_ko: &str) -> Vec<NewsItem>;
    async fn fetch_yahoo_detail(&self, symbol: &str, name_ko: &str, range: &str) -> Result<(YahooChart, YahooExtraMeta), KtermError>;
    async fn fetch_upbit_candles(&self, market: &str, range: &str) -> Result<(Vec<Candle>, Vec<SparkPoint>), KtermError>;
    async fn fetch_fundamentals(&self, symbol: &str) -> Fundamentals;
}

#[derive(Clone)]
pub struct FreePublicProvider {
    client: reqwest::Client,
}

impl FreePublicProvider {
    pub fn new(client: reqwest::Client) -> Self {
        Self { client }
    }

    pub async fn fetch_preset_feed(&self) -> crate::providers::presets::PresetFeed {
        presets::fetch_preset_feed(&self.client).await
    }

    pub fn try_default() -> Result<Self, reqwest::Error> {
        static HTTP_CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
        if let Some(c) = HTTP_CLIENT.get() {
            return Ok(Self { client: c.clone() });
        }
        let client = reqwest::Client::builder().build()?;
        let _ = HTTP_CLIENT.set(client.clone());
        Ok(Self { client })
    }
}

impl MarketDataProvider for FreePublicProvider {
    async fn fetch_yahoo_quotes(&self, symbols: &[(&str, &str)]) -> Vec<(String, Result<YahooChart, KtermError>)> {
        yahoo::fetch_yahoo_many(&self.client, symbols).await
    }

    async fn fetch_upbit_quotes(&self, markets: &[&str]) -> Result<Vec<Quote>, KtermError> {
        upbit::fetch_upbit(&self.client, markets).await
    }

    async fn fetch_board_headlines(&self) -> Vec<NewsItem> {
        news::fetch_board_headlines(&self.client).await
    }

    async fn fetch_symbol_news(&self, name_ko: &str) -> Vec<NewsItem> {
        news::fetch_symbol_news(&self.client, name_ko).await
    }

    async fn fetch_yahoo_detail(&self, symbol: &str, name_ko: &str, range: &str) -> Result<(YahooChart, YahooExtraMeta), KtermError> {
        yahoo::fetch_yahoo_chart_range(&self.client, symbol, name_ko, range).await
    }

    async fn fetch_upbit_candles(&self, market: &str, range: &str) -> Result<(Vec<Candle>, Vec<SparkPoint>), KtermError> {
        upbit::fetch_upbit_candles(&self.client, market, range).await
    }

    async fn fetch_fundamentals(&self, symbol: &str) -> Fundamentals {
        fundamentals::fetch_fundamentals(&self.client, symbol).await
    }
}

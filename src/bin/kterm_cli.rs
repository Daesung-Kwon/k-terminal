use std::collections::HashMap;

#[tokio::main]
async fn main() {
    let args: Vec<String> = std::env::args().collect();
    if args.len() < 2 {
        eprintln!("Usage: kterm_cli <board|search|detail> [args...]");
        return;
    }

    match args[1].to_lowercase().as_str() {
        "board" => cmd_board(&args).await,
        "search" => cmd_search(&args),
        "detail" => cmd_detail(&args).await,
        _ => eprintln!("Unknown command: {}", args[1]),
    }
}

// ── board ────────────────────────────────────────────────────────

fn parse_board_kind(s: &str) -> Option<kterm_core::models::BoardKind> {
    match s.to_lowercase().as_str() {
        "us" => Some(kterm_core::models::BoardKind::Us),
        "kr" => Some(kterm_core::models::BoardKind::Kr),
        "macro" | "crypto" | "all" => Some(kterm_core::models::BoardKind::MacroCrypto),
        _ => None,
    }
}

async fn cmd_board(args: &[String]) {
    let kind_str = args.get(2).map(|s| s.as_str()).unwrap_or("all");

    // If "all", handle each board separately for per-board summaries
    if kind_str == "all" {
        let mut total_ok = 0usize;
        let mut total_fail = 0usize;
        let t_all_start = std::time::Instant::now();

        for bk in [
            kterm_core::models::BoardKind::Us,
            kterm_core::models::BoardKind::Kr,
            kterm_core::models::BoardKind::MacroCrypto,
        ] {
            let (ok, fail) = cmd_board_single(bk).await;
            total_ok += ok;
            total_fail += fail;
            println!(); // blank line between boards
        }

        // Overall summary
        let t_all_elapsed = t_all_start.elapsed().as_millis();
        let total_symbols = kterm_core::presets::all_presets().len();

        println!("=== 전체 요약 ===");
        println!(
            "전체 종목: {} / 성공 {} / 실패 {}, 소요 {} ms",
            total_symbols, total_ok, total_fail, t_all_elapsed
        );
    } else if let Some(bk) = parse_board_kind(kind_str) {
        let _ = cmd_board_single(bk).await;
    } else {
        eprintln!("Unknown board kind: {}", kind_str);
    }
}

async fn cmd_board_single(board: kterm_core::models::BoardKind) -> (usize, usize) {
    let t0 = std::time::Instant::now();
    let entries = kterm_core::presets::board_entries(board);

    // Separate by source
    let upbit_symbols: Vec<&str> = entries
        .iter()
        .filter(|e| e.source == kterm_core::models::SourceKind::Upbit)
        .map(|e| e.symbol)
        .collect();
    let yahoo_entries: Vec<(&str, &str)> = entries
        .iter()
        .filter(|e| e.source == kterm_core::models::SourceKind::Yahoo)
        .map(|e| (e.symbol, e.name_ko))
        .collect();

    // Fetch quotes
    let client = reqwest::Client::builder().build().unwrap();

    let mut upbit_quotes: HashMap<String, kterm_core::models::Quote> = HashMap::new();
    if !upbit_symbols.is_empty() {
        match kterm_core::providers::upbit::fetch_upbit(&client, &upbit_symbols).await {
            Ok(quotes) => {
                for q in quotes {
                    upbit_quotes.insert(q.symbol.clone(), q);
                }
            }
            Err(e) => eprintln!("Upbit fetch error: {}", e),
        }
    }

    let mut yahoo_quotes: HashMap<String, kterm_core::models::Quote> = HashMap::new();
    if !yahoo_entries.is_empty() {
        let results = kterm_core::providers::yahoo::fetch_yahoo_many(&client, &yahoo_entries).await;
        for (sym, res) in results {
            if let Ok(chart) = res {
                yahoo_quotes.insert(sym, chart.quote);
            } else {
                eprintln!("Yahoo fetch error for {}: {}", sym, res.unwrap_err());
            }
        }
    }

    // Print per-board header
    let board_name = match board {
        kterm_core::models::BoardKind::Us => "US",
        kterm_core::models::BoardKind::Kr => "KR",
        kterm_core::models::BoardKind::MacroCrypto => "MACRO/CRYPTO",
    };

    println!("=== {} ===", board_name);

    let mut ok_count = 0usize;
    let mut fail_count = 0usize;

    for e in entries {
        let quote = match e.source {
            kterm_core::models::SourceKind::Upbit => upbit_quotes.get(e.symbol),
            kterm_core::models::SourceKind::Yahoo => yahoo_quotes.get(e.symbol),
        };

        if let Some(q) = quote {
            let delayed_str = if q.delayed { "지연" } else { "실시간" };
            println!(
                "{} {} {:.2} {:+.2} {:.2}% {} {}",
                q.symbol, q.name_ko, q.price, q.change, q.change_pct, q.currency, delayed_str
            );
            ok_count += 1;
        } else {
            fail_count += 1;
            println!("실패: {} {}", e.symbol, e.name_ko);
        }
    }

    let elapsed = t0.elapsed().as_millis();
    // Per-board summary
    let total = entries.len();
    println!();
    println!(
        "=== {} 요약: 성공 {} / {}, 실패 {}, 소요 {} ms ===",
        board_name, ok_count, total - fail_count, fail_count, elapsed
    );
    (ok_count, fail_count)
}

// ── search ───────────────────────────────────────────────────────

fn cmd_search(args: &[String]) {
    let query = if args.len() > 2 {
        // Merge remaining args into a single query (handles multi-word)
        args[2..].join(" ")
    } else {
        String::new()
    };

    if query.is_empty() {
        eprintln!("Usage: kterm_cli search <query>");
        return;
    }

    let results = kterm_core::search::search_symbols(&query);

    if results.is_empty() {
        println!("결과 없음");
    } else {
        for entry in &results {
            println!(
                "{} {} (초성: {})",
                entry.symbol, entry.name_ko, entry.chosung
            );
        }
    }
}

// ── detail ───────────────────────────────────────────────────────

async fn cmd_detail(args: &[String]) {
    let symbol = if args.len() > 2 {
        &args[2]
    } else {
        eprintln!("Usage: kterm_cli detail <symbol>");
        return;
    };

    // Look up in dictionary (case-insensitive)
    let entry_opt = kterm_core::search::dictionary()
        .into_iter()
        .find(|e| e.symbol.eq_ignore_ascii_case(symbol));

    if entry_opt.is_none() {
        // Fall back to presets
        let preset_entry = kterm_core::presets::find_preset(symbol);
        match preset_entry {
            Some(e) => cmd_detail_from_entry(e).await,
            None => {
                // Use raw symbol as Yahoo lookup with name = symbol itself
                println!("{} (미등록)", symbol);
                let client = reqwest::Client::builder().build().unwrap();
                match kterm_core::providers::yahoo::fetch_yahoo_chart(&client, symbol, symbol).await {
                    Ok(chart) => print_detail(&chart.quote, &chart.points),
                    Err(e) => eprintln!("조회 실패: {}", e),
                }
            }
        }
    } else {
        cmd_detail_from_entry(entry_opt.unwrap()).await;
    }
}

async fn cmd_detail_from_entry(entry: &kterm_core::models::SymbolEntry) {
    let client = reqwest::Client::builder().build().unwrap();

    match entry.source {
        kterm_core::models::SourceKind::Upbit => {
            // For Upbit, fetch directly by symbol (market format like KRW-BTC)
            match kterm_core::providers::upbit::fetch_upbit(&client, &[entry.symbol]).await {
                Ok(quotes) => {
                    if let Some(q) = quotes.into_iter().next() {
                        print_detail(&q, &[]);
                    } else {
                        eprintln!("조회 실패: 데이터 없음");
                    }
                }
                Err(e) => eprintln!("조회 실패: {}", e),
            }
        }
        kterm_core::models::SourceKind::Yahoo => {
            match kterm_core::providers::yahoo::fetch_yahoo_chart(&client, entry.symbol, entry.name_ko).await {
                Ok(chart) => print_detail(&chart.quote, &chart.points),
                Err(e) => eprintln!("조회 실패: {}", e),
            }
        }
    }
}

fn print_detail(quote: &kterm_core::models::Quote, points: &[kterm_core::models::SparkPoint]) {
    println!("{}", quote.symbol);
    println!("{}", quote.name_ko);
    println!("가격: {:.2}", quote.price);
    println!("변동: {:.2} ({:.2}%)", quote.change, quote.change_pct);

    if !quote.currency.is_empty() {
        println!("통화: {}", quote.currency);
    }

    // Metric guides (values are "-" since not in API response)
    for code in ["PER", "PBR", "MCAP", "52W", "VOL"] {
        if let Some(guide) = kterm_core::presets::metric_guide(code) {
            println!("{}: - {}", code, guide);
        }
    }

    // Spark points info
    println!("종가 포인트 개수: {}", points.len());
}

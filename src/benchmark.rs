//! v1.4.0 벤치마크 겹쳐보기: 기간 시작점 기준 수익률(%) 정규화 비교
use serde::Serialize;

use crate::models::Candle;

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct BenchmarkSeries {
    pub benchmark_symbol: String,
    pub benchmark_label: String,
    pub aligned_points: Vec<AlignedReturnPoint>,
    pub asset_return_pct: f64,
    pub benchmark_return_pct: f64,
    pub relative_alpha_pct: f64,
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize)]
pub struct AlignedReturnPoint {
    pub timestamp: i64,
    /// 자산 캔들 배열에서의 인덱스 (차트 X 위치 매핑용)
    pub asset_index: usize,
    pub asset_pct: f64,
    pub benchmark_pct: f64,
}

const INTRADAY_TOLERANCE_SECS: i64 = 15 * 60;

fn median_gap(c: &[Candle]) -> i64 {
    if c.len() < 2 {
        return 0;
    }
    let mut gaps: Vec<i64> = c.windows(2).map(|w| (w[1].ts - w[0].ts).abs()).collect();
    gaps.sort_unstable();
    gaps[gaps.len() / 2]
}

fn valid(c: &Candle) -> bool {
    c.close.is_finite()
}

/// 타임스탬프 매칭:
/// - 일봉(중앙 간격 >= 20시간): UTC 날짜(ts / 86400) 기준 교집합
/// - 분봉: 가장 가까운 벤치마크 타임스탬프(±15분 이내)
/// 시작점 종가가 <= 0 이거나 매칭 포인트 < 2 이면 None.
pub fn compute_benchmark_overlay(
    asset_candles: &[Candle],
    bench_candles: &[Candle],
    bench_symbol: &str,
    bench_label: &str,
) -> Option<BenchmarkSeries> {
    if asset_candles.len() < 2 || bench_candles.len() < 2 {
        return None;
    }
    let daily = median_gap(asset_candles) >= 20 * 3_600 || median_gap(bench_candles) >= 20 * 3_600;
    let mut pairs: Vec<(usize, f64, f64, i64)> = Vec::new();

    if daily {
        let mut bmap: std::collections::HashMap<i64, f64> = std::collections::HashMap::new();
        for b in bench_candles.iter().filter(|b| valid(b)) {
            bmap.insert(b.ts.div_euclid(86_400), b.close);
        }
        for (i, a) in asset_candles.iter().enumerate() {
            if !valid(a) {
                continue;
            }
            if let Some(&bc) = bmap.get(&a.ts.div_euclid(86_400)) {
                pairs.push((i, a.close, bc, a.ts));
            }
        }
    } else {
        let mut bench: Vec<&Candle> = bench_candles.iter().filter(|b| valid(b)).collect();
        bench.sort_by_key(|b| b.ts);
        for (i, a) in asset_candles.iter().enumerate() {
            if !valid(a) {
                continue;
            }
            let pos = bench.partition_point(|b| b.ts < a.ts);
            let mut best: Option<(i64, f64)> = None;
            for j in [pos.wrapping_sub(1), pos] {
                if let Some(b) = bench.get(j) {
                    let d = (b.ts - a.ts).abs();
                    if d <= INTRADAY_TOLERANCE_SECS && best.map_or(true, |(bd, _)| d < bd) {
                        best = Some((d, b.close));
                    }
                }
            }
            if let Some((_, bc)) = best {
                pairs.push((i, a.close, bc, a.ts));
            }
        }
    }

    if pairs.len() < 2 {
        return None;
    }
    let base_a = pairs[0].1;
    let base_b = pairs[0].2;
    if !(base_a > 0.0) || !(base_b > 0.0) {
        return None;
    }
    let aligned_points: Vec<AlignedReturnPoint> = pairs
        .iter()
        .map(|&(i, ac, bc, ts)| AlignedReturnPoint {
            timestamp: ts,
            asset_index: i,
            asset_pct: (ac / base_a - 1.0) * 100.0,
            benchmark_pct: (bc / base_b - 1.0) * 100.0,
        })
        .filter(|p| p.asset_pct.is_finite() && p.benchmark_pct.is_finite())
        .collect();
    if aligned_points.len() < 2 {
        return None;
    }
    let last = aligned_points[aligned_points.len() - 1];
    Some(BenchmarkSeries {
        benchmark_symbol: bench_symbol.to_string(),
        benchmark_label: bench_label.to_string(),
        asset_return_pct: last.asset_pct,
        benchmark_return_pct: last.benchmark_pct,
        relative_alpha_pct: last.asset_pct - last.benchmark_pct,
        aligned_points,
    })
}

/// 선택 종목에 맞는 벤치마크 (symbol, label).
/// 한국 종목(.KS/.KQ 6자리, ^KS11/^KQ11) → ^KS11 코스피, SPY 자신 → QQQ, 그 외 미국·크립토 → SPY
pub fn benchmark_for_symbol(symbol: &str) -> (&'static str, &'static str) {
    let s = symbol.trim().to_ascii_uppercase();
    let kr_code = s
        .strip_suffix(".KS")
        .or_else(|| s.strip_suffix(".KQ"))
        .map(|c| c.len() == 6 && c.chars().all(|ch| ch.is_ascii_digit()))
        .unwrap_or(false);
    if kr_code || s == "^KS11" || s == "^KQ11" || (s.len() == 6 && s.chars().all(|c| c.is_ascii_digit())) {
        ("^KS11", "코스피")
    } else if s == "SPY" {
        ("QQQ", "QQQ")
    } else {
        ("SPY", "SPY")
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn c(ts: i64, close: f64) -> Candle {
        Candle { ts, open: close, high: close, low: close, close, volume: 0 }
    }

    #[test]
    fn test_compute_benchmark_overlay_normalizes_returns_and_alpha() {
        let d = 86_400;
        let base = 1_790_000_000 / d * d;
        let asset = vec![c(base, 100.0), c(base + d, 101.0), c(base + 2 * d, 110.0), c(base + 3 * d, 112.0)];
        let bench = vec![c(base + 3600, 400.0), c(base + 2 * d + 3600, 408.0), c(base + 3 * d + 3600, 416.0)];
        let s = compute_benchmark_overlay(&asset, &bench, "SPY", "SPY").expect("overlay");
        assert_eq!(s.benchmark_symbol, "SPY");
        assert_eq!(s.benchmark_label, "SPY");
        assert_eq!(s.aligned_points.len(), 3);
        assert!(s.aligned_points[0].asset_pct.abs() < 1e-9);
        assert!(s.aligned_points[0].benchmark_pct.abs() < 1e-9);
        assert!((s.aligned_points[1].asset_pct - 10.0).abs() < 1e-9);
        assert!((s.aligned_points[1].benchmark_pct - 2.0).abs() < 1e-9);
        assert!((s.asset_return_pct - 12.0).abs() < 1e-9);
        assert!((s.benchmark_return_pct - 4.0).abs() < 1e-9);
        assert!((s.relative_alpha_pct - 8.0).abs() < 1e-9);
    }

    #[test]
    fn test_compute_benchmark_overlay_handles_empty_or_zero_base() {
        let d = 86_400;
        let base = 1_790_000_000 / d * d;
        let ok = vec![c(base, 100.0), c(base + d, 101.0)];
        assert!(compute_benchmark_overlay(&[], &ok, "SPY", "SPY").is_none());
        assert!(compute_benchmark_overlay(&ok, &[], "SPY", "SPY").is_none());
        let zero_asset = vec![c(base, 0.0), c(base + d, 101.0)];
        assert!(compute_benchmark_overlay(&zero_asset, &ok, "SPY", "SPY").is_none());
        let zero_bench = vec![c(base, 0.0), c(base + d, 5.0)];
        assert!(compute_benchmark_overlay(&ok, &zero_bench, "SPY", "SPY").is_none());
        let one = vec![c(base + 10 * d, 50.0)];
        assert!(compute_benchmark_overlay(&ok, &one, "SPY", "SPY").is_none());
    }

    #[test]
    fn test_compute_benchmark_overlay_intraday_nearest_within_15min() {
        let t = 1_790_000_000;
        let asset = vec![c(t, 100.0), c(t + 900, 102.0), c(t + 1800, 104.0)];
        let bench = vec![c(t + 60, 50.0), c(t + 840, 50.5), c(t + 1800 + 1200, 60.0)];
        let s = compute_benchmark_overlay(&asset, &bench, "SPY", "SPY").expect("overlay");
        // 세 번째 자산 포인트는 가장 가까운 벤치마크가 20분 거리 → 제외
        assert_eq!(s.aligned_points.len(), 2);
        assert!((s.asset_return_pct - 2.0).abs() < 1e-9);
        assert!((s.benchmark_return_pct - 1.0).abs() < 1e-9);
    }

    #[test]
    fn test_benchmark_for_symbol_rules() {
        assert_eq!(benchmark_for_symbol("TSLA"), ("SPY", "SPY"));
        assert_eq!(benchmark_for_symbol("KRW-BTC"), ("SPY", "SPY"));
        assert_eq!(benchmark_for_symbol("SPY"), ("QQQ", "QQQ"));
        assert_eq!(benchmark_for_symbol("005930.KS"), ("^KS11", "코스피"));
        assert_eq!(benchmark_for_symbol("035720.KQ"), ("^KS11", "코스피"));
    }
}

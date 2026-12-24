//! 차트 OHLCV 봉으로부터 가격 구간별 거래량 분포(Volume Profile)를 계산한다.
//! Android Canvas 반투명 오버레이가 바로 소비할 수 있도록 정규화 비율과 POC를 함께 반환한다.

use serde::Serialize;

use crate::models::Candle;

/// 기본 가격 구간 수. 호출 측이 12~16 범위를 그대로 넘길 수 있다.
pub const DEFAULT_BIN_COUNT: usize = 16;
const MIN_BIN_COUNT: usize = 1;
const MAX_BIN_COUNT: usize = 64;

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct VolumeProfileBin {
    pub index: usize,
    pub price_low: f64,
    pub price_high: f64,
    pub price_mid: f64,
    pub volume: f64,
    /// 최대 구간 거래량 대비 `0.0..=1.0` 정규화 비율
    pub ratio: f64,
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct VolumeProfile {
    pub ok: bool,
    pub bin_count: usize,
    pub price_low: f64,
    pub price_high: f64,
    pub poc_price: Option<f64>,
    pub poc_index: Option<usize>,
    pub total_volume: f64,
    pub bins: Vec<VolumeProfileBin>,
}

impl VolumeProfile {
    pub fn empty() -> Self {
        VolumeProfile {
            ok: false,
            bin_count: 0,
            price_low: 0.0,
            price_high: 0.0,
            poc_price: None,
            poc_index: None,
            total_volume: 0.0,
            bins: Vec::new(),
        }
    }
}

fn clamp_bin_count(bin_count: usize) -> usize {
    if bin_count == 0 {
        DEFAULT_BIN_COUNT
    } else {
        bin_count.clamp(MIN_BIN_COUNT, MAX_BIN_COUNT)
    }
}

fn finite_range(c: &Candle) -> Option<(f64, f64, f64)> {
    if !c.low.is_finite() || !c.high.is_finite() {
        return None;
    }
    let (lo, hi) = if c.low <= c.high {
        (c.low, c.high)
    } else {
        (c.high, c.low)
    };
    Some((lo, hi, c.volume as f64))
}

fn bin_index_for_price(price: f64, price_low: f64, price_high: f64, bin_count: usize) -> usize {
    if bin_count <= 1 || price_high <= price_low {
        return 0;
    }
    if price <= price_low {
        return 0;
    }
    if price >= price_high {
        return bin_count - 1;
    }
    let width = (price_high - price_low) / bin_count as f64;
    let mut idx = ((price - price_low) / width).floor() as usize;
    if idx >= bin_count {
        idx = bin_count - 1;
    }
    idx
}

/// `bin_count == 0`이면 기본 16구간을 사용한다.
/// 각 봉의 `[low, high]`에 거래량을 가격 길이 비율로 배분하고, 최대 매물대(POC)와
/// 구간별 `0.0..=1.0` 정규화 비율을 계산한다.
pub fn compute_volume_profile(candles: &[Candle], bin_count: usize) -> VolumeProfile {
    let n = clamp_bin_count(bin_count);
    let mut ranges: Vec<(f64, f64, f64)> = Vec::new();
    for c in candles {
        if let Some(r) = finite_range(c) {
            ranges.push(r);
        }
    }
    if ranges.is_empty() {
        return VolumeProfile::empty();
    }

    let mut price_low = f64::INFINITY;
    let mut price_high = f64::NEG_INFINITY;
    for &(lo, hi, _) in &ranges {
        if lo < price_low {
            price_low = lo;
        }
        if hi > price_high {
            price_high = hi;
        }
    }
    if !price_low.is_finite() || !price_high.is_finite() {
        return VolumeProfile::empty();
    }

    let mut volumes = vec![0.0_f64; n];
    let span = price_high - price_low;

    if span <= 0.0 {
        let total: f64 = ranges.iter().map(|r| r.2).sum();
        volumes[0] = total;
    } else {
        let width = span / n as f64;
        for &(lo, hi, vol) in &ranges {
            if vol <= 0.0 {
                continue;
            }
            if hi <= lo {
                let idx = bin_index_for_price(lo, price_low, price_high, n);
                volumes[idx] += vol;
                continue;
            }
            let candle_span = hi - lo;
            for (i, slot) in volumes.iter_mut().enumerate() {
                let bin_lo = price_low + width * i as f64;
                let bin_hi = if i + 1 == n {
                    price_high
                } else {
                    price_low + width * (i + 1) as f64
                };
                let overlap_lo = lo.max(bin_lo);
                let overlap_hi = hi.min(bin_hi);
                if overlap_hi > overlap_lo {
                    *slot += vol * (overlap_hi - overlap_lo) / candle_span;
                }
            }
        }
    }

    let total_volume: f64 = volumes.iter().sum();
    let mut poc_index = 0usize;
    let mut max_vol = volumes[0];
    for (i, &v) in volumes.iter().enumerate().skip(1) {
        if v > max_vol {
            max_vol = v;
            poc_index = i;
        }
    }

    let width = if span > 0.0 { span / n as f64 } else { 0.0 };
    let bins: Vec<VolumeProfileBin> = volumes
        .iter()
        .enumerate()
        .map(|(i, &volume)| {
            let bin_lo = if span > 0.0 {
                price_low + width * i as f64
            } else {
                price_low
            };
            let bin_hi = if span > 0.0 {
                if i + 1 == n {
                    price_high
                } else {
                    price_low + width * (i + 1) as f64
                }
            } else {
                price_high
            };
            let ratio = if max_vol > 0.0 {
                (volume / max_vol).clamp(0.0, 1.0)
            } else {
                0.0
            };
            VolumeProfileBin {
                index: i,
                price_low: bin_lo,
                price_high: bin_hi,
                price_mid: (bin_lo + bin_hi) / 2.0,
                volume,
                ratio,
            }
        })
        .collect();

    let poc_price = bins.get(poc_index).map(|b| b.price_mid);

    VolumeProfile {
        ok: true,
        bin_count: n,
        price_low,
        price_high,
        poc_price,
        poc_index: Some(poc_index),
        total_volume,
        bins,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn candle(low: f64, high: f64, volume: u64) -> Candle {
        Candle {
            ts: 0,
            open: low,
            high,
            low,
            close: high,
            volume,
        }
    }

    fn assert_ratios_in_unit_interval(profile: &VolumeProfile) {
        for bin in &profile.bins {
            assert!(
                (0.0..=1.0).contains(&bin.ratio),
                "ratio {} out of 0.0..=1.0",
                bin.ratio
            );
        }
        if profile.ok && profile.bins.iter().any(|b| b.volume > 0.0) {
            let max_ratio = profile.bins.iter().map(|b| b.ratio).fold(0.0_f64, f64::max);
            assert!((max_ratio - 1.0).abs() < 1e-12);
        }
    }

    #[test]
    fn test_empty_input_returns_empty_profile() {
        let p = compute_volume_profile(&[], 16);
        assert!(!p.ok);
        assert!(p.bins.is_empty());
        assert_eq!(p.poc_price, None);
        assert_eq!(p.poc_index, None);
        assert_eq!(p.total_volume, 0.0);
        assert_ratios_in_unit_interval(&p);
    }

    #[test]
    fn test_single_candle_distributes_across_range() {
        let p = compute_volume_profile(&[candle(100.0, 116.0, 160)], 16);
        assert!(p.ok);
        assert_eq!(p.bin_count, 16);
        assert_eq!(p.bins.len(), 16);
        assert!((p.price_low - 100.0).abs() < 1e-12);
        assert!((p.price_high - 116.0).abs() < 1e-12);
        let sum: f64 = p.bins.iter().map(|b| b.volume).sum();
        assert!((sum - 160.0).abs() < 1e-9);
        assert!((p.total_volume - 160.0).abs() < 1e-9);
        for bin in &p.bins {
            assert!((bin.volume - 10.0).abs() < 1e-9);
            assert!((bin.ratio - 1.0).abs() < 1e-12);
        }
        assert_eq!(p.poc_index, Some(0));
        assert_ratios_in_unit_interval(&p);
    }

    #[test]
    fn test_zero_range_high_equals_low() {
        let p = compute_volume_profile(&[candle(50.0, 50.0, 80), candle(50.0, 50.0, 20)], 12);
        assert!(p.ok);
        assert_eq!(p.bin_count, 12);
        assert!((p.price_low - 50.0).abs() < 1e-12);
        assert!((p.price_high - 50.0).abs() < 1e-12);
        assert!((p.bins[0].volume - 100.0).abs() < 1e-9);
        for bin in p.bins.iter().skip(1) {
            assert_eq!(bin.volume, 0.0);
            assert_eq!(bin.ratio, 0.0);
        }
        assert_eq!(p.poc_index, Some(0));
        assert_eq!(p.poc_price, Some(50.0));
        assert!((p.bins[0].ratio - 1.0).abs() < 1e-12);
        assert_ratios_in_unit_interval(&p);
    }

    #[test]
    fn test_multi_candle_distribution_and_poc() {
        // 전체 범위 100~200, 10구간(폭 10).
        // 저가 봉 10 + 고가 봉 100 → POC는 190~200 구간 중심 195.
        let candles = [candle(100.0, 110.0, 10), candle(190.0, 200.0, 100)];
        let p = compute_volume_profile(&candles, 10);
        assert!(p.ok);
        assert_eq!(p.bin_count, 10);
        assert!((p.bins[0].volume - 10.0).abs() < 1e-9);
        assert!((p.bins[9].volume - 100.0).abs() < 1e-9);
        for bin in p.bins.iter().skip(1).take(8) {
            assert!(bin.volume.abs() < 1e-12);
        }
        assert_eq!(p.poc_index, Some(9));
        let poc = p.poc_price.expect("poc");
        assert!((poc - 195.0).abs() < 1e-9);
        assert!((p.bins[9].ratio - 1.0).abs() < 1e-12);
        assert!((p.bins[0].ratio - 0.1).abs() < 1e-12);
        let sum: f64 = p.bins.iter().map(|b| b.volume).sum();
        assert!((sum - 110.0).abs() < 1e-9);
        assert_ratios_in_unit_interval(&p);
    }

    #[test]
    fn test_partial_overlap_splits_volume_by_price_length() {
        // 구간 2개: [0,10), [10,20]. 봉 [5,15] 거래량 100 → 각 50.
        let p = compute_volume_profile(&[candle(5.0, 15.0, 100)], 2);
        // 전체 범위는 봉의 low/high인 5~15, 2구간 폭 5: [5,10), [10,15]
        assert!(p.ok);
        assert_eq!(p.bins.len(), 2);
        assert!((p.bins[0].volume - 50.0).abs() < 1e-9);
        assert!((p.bins[1].volume - 50.0).abs() < 1e-9);
        assert_ratios_in_unit_interval(&p);
    }

    #[test]
    fn test_default_bin_count_when_zero() {
        let p = compute_volume_profile(&[candle(10.0, 20.0, 16)], 0);
        assert_eq!(p.bin_count, DEFAULT_BIN_COUNT);
        assert_eq!(p.bins.len(), DEFAULT_BIN_COUNT);
        assert_ratios_in_unit_interval(&p);
    }

    #[test]
    fn test_normalization_never_exceeds_one() {
        let candles = [
            candle(10.0, 12.0, 5),
            candle(11.0, 18.0, 40),
            candle(17.0, 19.0, 7),
        ];
        let p = compute_volume_profile(&candles, 12);
        assert!(p.ok);
        assert_ratios_in_unit_interval(&p);
        let poc = p.poc_index.expect("poc index");
        assert!((p.bins[poc].ratio - 1.0).abs() < 1e-12);
        for (i, bin) in p.bins.iter().enumerate() {
            if i != poc {
                assert!(bin.ratio <= 1.0);
            }
        }
    }

    #[test]
    fn test_non_finite_candles_are_ignored() {
        let bad = Candle {
            ts: 0,
            open: f64::NAN,
            high: f64::NAN,
            low: f64::NAN,
            close: 1.0,
            volume: 999,
        };
        let p = compute_volume_profile(&[bad, candle(1.0, 2.0, 10)], 4);
        assert!(p.ok);
        assert!((p.total_volume - 10.0).abs() < 1e-9);
        assert_ratios_in_unit_interval(&p);
    }
}

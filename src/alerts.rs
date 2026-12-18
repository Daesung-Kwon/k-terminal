use serde::{Deserialize, Serialize};

use crate::models::Quote;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
pub enum AlertKind {
    Above,
    Below,
    PctMove,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct AlertRule {
    pub id: String,
    pub symbol: String,
    pub name: String,
    pub kind: AlertKind,
    pub threshold: f64,
    #[serde(default = "default_cooldown_min")]
    pub cooldown_min: u32,
    #[serde(default)]
    pub last_triggered_ts: i64,
    #[serde(default = "default_enabled")]
    pub enabled: bool,
}

fn default_cooldown_min() -> u32 {
    15
}

fn default_enabled() -> bool {
    true
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct TriggeredAlert {
    pub rule_id: String,
    pub symbol: String,
    pub name: String,
    pub kind: AlertKind,
    pub price: f64,
    pub change_pct: f64,
    pub threshold: f64,
    pub triggered_ts: i64,
    pub message: String,
}

fn format_alert_message(rule: &AlertRule, q: &Quote) -> String {
    match rule.kind {
        AlertKind::Above => format!("{} 목표가 이상 돌파 ({:.2})", q.symbol, q.price),
        AlertKind::Below => format!("{} 목표가 이하 도달 ({:.2})", q.symbol, q.price),
        AlertKind::PctMove => {
            if q.change_pct >= 0.0 {
                format!("{} +{:.1}% 급등", q.symbol, q.change_pct)
            } else {
                format!("{} -{:.1}% 급락", q.symbol, q.change_pct.abs())
            }
        }
    }
}

/// Pure function evaluating local alert rules against current quotes with cooldown (default 15 min).
pub fn evaluate_alerts(
    quotes: &[Quote],
    rules: &mut [AlertRule],
    now_ts: i64,
) -> Vec<TriggeredAlert> {
    let mut triggered = Vec::new();

    for rule in rules.iter_mut() {
        if !rule.enabled {
            continue;
        }
        let cooldown_min = if rule.cooldown_min == 0 {
            15
        } else {
            rule.cooldown_min
        };
        let cooldown_sec = cooldown_min as i64 * 60;
        if rule.last_triggered_ts > 0 && (now_ts - rule.last_triggered_ts) < cooldown_sec {
            continue;
        }

        let Some(q) = quotes
            .iter()
            .find(|q| q.symbol.eq_ignore_ascii_case(&rule.symbol))
        else {
            continue;
        };

        let hit = match rule.kind {
            AlertKind::Above => q.price >= rule.threshold,
            AlertKind::Below => q.price <= rule.threshold,
            AlertKind::PctMove => q.change_pct.abs() >= rule.threshold.abs(),
        };

        if hit {
            rule.last_triggered_ts = now_ts;
            let message = format_alert_message(rule, q);
            triggered.push(TriggeredAlert {
                rule_id: rule.id.clone(),
                symbol: q.symbol.clone(),
                name: rule.name.clone(),
                kind: rule.kind,
                price: q.price,
                change_pct: q.change_pct,
                threshold: rule.threshold,
                triggered_ts: now_ts,
                message,
            });
        }
    }

    triggered
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_quote(symbol: &str, price: f64, change_pct: f64) -> Quote {
        Quote {
            symbol: symbol.to_string(),
            name_ko: symbol.to_string(),
            price,
            change: 0.0,
            change_pct,
            currency: "USD".to_string(),
            delayed: false,
            updated_ts: 1000,
            volume: None,
            sparkline: vec![],
            session: None,
        }
    }

    #[test]
    fn test_evaluate_alerts_above_below_pct() {
        let quotes = vec![
            sample_quote("TSLA", 420.0, 3.4),
            sample_quote("NVDA", 118.0, -4.2),
        ];
        let mut rules = vec![
            AlertRule {
                id: "r1".into(),
                symbol: "TSLA".into(),
                name: "테슬라".into(),
                kind: AlertKind::Above,
                threshold: 400.0,
                cooldown_min: 15,
                last_triggered_ts: 0,
                enabled: true,
            },
            AlertRule {
                id: "r2".into(),
                symbol: "NVDA".into(),
                name: "엔비디아".into(),
                kind: AlertKind::Below,
                threshold: 120.0,
                cooldown_min: 15,
                last_triggered_ts: 0,
                enabled: true,
            },
            AlertRule {
                id: "r3".into(),
                symbol: "tsla".into(),
                name: "테슬라".into(),
                kind: AlertKind::PctMove,
                threshold: 3.0,
                cooldown_min: 15,
                last_triggered_ts: 0,
                enabled: true,
            },
        ];

        let out = evaluate_alerts(&quotes, &mut rules, 10_000);
        assert_eq!(out.len(), 3);
        assert!(out[2].message.contains("TSLA +3.4% 급등"));
        assert_eq!(rules[0].last_triggered_ts, 10_000);

        // Within 15 min cooldown (899s later) -> blocked
        let out2 = evaluate_alerts(&quotes, &mut rules, 10_899);
        assert!(out2.is_empty());

        // At 15 min cooldown (900s later) -> fires again
        let out3 = evaluate_alerts(&quotes, &mut rules, 10_900);
        assert_eq!(out3.len(), 3);
    }

    #[test]
    fn test_evaluate_alerts_disabled_rule_skipped() {
        let quotes = vec![sample_quote("TSLA", 500.0, 5.0)];
        let mut rules = vec![AlertRule {
            id: "r1".into(),
            symbol: "TSLA".into(),
            name: "테슬라".into(),
            kind: AlertKind::Above,
            threshold: 100.0,
            cooldown_min: 15,
            last_triggered_ts: 0,
            enabled: false,
        }];
        let out = evaluate_alerts(&quotes, &mut rules, 20_000);
        assert!(out.is_empty());
    }
}

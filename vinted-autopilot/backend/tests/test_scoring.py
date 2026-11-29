from app.core import scoring as S

W = {"margin": 25, "demand": 15, "velocity": 12, "competition": 8, "return_risk": 8,
     "availability": 8, "shipping": 6, "supplier": 10, "capital": 8}
P = S.ScoringParams(weights=W)


def base(**over):
    d = dict(margin_pct=0.45, roi=1.0, sold_count=10, active_count=5, category_base_days=20,
             category_return_risk=0.1, condition_known=True, available=True, hours_since_check=1,
             stale_after_hours=24, total_shipping=3, resale_price=30, supplier_reliability=0.9,
             unit_cost=12, max_item_capital=25)
    d.update(over)
    return S.ScoringInputs(**d)


def test_score_in_range():
    s = S.total_score(S.subscores(base(), P), W)
    assert 0 <= s <= 100


def test_better_margin_scores_higher():
    lo = S.total_score(S.subscores(base(margin_pct=0.1, roi=0.2), P), W)
    hi = S.total_score(S.subscores(base(), P), W)
    assert hi > lo


def test_unavailable_zero_availability():
    assert S.subscores(base(available=False), P)["availability"] == 0


def test_capital_subscore_zero_when_over_cap():
    assert S.subscores(base(unit_cost=30), P)["capital"] == 0


def test_competition_penalises_crowded_markets():
    assert S.subscores(base(active_count=80), P)["competition"] < S.subscores(base(active_count=5), P)["competition"]


def test_supplier_reliability_shrinks_small_samples():
    few = S.supplier_reliability(5.0, 2, 0, 0)
    many = S.supplier_reliability(5.0, 500, 0, 0)
    assert 0.5 < few < many <= 1


def test_supplier_failures_hurt():
    assert S.supplier_reliability(4.8, 100, 0, 3) < S.supplier_reliability(4.8, 100, 3, 0)

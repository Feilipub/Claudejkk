from app.core import pricing as P

COST = P.CostInputs(acquisition_price=10, inbound_shipping=3, packaging_cost=0.5, ops_cost_per_unit=0.5)
FREE = P.ChannelFees()
POL = P.PricingPolicy(min_margin_pct=0.25, min_profit_abs=5, min_roi=0.3, return_rate=0.1,
                      return_shipping_cost=6, return_loss_fraction=0.1)


def test_unit_cost_sums_all_costs():
    assert P.unit_cost(COST) == 14.0


def test_breakdown_profit_formula():
    b = P.breakdown(30, 14, FREE, POL)
    # 30 - 0 fees - 0 ship - 14 cost - 0.1*(6 + 3) = 15.1
    assert b.net_profit == 15.1
    assert b.viable


def test_fees_reduce_profit():
    fees = P.ChannelFees(seller_fee_pct=0.1, seller_fee_fixed=0.35)
    assert P.breakdown(30, 14, fees, POL).net_profit == round(15.1 - 3.35, 2)


def test_min_price_is_tight_bound():
    m = P.min_acceptable_price(14, FREE, POL)
    assert P.breakdown(m, 14, FREE, POL).viable
    assert not P.breakdown(round(m - 0.05, 2), 14, FREE, POL).viable


def test_min_price_none_when_fees_eat_everything():
    fees = P.ChannelFees(seller_fee_pct=0.8)
    assert P.min_acceptable_price(14, fees, POL) is None


def test_strategies_from_market_and_ordering():
    r = P.price_product(COST, FREE, POL, [20, 25, 30, 35, 40, 28, 32, 26])
    s = r.strategies
    assert s["aggressive"].price < s["balanced"].price < s["premium"].price
    assert r.recommended_strategy == "balanced"
    assert r.viable


def test_insufficient_margin_blocks():
    r = P.price_product(COST, FREE, POL, [15, 16, 17, 18, 16])
    assert not r.viable
    assert r.recommended_price is None
    assert r.gate_failures


def test_no_comps_uses_fallback_with_low_confidence():
    r = P.price_product(COST, FREE, POL, [])
    assert r.confidence == "low"
    assert r.market_reference["basis"] == "none"


def test_sold_prices_preferred_over_asking():
    ref = P.market_reference([50, 60, 70], sold_prices=[20, 22, 24])
    assert ref["basis"] == "sold" and ref["median"] == 22

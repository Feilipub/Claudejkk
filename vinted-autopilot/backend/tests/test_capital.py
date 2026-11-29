from app.core import capital as C

R = C.CapitalRules(max_item_fraction=0.25, reserve_fraction=0.15, max_open_positions=4)
START = C.CapitalState(cash=100, committed=0, inventory_at_cost=0, open_positions=0)


def test_summary_reserve_and_cap():
    s = C.summary(START, R)
    assert s["reserve"] == 15 and s["available"] == 85 and s["max_item_capital"] == 25


def test_never_whole_capital_on_one_item():
    assert not C.check_purchase(100, START, R).allowed
    assert not C.check_purchase(26, START, R).allowed
    assert C.check_purchase(25, START, R).allowed


def test_commitments_reduce_available():
    st = C.CapitalState(cash=100, committed=75, inventory_at_cost=0, open_positions=3)
    chk = C.check_purchase(20, st, R)
    assert not chk.allowed and any("available" in r for r in chk.reasons)


def test_max_open_positions():
    st = C.CapitalState(cash=100, committed=0, inventory_at_cost=0, open_positions=4)
    assert not C.check_purchase(5, st, R).allowed


def test_already_committed_not_double_counted():
    st = C.CapitalState(cash=100, committed=20, inventory_at_cost=0, open_positions=1)
    assert C.check_purchase(20, st, R, already_committed=True).allowed


def test_reinvestment_plan_split():
    p = C.reinvestment_plan(50, 0.8)
    assert p["reinvest"] == 40 and p["withdrawable"] == 10
    assert C.reinvestment_plan(-10, 0.8)["reinvest"] == 0

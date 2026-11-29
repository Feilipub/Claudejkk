import pytest

from app.core import order_states as O


def test_pipeline_has_all_13_states():
    assert len(O.PIPELINE) == 13


def test_cannot_ship_unowned_without_purchase():
    with pytest.raises(O.TransitionError):
        O.validate_transition("order_received", "shipping", owned=False, tracking_number=None)


def test_owned_can_ship_directly():
    O.validate_transition("order_received", "shipping", owned=True, tracking_number=None)


def test_tracking_required_for_transit():
    with pytest.raises(O.TransitionError):
        O.validate_transition("shipping", "in_transit", owned=True, tracking_number=None)
    O.validate_transition("shipping", "in_transit", owned=True, tracking_number="RR123IT")


def test_terminal_states_are_final():
    for s in ("cancelled", "returned"):
        assert O.TRANSITIONS[s] == set()


def test_no_skipping():
    assert not O.can_transition("order_received", "delivered")

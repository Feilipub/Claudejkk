"""Pipeline / order state machine.

The full operational pipeline has 13 states. The first four are product/listing
stages (derived from products and listings); the rest belong to an Order.
"""
from __future__ import annotations

PIPELINE: list[tuple[str, str, str]] = [
    # key, label (PT), scope
    ("identified", "Produto identificado", "product"),
    ("analyzed", "Produto analisado", "product"),
    ("listing_prepared", "Anúncio preparado", "listing"),
    ("listing_published", "Anúncio publicado", "listing"),
    ("order_received", "Pedido recebido", "order"),
    ("source_purchase_pending", "Compra de origem pendente", "order"),
    ("source_purchase_confirmed", "Compra de origem confirmada", "order"),
    ("shipping", "Envio", "order"),
    ("in_transit", "Rastreamento", "order"),
    ("delivered", "Entregue", "order"),
    ("after_sales", "Pós-venda", "order"),
    ("cancelled", "Cancelado", "order"),
    ("returned", "Devolvido", "order"),
]

LABELS = {k: label for k, label, _ in PIPELINE}
ORDER_STATES = [k for k, _, scope in PIPELINE if scope == "order"]
TERMINAL = {"after_sales", "cancelled", "returned"}

# Allowed order transitions.
TRANSITIONS: dict[str, set[str]] = {
    "order_received": {"source_purchase_pending", "shipping", "cancelled"},
    "source_purchase_pending": {"source_purchase_confirmed", "cancelled"},
    "source_purchase_confirmed": {"shipping", "cancelled"},
    "shipping": {"in_transit", "cancelled"},
    "in_transit": {"delivered", "returned"},
    "delivered": {"after_sales", "returned"},
    "after_sales": {"returned"},
    "cancelled": set(),
    "returned": set(),
}


class TransitionError(ValueError):
    pass


def can_transition(current: str, target: str) -> bool:
    return target in TRANSITIONS.get(current, set())


def validate_transition(current: str, target: str, *, owned: bool, tracking_number: str | None) -> None:
    """Raise TransitionError if the move is not allowed by business rules."""
    if target not in LABELS:
        raise TransitionError(f"unknown state '{target}'")
    if not can_transition(current, target):
        raise TransitionError(f"cannot move from '{current}' to '{target}'")
    if current == "order_received" and target == "shipping" and not owned:
        raise TransitionError("item not owned yet: source purchase required before shipping")
    if target == "in_transit" and not tracking_number:
        raise TransitionError("tracking number required before marking in transit")


def initial_order_state(owned: bool) -> str:
    return "order_received"


def next_suggested(current: str, owned: bool) -> str | None:
    if current == "order_received":
        return "shipping" if owned else "source_purchase_pending"
    order = ["source_purchase_pending", "source_purchase_confirmed", "shipping", "in_transit", "delivered", "after_sales"]
    if current in order and order.index(current) < len(order) - 1:
        return order[order.index(current) + 1]
    return None

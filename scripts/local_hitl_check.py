"""End-to-end HITL write check: create order -> interrupt -> approve -> ERP write.

Verifies that the approval gate stops before writing and that approving writes
exactly one order. Requires backend (8000), MCP (9000) and ERP (8081, Spring Boot + MySQL).

Usage: .venv\\Scripts\\python.exe scripts\\local_hitl_check.py
"""
from __future__ import annotations

import json
import sys
import uuid

import httpx

API = "http://127.0.0.1:8000"
ERP = "http://127.0.0.1:8081"


def stream_events(url: str, body: dict, timeout: float = 300.0) -> dict[str, list]:
    events: dict[str, list] = {}
    with httpx.stream("POST", url, json=body, timeout=httpx.Timeout(timeout)) as response:
        response.raise_for_status()
        for line in response.iter_lines():
            if line.startswith("event: "):
                current = line[7:].strip()
                events.setdefault(current, [])
            elif line.startswith("data: ") and current:
                events[current].append(json.loads(line[6:]))
    return events


def order_count() -> int:
    payload = httpx.get(f"{ERP}/api/orders/page", params={"current": 1, "size": 200}, timeout=10).json()
    data = payload.get("data") or {}
    return len(data.get("records") or [])


def main() -> int:
    thread_id = f"hitl-{uuid.uuid4().hex[:8]}"
    order_number = f"PO-LOCAL-{uuid.uuid4().hex[:8]}"
    before = order_count()
    print(f"thread={thread_id} order={order_number} orders_before={before}")

    events = stream_events(
        f"{API}/api/chat/stream",
        {
            "message": f"给供应商下一个采购单，订单号 {order_number}：零件ID 1，数量2，单价17，备注本地审批验证。",
            "user_id": "local-test",
            "thread_id": thread_id,
        },
    )
    interrupts = events.get("interrupt") or []
    print(f"events={ {k: len(v) for k, v in events.items()} }")
    if not interrupts:
        print("FAIL: no interrupt; the write was not gated", file=sys.stderr)
        return 1
    card = interrupts[0]
    print("interrupt_card=" + json.dumps(card, ensure_ascii=False)[:1200])
    approval_id = card.get("approval_id")
    print(f"interrupt: tool={card.get('tool_name')} approval_id={approval_id} risk={card.get('risk_label')}")
    if order_count() != before:
        print("FAIL: ERP was written before approval", file=sys.stderr)
        return 1
    if not approval_id:
        print("FAIL: interrupt missing approval_id", file=sys.stderr)
        return 1

    resume = {"approval_id": approval_id, "approval_ids": [approval_id], "decisions": [{"type": "approve"}]}
    resumed = stream_events(f"{API}/api/chat/{thread_id}/resume", {"resume_data": resume})
    done = (resumed.get("done") or [{}])[-1]
    print(f"resume_events={ {k: len(v) for k, v in resumed.items()} } done={done}")
    for extra in resumed.get("interrupt") or []:
        print("resume_interrupt=" + json.dumps(extra, ensure_ascii=False)[:1500])
    for err in resumed.get("error") or []:
        print(f"resume_error={err}")
    after = order_count()
    print(f"orders_after={after}")
    if after != before + 1:
        print(f"FAIL: expected exactly one new order, got {after - before}", file=sys.stderr)
        return 1
    print("HITL OK: write gated before approval, exactly one order created after approval")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

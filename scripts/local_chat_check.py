"""Local end-to-end chat verifier for the ERP agent backend (SSE).

Usage: .venv\\Scripts\\python.exe scripts\\local_chat_check.py "查询缺货零件"
"""
import json
import os
import sys
import time
import uuid

import httpx

BASE = os.getenv("API_BASE", "http://127.0.0.1:8000").rstrip("/")
URL = f"{BASE}/api/chat/stream"


def main() -> int:
    message = sys.argv[1] if len(sys.argv) > 1 else "你好"
    thread_id = f"verify-{uuid.uuid4().hex[:8]}"
    body = {"message": message, "user_id": "local-test", "thread_id": thread_id}
    events: dict[str, int] = {}
    text_parts: list[str] = []
    started = time.perf_counter()
    print(f"thread_id={thread_id} message={message!r}")
    with httpx.stream("POST", URL, json=body, timeout=httpx.Timeout(300.0)) as response:
        response.raise_for_status()
        for line in response.iter_lines():
            if not line:
                continue
            if line.startswith("event: "):
                name = line[7:].strip()
                events[name] = events.get(name, 0) + 1
            elif line.startswith("data: "):
                payload = json.loads(line[6:])
                if "content" in payload:
                    text_parts.append(payload["content"])
                elif "token" in payload:
                    text_parts.append(payload["token"])
    elapsed = time.perf_counter() - started
    print(f"elapsed={elapsed:.1f}s events={events}")
    reply = "".join(text_parts)
    print(f"reply_chars={len(reply)}")
    print("reply_preview=" + reply[:600].replace("\n", " "))
    return 0 if events.get("done") else 1


if __name__ == "__main__":
    raise SystemExit(main())

from __future__ import annotations

import threading
import time
from collections.abc import Callable, Sequence
from typing import Any

import httpx

_POOL_LOCK = threading.Lock()
_CLIENT_POOL: dict[tuple[float, bool, tuple[tuple[str, str], ...]], httpx.Client] = {}
_DEFAULT_LIMITS = httpx.Limits(max_connections=32, max_keepalive_connections=16)


def get_pooled_client(
    timeout: float,
    *,
    headers: dict[str, str] | None = None,
    follow_redirects: bool = False,
) -> httpx.Client:
    """Return a thread-safe shared httpx.Client configured for connection pooling."""
    frozen_headers = tuple(sorted((headers or {}).items()))
    key = (float(timeout), bool(follow_redirects), frozen_headers)
    with _POOL_LOCK:
        client = _CLIENT_POOL.get(key)
        if client is None or client.is_closed:
            client = httpx.Client(
                timeout=timeout,
                headers=headers,
                follow_redirects=follow_redirects,
                limits=_DEFAULT_LIMITS,
            )
            _CLIENT_POOL[key] = client
        return client


def close_all_clients() -> None:
    """Close and clear all pooled httpx.Client instances."""
    with _POOL_LOCK:
        clients = list(_CLIENT_POOL.values())
        _CLIENT_POOL.clear()
    for client in clients:
        try:
            client.close()
        except Exception:
            pass


def get_with_retries(
    client: httpx.Client,
    url: str,
    *,
    params: dict[str, Any] | None = None,
    headers: dict[str, str] | None = None,
    user_agents: Sequence[str] | None = None,
    retries: int = 2,
    backoff_base: float = 0.5,
    sleep_fn: Callable[[float], None] = time.sleep,
) -> httpx.Response:
    """Execute GET with bounded linear backoff retries on 429, 5xx, and transport errors."""
    last_exc: Exception | None = None
    attempts = max(0, retries)
    for attempt in range(attempts + 1):
        req_headers = dict(headers) if headers else None
        if user_agents:
            req_headers = req_headers or {}
            req_headers["User-Agent"] = user_agents[attempt % len(user_agents)]
        try:
            kwargs: dict[str, Any] = {}
            if params is not None:
                kwargs["params"] = params
            if req_headers is not None:
                kwargs["headers"] = req_headers
            resp = client.get(url, **kwargs)
            if (resp.status_code == 429 or resp.status_code >= 500) and attempt < attempts:
                sleep_fn(backoff_base * (attempt + 1))
                continue
            return resp
        except (httpx.TimeoutException, httpx.RequestError) as exc:
            last_exc = exc
            if attempt >= attempts:
                raise
            sleep_fn(backoff_base * (attempt + 1))
    if last_exc:
        raise last_exc
    raise RuntimeError("Unexpected retry exit")

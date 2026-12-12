from __future__ import annotations

import asyncio

from app.core.request_limits import RequestBodyLimitMiddleware


def test_streamed_body_without_content_length_is_limited():
    async def exercise():
        chunks = [
            {"type": "http.request", "body": b"ab", "more_body": True},
            {"type": "http.request", "body": b"cd", "more_body": False},
        ]
        sent = []
        called = False

        async def receive():
            return chunks.pop(0)

        async def send(message):
            sent.append(message)

        async def downstream(scope, receive, send):
            nonlocal called
            called = True

        middleware = RequestBodyLimitMiddleware(downstream, max_bytes=3, max_concurrent=1)
        scope = {"type": "http", "method": "POST", "path": "/api/v1/predict", "headers": []}
        await middleware(scope, receive, send)
        return sent, called

    sent, called = asyncio.run(exercise())
    assert called is False
    assert sent[0]["status"] == 413
    assert sent[1]["body"] == b'{"detail":{"code":"REQUEST_TOO_LARGE","message":"Request body exceeds the configured limit."}}'

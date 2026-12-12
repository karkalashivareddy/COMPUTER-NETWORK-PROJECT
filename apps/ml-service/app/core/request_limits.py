from __future__ import annotations

import asyncio
from starlette.responses import JSONResponse
from starlette.types import ASGIApp, Message, Receive, Scope, Send


_PREDICTION_PATHS = {"/api/v1/predict", "/api/v1/anomaly", "/api/v1/explain"}


class RequestBodyLimitMiddleware:
    """Bound buffered inference bodies and concurrent inference requests."""

    def __init__(self, app: ASGIApp, *, max_bytes: int, max_concurrent: int):
        self.app = app
        self.max_bytes = max(1, max_bytes)
        self._slots = asyncio.Semaphore(max(1, max_concurrent))

    async def _too_large(self, scope: Scope, receive: Receive, send: Send) -> None:
        response = JSONResponse(
            status_code=413,
            content={"detail": {"code": "REQUEST_TOO_LARGE", "message": "Request body exceeds the configured limit."}},
        )
        await response(scope, receive, send)

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http" or scope.get("method") != "POST" or scope.get("path") not in _PREDICTION_PATHS:
            await self.app(scope, receive, send)
            return

        headers = {key.lower(): value for key, value in scope.get("headers", [])}
        content_length = headers.get(b"content-length")
        if content_length is not None:
            try:
                if int(content_length) > self.max_bytes:
                    await self._too_large(scope, receive, send)
                    return
            except ValueError:
                # A malformed/missing length remains subject to streamed-byte enforcement.
                pass

        async with self._slots:
            chunks: list[bytes] = []
            body_size = 0
            while True:
                message = await receive()
                if message["type"] == "http.disconnect":
                    return
                if message["type"] != "http.request":
                    continue
                chunk = message.get("body", b"")
                body_size += len(chunk)
                if body_size > self.max_bytes:
                    await self._too_large(scope, receive, send)
                    return
                chunks.append(chunk)
                if not message.get("more_body", False):
                    break

            body = b"".join(chunks)
            delivered = False

            async def replay_body() -> Message:
                nonlocal delivered
                if not delivered:
                    delivered = True
                    return {"type": "http.request", "body": body, "more_body": False}
                return await receive()

            await self.app(scope, replay_body, send)

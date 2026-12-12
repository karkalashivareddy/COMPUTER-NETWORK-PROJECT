from __future__ import annotations

from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.api.routes import router
from app.core.config import settings
from app.core.request_limits import RequestBodyLimitMiddleware
from app.services.model_store import model_store


@asynccontextmanager
async def lifespan(_app: FastAPI) -> AsyncIterator[None]:
    try:
        model_store.load()
    except Exception:
        # Service can start for /health while /ready reports a sanitized failure.
        model_store.load_error = "Model artifacts are missing, corrupt, or incompatible."
    yield


def create_app() -> FastAPI:
    app = FastAPI(title="NetSentinel ML Service", version="0.1.0", lifespan=lifespan)
    app.include_router(router, prefix=settings.api_prefix)
    app.add_middleware(
        RequestBodyLimitMiddleware,
        max_bytes=settings.max_request_bytes,
        max_concurrent=settings.max_concurrent_requests,
    )

    @app.exception_handler(RequestValidationError)
    async def validation_error_handler(_request: Request, _exc: RequestValidationError) -> JSONResponse:
        # Default Pydantic error responses may echo raw request values. Return a stable,
        # non-reflective response for malformed or out-of-bounds input.
        return JSONResponse(
            status_code=422,
            content={"detail": {"code": "INVALID_REQUEST", "message": "Request validation failed."}},
        )

    return app


app = create_app()

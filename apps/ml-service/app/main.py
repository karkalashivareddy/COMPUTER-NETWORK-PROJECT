from __future__ import annotations

from fastapi import FastAPI

from app.api.routes import router
from app.core.config import settings
from app.services.model_store import model_store


def create_app() -> FastAPI:
    app = FastAPI(title="NetSentinel ML Service", version="0.1.0")
    app.include_router(router, prefix=settings.api_prefix)

    @app.on_event("startup")
    def _load() -> None:
        try:
            model_store.load()
        except Exception as exc:
            # Service can start for /health but /ready will report not ready.
            model_store.load_error = str(exc)

    return app


app = create_app()

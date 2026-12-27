import hmac
import logging

from contextlib import asynccontextmanager
from threading import BoundedSemaphore
from typing import Callable

from fastapi import FastAPI, Header, HTTPException, Request

from app.analyzer import (
    OpenAIAnalyzer,
    project_analysis,
    rule_based_analysis,
    validate_analysis
)

from app.config import Settings

from app.schemas import (
    Analysis,
    InvestigationContext,
    InvestigationResponse
)


logger = logging.getLogger(__name__)


def create_app(
    settings: Settings | None = None,
    provider: Callable[
        [InvestigationContext], Analysis
    ] | None = None
) -> FastAPI:

    settings = settings or Settings()

    expected_token = (
        settings.internal_token.get_secret_value()
    )

    if len(expected_token) < 24:

        raise ValueError(
            "Internal token must contain at least 24 characters"
        )

    if settings.mode == "openai" and provider is None:
        provider = OpenAIAnalyzer(settings)

    limiter = BoundedSemaphore(
        settings.max_concurrent_requests
    )

    @asynccontextmanager
    async def lifespan(app: FastAPI):

        yield

        if isinstance(provider, OpenAIAnalyzer):
            provider.close()

    app = FastAPI(
        title="OpsPilot Investigation Service",
        version="1.0.0",
        docs_url=None,
        redoc_url=None,
        openapi_url=None,
        lifespan=lifespan
    )

    @app.get("/health")
    def health():

        return {
            "status": "UP",
            "configuredMode": settings.mode
        }

    @app.post(
        "/internal/v1/investigate",
        response_model=InvestigationResponse
    )
    def investigate(
        context: InvestigationContext,
        request: Request,

        x_internal_token: str | None = Header(
            default=None
        )
    ):

        if not hmac.compare_digest(
            (x_internal_token or "").encode(),
            expected_token.encode()
        ):

            raise HTTPException(
                status_code=401,
                detail="Unauthorized internal request"
            )

        mode = "RULE_BASED"
        warning = None

        selected = request.headers.get("X-AI-Provider")
        if selected == "RULES" or (selected is None and settings.mode == "rules"):

            analysis = rule_based_analysis(context)

        elif not limiter.acquire(blocking=False):

            mode = "RULE_BASED_FALLBACK"

            warning = "AI provider is busy"

            analysis = rule_based_analysis(context)

        else:

            try:

                if selected is None:
                    analysis = provider(context)
                else:
                    authorization = request.headers.get("Authorization", "")
                    if authorization and not authorization.startswith("Bearer "):
                        raise ValueError("Invalid credential format")
                    key = authorization.removeprefix("Bearer ") if authorization else None
                    analysis = project_analysis(
                        settings, context, selected,
                        request.headers.get("X-AI-Model", ""), key
                    )
                    if key and key in analysis.model_dump_json():
                        raise ValueError("Invalid provider output")

                validate_analysis(context, analysis)

                mode = "LLM"

            except Exception as exception:

                logger.warning(
                    "AI investigation failed: %s",
                    type(exception).__name__
                )

                mode = "RULE_BASED_FALLBACK"

                warning = (
                    "AI provider unavailable or invalid response"
                )

                analysis = rule_based_analysis(context)

            finally:

                limiter.release()

        validate_analysis(context, analysis)

        return InvestigationResponse(
            incidentId=context.incidentId,
            mode=mode,
            analysis=analysis,
            warning=warning
        )

    return app
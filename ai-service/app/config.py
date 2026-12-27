from typing import Literal

from pydantic import Field, SecretStr
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):

    model_config = SettingsConfigDict(
        env_prefix="OPSPILOT_AI_",
        extra="ignore"
    )

    internal_token: SecretStr

    mode: Literal["rules", "openai"] = "rules"

    allow_openai: bool = False
    ollama_url: str = ""
    ollama_models: str = ""

    model: str = "gpt-5.4-mini"

    timeout_seconds: float = Field(
        default=20,
        gt=0,
        le=30
    )

    max_concurrent_requests: int = Field(
        default=2,
        ge=1,
        le=8
    )
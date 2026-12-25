from typing import Literal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field, model_validator


class StrictModel(BaseModel):

    model_config = ConfigDict(extra="forbid")


class Evidence(StrictModel):

    id: str = Field(pattern=r"^E[1-9][0-9]*$")

    kind: Literal[
        "INCIDENT",
        "HEALTH",
        "IMPACT",
        "UPSTREAM",
        "HISTORY"
    ]

    text: str = Field(min_length=1, max_length=1000)


class InvestigationContext(StrictModel):

    incidentId: UUID

    evidence: list[Evidence] = Field(
        min_length=1,
        max_length=16
    )

    @model_validator(mode="after")
    def validate_evidence(self):

        ids = [item.id for item in self.evidence]

        if len(ids) != len(set(ids)):
            raise ValueError("Duplicate evidence identifiers")

        if not any(
            item.kind == "INCIDENT"
            for item in self.evidence
        ):
            raise ValueError("Incident evidence is required")

        return self


class Claim(StrictModel):

    text: str

    evidenceIds: list[str]


class Hypothesis(StrictModel):

    text: str

    confidence: Literal["LOW", "MEDIUM"]

    evidenceIds: list[str]


class Analysis(StrictModel):

    summary: Claim

    hypotheses: list[Hypothesis]

    nextSteps: list[Claim]

    limitations: list[str]


class InvestigationResponse(StrictModel):

    incidentId: UUID

    mode: Literal[
        "RULE_BASED",
        "LLM",
        "RULE_BASED_FALLBACK"
    ]

    analysis: Analysis

    warning: str | None
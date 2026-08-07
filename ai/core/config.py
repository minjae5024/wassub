import os
from dataclasses import dataclass

from dotenv import load_dotenv

load_dotenv()


@dataclass(frozen=True)
class Settings:
    gms_base_url: str = os.getenv("GMS_BASE_URL", "https://gms.ssafy.io/gmsapi/")
    gms_api_key: str = os.getenv("GMS_API_KEY", "")
    gms_model: str = os.getenv("GMS_MODEL", "gpt-4.1-nano")

    backend_base_url: str = os.getenv("BACKEND_BASE_URL", "http://localhost:8080")
    # ai → backend PATCH 콜백에 실어보내는 키.
    internal_ai_api_key: str = os.getenv("INTERNAL_AI_API_KEY", "")
    # backend → ai POST /api/v1/notices/analyze 호출을 검증하는 키.
    internal_api_key: str = os.getenv("INTERNAL_API_KEY", "")


settings = Settings()

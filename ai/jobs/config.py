"""job 처리 전용 설정.

core/config.py는 공지 분석 자산이므로 건드리지 않는다 (docs/review/README.md §2).
접속 정보는 Spring과 같은 관례(POSTGRES_*)로 쪼개 받고, 스키마 이름만
AI_DB_SCHEMA로 새로 받는다.
"""
import os
from dataclasses import dataclass

from dotenv import load_dotenv

load_dotenv()


@dataclass(frozen=True)
class JobSettings:
    postgres_host: str = os.getenv("POSTGRES_HOST", "localhost")
    postgres_port: str = os.getenv("POSTGRES_PORT", "5432")
    postgres_db: str = os.getenv("POSTGRES_DB", "ssafydb")
    postgres_user: str = os.getenv("POSTGRES_USER", "ssafy")
    postgres_password: str = os.getenv("POSTGRES_PASSWORD", "")
    db_schema: str = os.getenv("AI_DB_SCHEMA", "ssagy_ai_dev")

    # worker → Spring 호출(credential/callback) 대상. Spring == backend 서비스이므로
    # 기존 변수를 재사용한다. 개발 시 fake_spring을 쓰려면 이 값을 :9000으로 띄운다.
    spring_base_url: str = os.getenv("BACKEND_BASE_URL", "http://localhost:8080")
    # FastAPI → Spring 요청에 싣는 X-Internal-Api-Key 값.
    internal_ai_api_key: str = os.getenv("INTERNAL_AI_API_KEY", "")

    @property
    def conninfo(self) -> str:
        # search_path를 접속 옵션으로 고정해 이후 SQL(schema.sql, store.py)이
        # 스키마 이름을 몰라도 되게 한다. 스키마는 AI_DB_SCHEMA 하나로 정해진다.
        return (
            f"host={self.postgres_host} port={self.postgres_port} "
            f"dbname={self.postgres_db} user={self.postgres_user} "
            f"password={self.postgres_password} "
            f"options='-csearch_path={self.db_schema}'"
        )


job_settings = JobSettings()

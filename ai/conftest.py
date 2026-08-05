"""pytest 환경 설정.

Windows에서 psycopg(비동기)는 SelectorEventLoop만 지원하지만, pytest-asyncio는
기본적으로 ProactorEventLoop를 쓴다. 이 패치가 없으면 DB 테스트가 전부
PoolTimeout으로 실패한다 (sitecustomize.py는 uvicorn 전용이라 pytest엔 안 먹힘).
"""
import asyncio
import sys

if sys.platform == "win32":
    asyncio.set_event_loop_policy(asyncio.WindowsSelectorEventLoopPolicy())

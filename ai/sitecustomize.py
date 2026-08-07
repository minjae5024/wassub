"""Windows 개발 환경에서 uvicorn이 자동으로 SelectorEventLoop를 사용하도록 패치."""
import asyncio
import sys

if sys.platform == "win32":
    try:
        import uvicorn.loops.asyncio
        uvicorn.loops.asyncio.asyncio_loop_factory = lambda use_subprocess=False: asyncio.SelectorEventLoop
    except ImportError:
        pass

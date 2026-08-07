import os
import openai
from openai import AsyncOpenAI
from tenacity import retry, retry_if_exception_type, retry_if_not_exception_type, stop_after_attempt

from pr_agent.config_loader import get_settings
from pr_agent.log import get_logger

try:
    from langsmith.wrappers import wrap_openai
except ImportError:
    wrap_openai = None

OPENAI_RETRIES = 3
DEFAULT_OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"


class OpenAIHandler:
    """MR 리뷰 / Jenkins 분석용 OpenAI 호환 AsyncOpenAI 핸들러 (OpenRouter 경유)."""

    def __init__(self):
        settings = get_settings()
        # SSAGY: LLM 자격증명이 경로별로 갈린다.
        #   - MR 리뷰 / Jenkins 분석(이 핸들러): OPENROUTER_API_KEY
        #   - 공지 분석(core/gms_client.py): GMS_API_KEY
        # 공지는 전달량이 작아 GMS에 남기고, 요청 크기가 큰 두 경로만 OpenRouter로 옮겼다.
        # 두 경로가 서로 다른 게이트웨이를 쓰므로 키를 한 변수로 합치면 안 된다.
        self.api_key = os.environ.get("OPENROUTER_API_KEY", "") or settings.get("OPENAI.KEY", None)
        # env를 toml보다 먼저 본다. toml [openai] api_base는 env가 없을 때의 기본값이다.
        # (반대 순서면 toml 값이 항상 이겨서 env가 죽은 설정이 된다)
        self.api_base = os.environ.get("OPENROUTER_BASE_URL", "") or settings.get("OPENAI.API_BASE", None) or DEFAULT_OPENROUTER_BASE_URL

        if not self.api_key:
            get_logger().warning("OPENROUTER_API_KEY가 설정되지 않았습니다.")

        raw_client = AsyncOpenAI(
            api_key=self.api_key,
            base_url=self.api_base,
        )

        if wrap_openai is not None:
            self.client = wrap_openai(raw_client)
        else:
            self.client = raw_client

    @retry(
        retry=retry_if_exception_type(openai.APIError) & retry_if_not_exception_type((openai.RateLimitError, openai.BadRequestError)),
        stop=stop_after_attempt(OPENAI_RETRIES),
    )
    async def chat_completion(self, model: str, system: str, user: str, temperature: float = 1.0, img_path: str = None):
        """OpenRouter(OpenAI 호환) API를 호출하여 비동기 모델 추론을 수행한다."""
        try:
            if img_path:
                get_logger().warning(f"이미지 입력은 지원되지 않습니다: {img_path}")

            messages = [
                {"role": "system", "content": system},
                {"role": "user", "content": user}
            ]

            # gpt-5-nano/mini 및 추론(reasoning) 모델은 temperature 커스텀 파라미터를 지원하지 않으므로 (1.0 고정)
            # gpt-5/o1/o3 계열 모델이거나 temperature가 1.0일 때는 temperature 파라미터를 아예 보내지 않는다.
            kwargs = {
                "model": model,
                "messages": messages,
            }
            is_reasoning_model = any(tag in model.lower() for tag in ["gpt-5", "o1", "o3"])
            if temperature is not None and temperature != 1.0 and not is_reasoning_model:
                kwargs["temperature"] = temperature

            get_logger().info(f"LLM 호출 시작 (Model: {model}, BaseURL: {self.api_base})")
            get_logger().info(f"LLM kwargs: model={kwargs.get('model')}, keys={list(kwargs.keys())}, system_len={len(system)}, user_len={len(user)}")

            chat_completion = await self.client.chat.completions.create(**kwargs)

            resp = chat_completion.choices[0].message.content
            finish_reason = chat_completion.choices[0].finish_reason
            usage = chat_completion.usage

            get_logger().info(
                "LLM 응답 수신 성공",
                finish_reason=finish_reason,
                model=model,
                usage=usage
            )

            return resp, finish_reason
        except openai.RateLimitError as e:
            get_logger().error(f"LLM API 호출 비율 제한(RateLimit) 에러: {e}")
            raise
        except openai.APIError as e:
            get_logger().warning(f"LLM API 호출 에러 상세: status={getattr(e, 'status_code', None)}, body={getattr(e, 'body', None)}")
            raise
        except Exception as e:
            get_logger().warning(f"LLM API 알 수 없는 에러: {e}")
            raise openai.APIError(f"LLM 호출 실패: {e}") from e

    async def chat(self, system_prompt: str, user_prompt: str, model: str = None):
        """Jenkins 분석 등 pr_agent 파이프라인 밖에서 쓰는 단발 호출.

        model을 안 넘기면 config.model(ssafy_settings.toml)을 쓴다. 모델명을 여기 하드코딩하면
        toml만 바꿨을 때 이 경로만 옛 모델로 남아 조용히 갈라진다.
        """
        return await self.chat_completion(
            model=model or get_settings().config.model,
            system=system_prompt,
            user=user_prompt,
        )



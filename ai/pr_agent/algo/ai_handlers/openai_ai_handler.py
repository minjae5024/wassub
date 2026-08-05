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
DEFAULT_GMS_BASE_URL = "https://gms.ssafy.io/gmsapi/api.openai.com/v1"


class OpenAIHandler:
    """SSAFY GMS API 및 OpenAI API 호환 AsyncOpenAI 전용 AI 핸들러."""

    def __init__(self):
        settings = get_settings()
        # SSAGY: LLM 자격증명은 GMS_API_KEY 하나로 통일한다.
        # notice 경로(core/gms_client.py)와 같은 키를 쓰므로 .env에 값이 하나만 있으면 된다.
        self.api_key = settings.get("OPENAI.KEY", None) or os.environ.get("GMS_API_KEY", "")
        self.api_base = settings.get("OPENAI.API_BASE", None) or os.environ.get("GMS_BASE_URL_OPENAI", DEFAULT_GMS_BASE_URL)

        if not self.api_key:
            get_logger().warning("GMS_API_KEY가 설정되지 않았습니다.")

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
        """SSAFY GMS / OpenAI API를 호출하여 비동기 모델 추론을 수행한다."""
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

            get_logger().info(f"SSAFY GMS LLM 호출 시작 (Model: {model}, BaseURL: {self.api_base})")
            get_logger().info(f"SSAFY GMS kwargs: model={kwargs.get('model')}, keys={list(kwargs.keys())}, system_len={len(system)}, user_len={len(user)}")

            chat_completion = await self.client.chat.completions.create(**kwargs)

            resp = chat_completion.choices[0].message.content
            finish_reason = chat_completion.choices[0].finish_reason
            usage = chat_completion.usage

            get_logger().info(
                "SSAFY GMS LLM 응답 수신 성공",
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

    async def chat(self, system_prompt: str, user_prompt: str, model: str = "gpt-5.4-mini"):
        return await self.chat_completion(model=model, system=system_prompt, user=user_prompt)



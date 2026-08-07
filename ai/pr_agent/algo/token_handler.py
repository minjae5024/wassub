"""
토큰 카운트 모듈. diff가 LLM 토큰 한도에 들어가는지 잰다.

왜 필요한가 (docs/analysis/02):
  LLM은 입력 토큰 수에 한도(max_model_tokens)가 있다. diff가 너무 크면
  한도를 초과해 호출이 실패한다. 그래서 diff를 LLM에 보내기 전에 토큰 수를
  미리 계산해, 한도를 넘으면 압축/스킵하는 게 pr_processing.py의 역할이다.
  이 모듈은 그 토큰 수를 재는 도구(tiktoken 기반)를 제공한다.

  tiktoken: OpenAI 모델의 토큰 수를 빠르게 세는 라이브러리.
  모델별로 전용 인코더(gpt용, o200k_base 등)를 고른다.
"""
from threading import Lock
from math import ceil
import re

from jinja2 import Environment, StrictUndefined
from tiktoken import encoding_for_model, get_encoding

from pr_agent.config_loader import get_settings
from pr_agent.log import get_logger


class ModelTypeValidator:
    """현재 모델이 어느 제공자(OpenAI/Anthropic)인지 판별하는 헬퍼."""

    @staticmethod
    def is_openai_model(model_name: str) -> bool:
        return 'gpt' in model_name or re.match(r"^o[1-9](-mini|-preview)?$", model_name)

    @staticmethod
    def is_anthropic_model(model_name: str) -> bool:
        return 'claude' in model_name


class TokenEncoder:
    """tiktoken 인코더를 싱글톤 + 스레드 안전하게 캐싱한다.

    인코더 생성은 비싸므로 모델이 바뀌지 않으면 인스턴스를 재사용한다.
    동시에 여러 워커가 만들려 해도 Lock으로 한 번만 생성되도록 보호(더블체크드 락).
    """

    _encoder_instance = None
    _model = None
    _lock = Lock()  # Create a lock object

    @classmethod
    def get_token_encoder(cls):
        model = get_settings().config.model
        if cls._encoder_instance is None or model != cls._model:  # 락 없이 빠르게 검사
            with cls._lock:  # 스레드 안전을 위해 락 획득
                if cls._encoder_instance is None or model != cls._model:
                    cls._model = model
                    try:
                        # gpt 계열은 전용 인코더, 그 외는 o200k_base(최신 토크나이저) 사용.
                        cls._encoder_instance = encoding_for_model(cls._model) if "gpt" in cls._model else get_encoding(
                            "o200k_base")
                    except:
                        cls._encoder_instance = get_encoding("o200k_base")
        return cls._encoder_instance


class TokenHandler:
    """diff/프롬프트의 토큰 수를 계산하는 핸들러.

    핵심 속성:
    - encoder: tiktoken 인코더 (토큰 수를 셈).
    - prompt_tokens: 시스템/유저 프롬프트가 이미 차지하는 토큰 수.
      diff 토큰 예산을 계산할 때 기준점이 된다.
      (프롬프트 자체가 쓰는 토큰을 빼고 남는 만큼 diff를 넣을 수 있으므로)
    """

    # Constants
    CLAUDE_MODEL = "claude-3-7-sonnet-20250219"
    CLAUDE_MAX_CONTENT_SIZE = 9_000_000 # Claude 토큰 카운트 API의 최대 콘텐츠 크기(9MB).

    def __init__(self, pr=None, vars: dict = {}, system="", user=""):
        """
        TokenHandler 초기화.

        pr이 주어지면 system/user 프롬프트(Jinja 렌더링)의 토큰 수를 미리 계산해
        prompt_tokens에 저장한다. 이 값은 diff 예산 산정의 기준이 된다.
        """
        self.encoder = TokenEncoder.get_token_encoder()

        if pr is not None:
            self.prompt_tokens = self._get_system_user_tokens(pr, self.encoder, vars, system, user)

    def _get_system_user_tokens(self, pr, encoder, vars: dict, system, user):
        """
        Calculates the number of tokens in the system and user strings.

        Args:
        - pr: The pull request object.
        - encoder: An object of the encoding_for_model class from the tiktoken module.
        - vars: A dictionary of variables.
        - system: The system string.
        - user: The user string.

        Returns:
        The sum of the number of tokens in the system and user strings.
        """
        try:
            environment = Environment(undefined=StrictUndefined)
            system_prompt = environment.from_string(system).render(vars)
            user_prompt = environment.from_string(user).render(vars)
            system_prompt_tokens = len(encoder.encode(system_prompt))
            user_prompt_tokens = len(encoder.encode(user_prompt))
            return system_prompt_tokens + user_prompt_tokens
        except Exception as e:
            get_logger().error(f"Error in _get_system_user_tokens: {e}")
            return 0

    def _calc_claude_tokens(self, patch: str) -> int:
        try:
            import anthropic
            from pr_agent.algo import MAX_TOKENS
            
            client = anthropic.Anthropic(api_key=get_settings(use_context=False).get('anthropic.key'))
            max_tokens = MAX_TOKENS[get_settings().config.model]

            if len(patch.encode('utf-8')) > self.CLAUDE_MAX_CONTENT_SIZE:
                get_logger().warning(
                    "Content too large for Anthropic token counting API, falling back to local tokenizer"
                )
                return max_tokens

            response = client.messages.count_tokens(
                model=self.CLAUDE_MODEL,
                system="system",
                messages=[{
                    "role": "user",
                    "content": patch
                }],
            )
            return response.input_tokens

        except Exception as e:
            get_logger().error(f"Error in Anthropic token counting: {e}")
            return max_tokens

    def _apply_estimation_factor(self, model_name: str, default_estimate: int) -> int:
        factor = 1 + get_settings().get('config.model_token_count_estimate_factor', 0)
        get_logger().warning(f"{model_name}'s token count cannot be accurately estimated. Using factor of {factor}")
        
        return ceil(factor * default_estimate)

    def _get_token_count_by_model_type(self, patch: str, default_estimate: int) -> int:
        """
        Get token count based on model type.

        Args:
            patch: The text to count tokens for.
            default_estimate: The default token count estimate.

        Returns:
            int: The calculated token count.
        """
        model_name = get_settings().config.model.lower()
        
        if ModelTypeValidator.is_openai_model(model_name) and get_settings(use_context=False).get('openai.key'):
            return default_estimate

        if ModelTypeValidator.is_anthropic_model(model_name) and get_settings(use_context=False).get('anthropic.key'):
            return self._calc_claude_tokens(patch)
        
        return self._apply_estimation_factor(model_name, default_estimate)
    
    def count_tokens(self, patch: str, force_accurate: bool = False) -> int:
        """문자열의 토큰 수를 센다.

        기본(tiktoken 추정치)은 빠르다. force_accurate=True면 모델 종류에 따라
        더 정확한 방법(OpenAI는 추정치 그대로, Claude는 Anthropic 카운트 API)을 쓴다.
        diff 예산 판단에는 보통 빠른 추정치로 충분하다.
        """
        encoder_estimate = len(self.encoder.encode(patch, disallowed_special=()))

        # 추정치로 충분한 경우(예: 한도가 훨씬 여유로울 때) 바로 반환.
        if not force_accurate:
            return encoder_estimate

        return self._get_token_count_by_model_type(patch, encoder_estimate)

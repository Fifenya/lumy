from typing import List, Dict, Optional

from openai import OpenAI

from .base import LLMClient


class OpenAIClient(LLMClient):
    """Клиент для OpenAI. Поддерживает base_url, поэтому его же можно переиспользовать
    для любого OpenAI-совместимого API (см. DeepSeekClient)."""

    def __init__(self, api_key: str, model: str = "gpt-4o", base_url: Optional[str] = None,
                 provider_name: str = "openai"):
        self.client = OpenAI(api_key=api_key, base_url=base_url)
        self.model = model
        self._provider = provider_name

    def chat(self, messages: List[Dict[str, str]], temperature: float = 0.7, **kwargs) -> str:
        response = self.client.chat.completions.create(
            model=self.model,
            messages=messages,
            temperature=temperature,
            max_tokens=kwargs.get("max_tokens", 4096),
        )
        return response.choices[0].message.content

    def get_model_name(self) -> str:
        return self.model

    def get_provider_name(self) -> str:
        return self._provider

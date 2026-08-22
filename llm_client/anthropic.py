from typing import List, Dict

from anthropic import Anthropic

from .base import LLMClient


class AnthropicClient(LLMClient):
    def __init__(self, api_key: str, model: str = "claude-sonnet-5"):
        self.client = Anthropic(api_key=api_key)
        self.model = model
        self._provider = "anthropic"

    def chat(self, messages: List[Dict[str, str]], temperature: float = 0.7, **kwargs) -> str:
        system_message = ""
        user_messages = []

        for msg in messages:
            if msg["role"] == "system":
                system_message = msg["content"]
            else:
                user_messages.append(msg)

        response = self.client.messages.create(
            model=self.model,
            system=system_message,
            messages=user_messages,
            temperature=temperature,
            max_tokens=kwargs.get("max_tokens", 4096),
        )
        return response.content[0].text

    def get_model_name(self) -> str:
        return self.model

    def get_provider_name(self) -> str:
        return self._provider

from typing import List, Dict

from groq import Groq

from .base import LLMClient


class GroqClient(LLMClient):
    def __init__(self, api_key: str, model: str = "llama-3.3-70b-versatile"):
        self.client = Groq(api_key=api_key)
        self.model = model
        self._provider = "groq"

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

from typing import List, Dict

from .base import LLMClient


class OllamaClient(LLMClient):
    """Локальный провайдер через Ollama — тот же интерфейс, что и у облачных клиентов,
    поэтому переключение provider: "ollama" <-> "groq"/"openai"/... не требует правок в main.py."""

    def __init__(self, model: str = "llama3.1:8b", host: str = "http://localhost:11434", timeout: int = 120):
        from ollama import Client  # импорт внутри, чтобы Ollama не была обязательной для облачного режима

        self.client = Client(host=host, timeout=timeout)
        self.model = model
        self._provider = "ollama"

        # Проверяем, что сервер Ollama доступен
        try:
            self.client.list()
        except Exception as e:
            raise ConnectionError(
                f"Не удалось подключиться к Ollama на {host}. "
                f"Запусти 'ollama serve' в другом терминале. ({e})"
            )

        # Проверяем, что модель скачана
        try:
            self.client.show(self.model)
        except Exception:
            raise ValueError(
                f"Модель '{self.model}' не найдена в Ollama. "
                f"Скачай её: ollama pull {self.model}"
            )

    def chat(self, messages: List[Dict[str, str]], temperature: float = 0.7, **kwargs) -> str:
        response = self.client.chat(
            model=self.model,
            messages=messages,
            options={
                "temperature": temperature,
                "num_predict": kwargs.get("max_tokens", 4096),
            },
        )
        return response["message"]["content"]

    def get_model_name(self) -> str:
        return self.model

    def get_provider_name(self) -> str:
        return self._provider

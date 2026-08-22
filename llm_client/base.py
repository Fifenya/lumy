from abc import ABC, abstractmethod
from typing import List, Dict


class LLMClient(ABC):
    """Абстрактный интерфейс для всех LLM (и локальных, и облачных)."""

    @abstractmethod
    def chat(self, messages: List[Dict[str, str]], temperature: float = 0.7, **kwargs) -> str:
        """
        Отправляет сообщение модели и возвращает ответ.

        Args:
            messages: список сообщений [{"role": "user", "content": "Привет"}]
            temperature: креативность (0.0 - 1.0)
            **kwargs: дополнительные параметры (max_tokens, top_p, и т.д.)

        Returns:
            str: ответ модели
        """
        raise NotImplementedError

    @abstractmethod
    def get_model_name(self) -> str:
        raise NotImplementedError

    @abstractmethod
    def get_provider_name(self) -> str:
        raise NotImplementedError

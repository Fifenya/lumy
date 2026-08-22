from .base import LLMClient
from .groq import GroqClient
from .openai import OpenAIClient
from .anthropic import AnthropicClient
from .google import GoogleClient
from .deepseek import DeepSeekClient
# OllamaClient импортируется лениво внутри create_llm_client, чтобы пакет "ollama"
# не требовался, если проект используется только с облачными провайдерами.


def create_llm_client(config) -> LLMClient:
    """Создаёт LLM-клиент по config.llm_provider.

    Это единственное место, которое знает про разницу между ollama и API-провайдерами —
    чтобы переключиться, достаточно поменять llm.provider в config.yaml,
    остальной код (main.py, router, memory) их не различает.
    """
    provider = config.llm_provider

    if provider == "ollama":
        from .ollama_client import OllamaClient
        return OllamaClient(
            model=config.ollama_model,
            host=config.ollama_host,
            timeout=config.ollama_timeout,
        )

    api_keys = config.api_keys
    model = config.llm_model

    if provider == "groq":
        api_key = api_keys.get("groq")
        if not api_key:
            raise ValueError("❌ Не указан GROQ_API_KEY (добавь его в .env)")
        return GroqClient(api_key, model)

    elif provider == "openai":
        api_key = api_keys.get("openai")
        if not api_key:
            raise ValueError("❌ Не указан OPENAI_API_KEY (добавь его в .env)")
        return OpenAIClient(api_key, model)

    elif provider == "anthropic":
        api_key = api_keys.get("anthropic")
        if not api_key:
            raise ValueError("❌ Не указан ANTHROPIC_API_KEY (добавь его в .env)")
        return AnthropicClient(api_key, model)

    elif provider == "google":
        api_key = api_keys.get("google")
        if not api_key:
            raise ValueError("❌ Не указан GOOGLE_API_KEY (добавь его в .env)")
        return GoogleClient(api_key, model)

    elif provider == "deepseek":
        api_key = api_keys.get("deepseek")
        if not api_key:
            raise ValueError("❌ Не указан DEEPSEEK_API_KEY (добавь его в .env)")
        return DeepSeekClient(api_key, model)

    else:
        raise ValueError(
            f"❌ Неизвестный провайдер: {provider}. "
            f"Допустимые значения: ollama, groq, openai, anthropic, google, deepseek"
        )

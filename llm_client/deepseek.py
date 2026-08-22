from .openai import OpenAIClient


class DeepSeekClient(OpenAIClient):
    """DeepSeek использует OpenAI-совместимый протокол, но на своём base_url.
    Раньше здесь по ошибке создавался обычный OpenAIClient без base_url,
    из-за чего запросы уходили на api.openai.com вместо api.deepseek.com."""

    def __init__(self, api_key: str, model: str = "deepseek-chat"):
        super().__init__(
            api_key=api_key,
            model=model,
            base_url="https://api.deepseek.com",
            provider_name="deepseek",
        )

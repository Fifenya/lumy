from typing import List, Dict

import google.generativeai as genai

from .base import LLMClient


class GoogleClient(LLMClient):
    def __init__(self, api_key: str, model: str = "gemini-2.0-flash"):
        genai.configure(api_key=api_key)
        self._model_name = model
        self.model = genai.GenerativeModel(model)
        self._provider = "google"

    def chat(self, messages: List[Dict[str, str]], temperature: float = 0.7, **kwargs) -> str:
        # system prompt передаётся отдельно в Google SDK
        system_instruction = None
        history = []

        for msg in messages[:-1]:
            if msg["role"] == "system":
                system_instruction = msg["content"]
            elif msg["role"] == "user":
                history.append({"role": "user", "parts": [msg["content"]]})
            elif msg["role"] == "assistant":
                history.append({"role": "model", "parts": [msg["content"]]})

        last_message = messages[-1]["content"] if messages else ""

        model = self.model
        if system_instruction:
            model = genai.GenerativeModel(self._model_name, system_instruction=system_instruction)

        # Раньше temperature и max_tokens принимались, но никуда не передавались —
        # роутер, задающий разную температуру для кода/чата/фактов, для Google не работал.
        generation_config = genai.types.GenerationConfig(
            temperature=temperature,
            max_output_tokens=kwargs.get("max_tokens", 4096),
        )

        chat = model.start_chat(history=history)
        response = chat.send_message(last_message, generation_config=generation_config)

        return response.text

    def get_model_name(self) -> str:
        return self._model_name

    def get_provider_name(self) -> str:
        return self._provider

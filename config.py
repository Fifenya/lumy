import os
import yaml
from dotenv import load_dotenv

class Config:
    def __init__(self, config_path="config.yaml"):
        self._base_dir = os.path.dirname(os.path.abspath(__file__))
        
        if not os.path.isabs(config_path):
            config_path = os.path.join(self._base_dir, config_path)
        self._config_path = config_path
        
        load_dotenv(os.path.join(self._base_dir, ".env"))
        
        with open(config_path, "r", encoding="utf-8") as f:
            self.data = yaml.safe_load(f)
    
    def get(self, path, default=None):
        keys = path.split(".")
        value = self.data
        for key in keys:
            if isinstance(value, dict):
                value = value.get(key)
                if value is None:
                    return default
            else:
                return default
        return value
    
    @property
    def mode(self):
        return self.get("mode", "terminal")
    
    @property
    def llm_provider(self):
        return self.get("llm.provider", "groq")
    
    @property
    def llm_model(self):
        return self.get("llm.model", "llama-3.3-70b-versatile")
    
    @property
    def llm_temperature(self):
        return self.get("llm.temperature", 0.7)
    
    @property
    def llm_max_tokens(self):
        return self.get("llm.max_tokens", 4096)
    
    @property
    def ollama_model(self):
        return self.get("llm.ollama.model", "llama3.1:8b")
    
    @property
    def ollama_host(self):
        return self.get("llm.ollama.host", "http://localhost:11434")
    
    @property
    def api_keys(self):
        return {
            "groq": os.environ.get("GROQ_API_KEY", ""),
            "openai": os.environ.get("OPENAI_API_KEY", ""),
            "anthropic": os.environ.get("ANTHROPIC_API_KEY", ""),
            "google": os.environ.get("GOOGLE_API_KEY", ""),
            "deepseek": os.environ.get("DEEPSEEK_API_KEY", ""),
        }
    
    @property
    def tts_engine(self):
        return self.get("tts.engine", "none")
    
    @property
    def tts_voice_id(self):
        return self.get("tts.voice_id", "aidar")
    
    @property
    def tts_play(self):
        return self.get("tts.play", True)
    
    @property
    def tts_save_path(self):
        return self.get("tts.save_path", "")
    
    @property
    def memory_enabled(self):
        return self.get("memory.enabled", False)
    
    @property
    def memory_path(self):
        return self.get("memory.path", "./lumy_memory")
    
    @property
    def memory_embedding_model(self):
        return self.get("memory.embedding_model", "intfloat/multilingual-e5-small")
    
    @property
    def memory_top_k(self):
        return self.get("memory.top_k", 3)
    
    @property
    def memory_max_distance(self):
        return self.get("memory.max_distance", 0.9)
    
    @property
    def telegram_token(self):
        return os.environ.get("TELEGRAM_BOT_TOKEN") or self.get("telegram.token", "")
    
    @property
    def web_host(self):
        return self.get("web.host", "127.0.0.1")
    
    @property
    def web_port(self):
        return self.get("web.port", 7860)
    
    @property
    def personality_prompt_file(self):
        return self.get("personality.prompt_file", "lumy_personality.md")
    
    @property
    def personality_prompt_text(self):
        return self.get("personality.prompt_text", "")
    
    def get_keywords(self, mode):
        return self.get(f"router.keywords.{mode}", [])
    
    @property
    def temperature_coding(self):
        return self.get("router.temperature.coding", 0.2)
    
    @property
    def temperature_chat(self):
        return self.get("router.temperature.chat", 0.9)
    
    @property
    def temperature_fact(self):
        return self.get("router.temperature.fact", 0.3)
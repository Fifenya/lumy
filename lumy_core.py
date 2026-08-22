import logging
from config import Config
from lumy_router import LumyRouter
from lumy_memory import LumyMemory
from llm_client import create_llm_client
from engines.silero import SileroTTS
from engines.none import NoneTTS

class LumyCore:
    """Универсальное ядро Люми — работает с любым интерфейсом"""
    
    def __init__(self, config: Config):
        self.config = config
        self.logger = logging.getLogger("lumy")
        
        # Инициализируем компоненты
        self.router = LumyRouter(config)
        self.memory = LumyMemory(config) if config.memory_enabled else None
        self.tts = self._init_tts()
        self.llm = self._init_llm()
        self.personality = self._load_personality()
        
        self.logger.info(f"🌙 Люми загружена (провайдер: {self.llm.get_provider_name()})")
        # В __init__ у LumyCore
    if config.memory_enabled and config.memory_storage != "none":
        self.memory = LumyMemory(config)
    else:
        self.memory = None
        print("🧠 Память отключена (легкий режим)")
    
    def _init_tts(self):
        engine = self.config.tts_engine
        if engine == "silero":
            return SileroTTS(self.config)
        return NoneTTS(self.config)
    
    def _init_llm(self):
        try:
            return create_llm_client(self.config)
        except Exception as e:
            self.logger.error(f"Ошибка инициализации LLM: {e}")
            raise
    
    def _load_personality(self):
        try:
            with open(self.config.personality_prompt_file, "r", encoding="utf-8") as f:
                return f.read()
        except:
            return self.config.personality_prompt_text or "Ты — Люми. Помогай и поддерживай."
    
    def chat(self, user_input: str) -> str:
        """Основной метод — обрабатывает сообщение и возвращает ответ"""
        # 1. Определяем режим
        mode, temperature = self.router.classify(user_input)
        
        # 2. Ищем в памяти (если включена)
        memories = []
        if self.memory:
            memories = self.memory.recall(user_input)
        
        # 3. Собираем системный промпт
        system_prompt = f"{self.personality}\n\n{self.router.get_mode_prompt(mode)}"
        if memories:
            system_prompt += f"\n\nВоспоминания: {', '.join(memories)}"
        
        # 4. Отправляем в LLM
        messages = [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_input}
        ]
        
        try:
            answer = self.llm.chat(
                messages=messages,
                temperature=temperature,
                max_tokens=self.config.llm_max_tokens
            )
            
            # 5. Сохраняем в память
            if self.memory:
                self.memory.remember(f"Пользователь: {user_input}")
                self.memory.remember(f"Люми: {answer}")
            
            return answer
            
        except Exception as e:
            self.logger.error(f"Ошибка LLM: {e}")
            return f"❌ Ошибка: {e}"
    
    def speak(self, text: str):
        """Озвучивает текст (если TTS включён)"""
        self.tts.speak(text)
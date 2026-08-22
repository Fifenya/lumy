import re


class LumyRouter:
    def __init__(self, config):
        self.config = config
        self.coding_keywords = config.get_keywords("coding")
        self.chat_keywords = config.get_keywords("chat")

    @staticmethod
    def _contains_keyword(text_lower: str, keywords) -> bool:
        for word in keywords:
            # \b работает нормально и для кириллицы, и для латиницы —
            # это защищает от случайных срабатываний внутри других слов
            # (например "api" внутри произвольной подстроки).
            if re.search(rf"\b{re.escape(word.lower())}\b", text_lower):
                return True
        return False

    def classify(self, text):
        text_lower = text.lower()

        if self._contains_keyword(text_lower, self.coding_keywords):
            return "coding", self.config.temperature_coding

        if self._contains_keyword(text_lower, self.chat_keywords):
            return "chat", self.config.temperature_chat

        return "fact", self.config.temperature_fact

    def get_mode_prompt(self, mode):
        prompts = {
            "coding": "Ты — инженер-программист. Отвечай чётко, с кодом и объяснениями.",
            "chat": "Ты — подруга и собеседница. Будь мягкой, эмпатичной, задавай вопросы.",
            "fact": "Ты — энциклопедия. Отвечай кратко, точно, по факту.",
        }
        return prompts.get(mode, prompts["fact"])

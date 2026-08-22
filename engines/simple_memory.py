import json
import os

class SimpleMemory:
    """Простая память через JSON (без chromadb, без эмбеддингов)"""
    
    def __init__(self, config):
        self.config = config
        self.path = config.memory_path
        os.makedirs(os.path.dirname(self.path), exist_ok=True)
        self.file_path = os.path.join(self.path, "memory.json")
        self.memories = []
        self._load()
    
    def _load(self):
        try:
            with open(self.file_path, "r", encoding="utf-8") as f:
                self.memories = json.load(f)
        except:
            self.memories = []
    
    def _save(self):
        with open(self.file_path, "w", encoding="utf-8") as f:
            json.dump(self.memories[-50:], f, ensure_ascii=False, indent=2)
    
    def remember(self, text, context="general"):
        self.memories.append({"text": text, "context": context})
        self._save()
    
    def recall(self, query, top_k=3):
        # Простой поиск по ключевым словам (без векторов)
        query_words = set(query.lower().split())
        scored = []
        for mem in self.memories[-100:]:
            words = set(mem["text"].lower().split())
            score = len(words & query_words)
            if score > 0:
                scored.append((score, mem["text"]))
        scored.sort(reverse=True)
        return [mem for _, mem in scored[:top_k]]
    
    def count(self):
        return len(self.memories)
    
    def clear(self):
        self.memories = []
        self._save()
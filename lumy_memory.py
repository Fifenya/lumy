import uuid

import chromadb
from sentence_transformers import SentenceTransformer


class LumyMemory:
    def __init__(self, config):
        self.config = config
        self.path = config.memory_path
        self.top_k = config.memory_top_k
        self.max_distance = config.memory_max_distance

        self.encoder = SentenceTransformer(config.memory_embedding_model)

        self.client = chromadb.PersistentClient(path=self.path)
        self.collection = self.client.get_or_create_collection(
            name="lumy_memories",
            metadata={"hnsw:space": "cosine"},
        )

    def remember(self, text, context="general"):
        # Модели семейства e5 обучены с префиксами query:/passage: — без них
        # качество поиска по смыслу заметно хуже. Префикс нужен только для
        # эмбеддинга, сам сохранённый текст остаётся исходным.
        embedding = self.encoder.encode(f"passage: {text}").tolist()
        doc_id = str(uuid.uuid4())

        self.collection.add(
            documents=[text],
            embeddings=[embedding],
            metadatas=[{"context": context}],
            ids=[doc_id],
        )

    def recall(self, query, top_k=None):
        if self.collection.count() == 0:
            return []

        if top_k is None:
            top_k = self.top_k

        embedding = self.encoder.encode(f"query: {query}").tolist()
        results = self.collection.query(
            query_embeddings=[embedding],
            n_results=min(top_k, self.collection.count()),
            include=["documents", "distances"],
        )

        documents = results.get("documents") or [[]]
        distances = results.get("distances") or [[]]

        if not documents[0]:
            return []

        # Отсекаем воспоминания, которые слишком далеки по смыслу от запроса,
        # чтобы в промпт не попадал нерелевантный шум.
        filtered = [
            doc
            for doc, dist in zip(documents[0], distances[0])
            if dist <= self.max_distance
        ]
        return filtered

    def count(self):
        return self.collection.count()

    def get_all(self):
        if self.collection.count() == 0:
            return []
        results = self.collection.get()
        return results["documents"] if results["documents"] else []

    def clear(self):
        self.client.delete_collection("lumy_memories")
        self.collection = self.client.get_or_create_collection(
            name="lumy_memories",
            metadata={"hnsw:space": "cosine"},
        )

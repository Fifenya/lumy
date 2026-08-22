import os
from telethon import TelegramClient

class UserBotClient:
    """Клиент для авторизации и управления сессией User-Bot"""
    
    def __init__(self, config):
        self.config = config
        
        # Берём данные из .env
        self.api_id = int(os.environ.get("TELEGRAM_API_ID", 0))
        self.api_hash = os.environ.get("TELEGRAM_API_HASH", "")
        self.phone = os.environ.get("TELEGRAM_PHONE", "")
        
        if not self.api_id or not self.api_hash or not self.phone:
            raise ValueError("❌ В .env не указаны TELEGRAM_API_ID, TELEGRAM_API_HASH, TELEGRAM_PHONE")
        
        # Папка для сессий
        self.session_dir = config.get("telegram_user.session_dir", "./sessions")
        os.makedirs(self.session_dir, exist_ok=True)
        
        # Путь к файлу сессии
        self.session_path = os.path.join(self.session_dir, f"user_{self.api_id}.session")
        
        # Создаём клиент
        self.client = TelegramClient(self.session_path, self.api_id, self.api_hash)
    
    async def connect_and_auth(self):
        """Подключается и авторизуется"""
        await self.client.connect()
        
        if not await self.client.is_user_authorized():
            print(f"📱 Отправка кода на {self.phone}...")
            await self.client.send_code_request(self.phone)
            code = input("Введите код из Telegram: ")
            await self.client.sign_in(self.phone, code)
        
        me = await self.client.get_me()
        print(f"✅ Авторизован как {me.first_name} (@{me.username})")
        return self.client
    
    async def disconnect(self):
        await self.client.disconnect()
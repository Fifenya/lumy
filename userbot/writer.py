import asyncio

class Writer:
    def __init__(self, client, config):
        self.client = client
        self.config = config
        self.delay = config.get("telegram_user.response_delay", 2)
        self.max_length = config.get("telegram_user.max_message_length", 4096)
    
    async def respond_to_message(self, message, response_text: str):
        if not response_text:
            return
        
        await asyncio.sleep(self.delay)
        
        if len(response_text) > self.max_length:
            parts = self._split_text(response_text, self.max_length)
            for i, part in enumerate(parts):
                await self._send_message(message, part, i == 0)
        else:
            await self._send_message(message, response_text, True)
    
    async def _send_message(self, message, text: str, reply: bool):
        try:
            if reply:
                await message.reply(text)
            else:
                await message.respond(text)
        except Exception as e:
            print(f"❌ Ошибка отправки: {e}")
    
    def _split_text(self, text: str, max_len: int) -> list:
        parts = []
        while text:
            if len(text) <= max_len:
                parts.append(text)
                break
            split_at = text.rfind(' ', 0, max_len)
            if split_at == -1:
                split_at = max_len
            parts.append(text[:split_at])
            text = text[split_at:].strip()
        return parts
    
    async def send_to_channel(self, channel_username: str, text: str):
        try:
            entity = await self.client.get_entity(channel_username)
            await self.client.send_message(entity, text)
            print(f"✅ Отправлено в {channel_username}")
        except Exception as e:
            print(f"❌ Ошибка отправки в {channel_username}: {e}")
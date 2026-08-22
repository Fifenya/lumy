from telethon import events

class Listener:
    def __init__(self, client, core, mode_manager, writer, commands):
        self.client = client
        self.core = core
        self.mode = mode_manager
        self.writer = writer
        self.commands = commands
        self.me = None
        self.username = None
    
    async def start(self):
        self.me = await self.client.get_me()
        self.username = self.me.username
        
        @self.client.on(events.NewMessage)
        async def handler(event):
            await self._handle_message(event)
        
        print(f"👂 Слушатель запущен (режим: {self.mode.mode.value})")
    
    async def _handle_message(self, event):
        message = event.message
        chat = await event.get_chat()
        sender = await event.get_sender()
        
        # Игнорируем свои сообщения
        if sender and sender.id == self.me.id:
            return
        
        # Проверяем команды
        if message.text and message.text.startswith("/"):
            if await self.commands.handle(message):
                return
        
        # Проверяем, нужно ли отвечать
        if not self._should_respond(message, chat):
            return
        
        text = message.text or message.caption or ""
        if not text:
            return
        
        # Генерируем ответ
        print(f"💬 Ответ на: {text[:50]}...")
        response = self.core.chat(text)
        
        # Отправляем
        await self.writer.respond_to_message(message, response)
    
    def _should_respond(self, message, chat) -> bool:
        # manual-режим
        if self.mode.is_manual():
            targets = self.mode.get_targets()
            if not targets:
                return False
            
            chat_username = getattr(chat, "username", "")
            chat_title = getattr(chat, "title", "")
            chat_id = str(chat.id)
            
            for target in targets:
                if target in chat_username or target in chat_title or target in chat_id:
                    return True
            return False
        
        # auto-режим
        if self.mode.should_listen_all():
            return True
        
        if self.mode.should_respond_to_mentions():
            if self.username and f"@{self.username}" in (message.text or ""):
                return True
        
        if self.mode.should_respond_to_replies():
            if message.reply_to and message.reply_to.reply_to_msg_id:
                return True
        
        return False
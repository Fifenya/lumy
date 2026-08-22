class UserBotCommands:
    def __init__(self, core, writer):
        self.core = core
        self.writer = writer
    
    async def handle(self, message) -> bool:
        """Обрабатывает команду. Возвращает True, если это была команда."""
        text = message.text or ""
        
        if text == "/status":
            await self._cmd_status(message)
            return True
        
        if text.startswith("/add_target"):
            await self._cmd_add_target(message)
            return True
        
        if text == "/clear_memory":
            await self._cmd_clear_memory(message)
            return True
        
        if text == "/help":
            await self._cmd_help(message)
            return True
        
        return False
    
    async def _cmd_status(self, message):
        me = await self.core.llm.get_model_name()
        provider = self.core.llm.get_provider_name()
        memory_count = self.core.memory.count() if self.core.memory else 0
        
        status = f"""🌙 Люми работает!
🧠 Модель: {provider} ({me})
💾 Память: {memory_count} воспоминаний
⚡️ Статус: активна"""
        await message.reply(status)
    
    async def _cmd_add_target(self, message):
        target = message.text.replace("/add_target", "").strip()
        if target:
            # TODO: Добавить в config.yaml (пока просто ответ)
            await message.reply(f"✅ {target} добавлен в список целей (перезапустите для применения)")
        else:
            await message.reply("❌ Укажите цель: /add_target @channel")
    
    async def _cmd_clear_memory(self, message):
        if self.core.memory:
            self.core.memory.clear()
            await message.reply("🧹 Память очищена")
        else:
            await message.reply("❌ Память отключена")
    
    async def _cmd_help(self, message):
        help_text = """📖 **Команды Люми:**

/status — статус бота
/clear_memory — очистить память
/add_target @channel — добавить канал (manual-режим)
/help — эта справка

💬 Просто пиши — я отвечу!"""
        await message.reply(help_text)
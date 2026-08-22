from .client import UserBotClient
from .modes import ModeManager
from .listener import Listener
from .writer import Writer
from .commands import UserBotCommands

async def run_userbot(core):
    """Запускает User-Bot"""
    config = core.config
    
    # 1. Клиент
    bot_client = UserBotClient(config)
    client = await bot_client.connect_and_auth()
    
    # 2. Менеджер режимов
    mode_manager = ModeManager(config)
    
    # 3. Писатель
    writer = Writer(client, config)
    
    # 4. Команды
    commands = UserBotCommands(core, writer)
    
    # 5. Слушатель
    listener = Listener(client, core, mode_manager, writer, commands)
    await listener.start()
    
    print(f"✅ User-Bot запущен!")
    print(f"   Режим: {mode_manager.mode.value}")
    if mode_manager.is_manual():
        print(f"   Цели: {mode_manager.get_targets()}")
    else:
        print(f"   Авто-режим: слушаю всё")
    print("-" * 50)
    
    await client.run_until_disconnected()
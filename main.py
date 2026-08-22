#!/usr/bin/env python3
import sys
import asyncio
import logging
from config import Config
from lumy_core import LumyCore

def main():
    config = Config()
    
    logging.basicConfig(
        level=getattr(logging, config.get("logging.level", "INFO")),
        format="%(asctime)s [%(levelname)s] %(message)s"
    )
    
    core = LumyCore(config)
    mode = config.mode
    
    if mode == "terminal":
        from interfaces.terminal import run_terminal
        run_terminal(core)
    
    elif mode == "web":
        from interfaces.web import run_web
        run_web(core)
    
    elif mode == "userbot":
        from userbot import run_userbot
        asyncio.run(run_userbot(core))
    
    else:
        print(f"❌ Неизвестный режим: {mode}")
        print("   Доступные: terminal, web, userbot")
        sys.exit(1)

if __name__ == "__main__":
    main()
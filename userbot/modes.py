from enum import Enum

class UserBotMode(Enum):
    AUTO = "auto"
    MANUAL = "manual"

class ModeManager:
    def __init__(self, config):
        self.config = config
        self.mode = UserBotMode(config.get("telegram_user.mode", "auto"))
        self.manual_targets = config.get("telegram_user.manual_targets", [])
        self.auto_settings = config.get("telegram_user.auto", {})
    
    def is_auto(self) -> bool:
        return self.mode == UserBotMode.AUTO
    
    def is_manual(self) -> bool:
        return self.mode == UserBotMode.MANUAL
    
    def get_targets(self) -> list:
        return self.manual_targets if self.is_manual() else []
    
    def should_listen_all(self) -> bool:
        return self.is_auto() and self.auto_settings.get("listen_all", True)
    
    def should_respond_to_mentions(self) -> bool:
        return self.is_auto() and self.auto_settings.get("respond_to_mentions", True)
    
    def should_respond_to_replies(self) -> bool:
        return self.is_auto() and self.auto_settings.get("respond_to_replies", True)
    
    def get_listen_channels(self) -> list:
        if self.is_auto():
            return self.auto_settings.get("listen_channels", [])
        return []
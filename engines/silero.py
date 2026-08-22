import torch


class SileroTTS:
    def __init__(self, config):
        self.config = config
        self.device = torch.device("cpu")
        self.sample_rate = 48000

        try:
            self.model, _ = torch.hub.load(
                repo_or_dir="snakers4/silero-models",
                model="silero_tts",
                language="ru",
                speaker="v3_1_ru",
            )
            self.model.to(self.device)
            self.loaded = True
        except Exception as e:
            print(f"⚠️ Ошибка загрузки Silero TTS: {e}")
            self.loaded = False

    def synthesize(self, text, voice_id=None):
        """Генерирует аудио (numpy-массив), не воспроизводит его. Используй speak()
        для генерации + проигрывания/сохранения одним вызовом."""
        if not self.loaded:
            return None

        voice = voice_id or self.config.tts_voice_id or "aidar"

        try:
            audio = self.model.apply_tts(
                text=text,
                speaker=voice,
                sample_rate=self.sample_rate,
            )
            return audio.numpy()
        except Exception as e:
            print(f"⚠️ TTS ошибка: {e}")
            return None

    def speak(self, text, voice_id=None):
        """Синтезирует речь и, в зависимости от конфига, проигрывает её и/или
        сохраняет в файл. Раньше synthesize() вызывался, но результат никуда
        не девался — звук физически никогда не проигрывался."""
        audio = self.synthesize(text, voice_id=voice_id)
        if audio is None:
            return

        if self.config.tts_save_path:
            self._save_wav(audio, self.config.tts_save_path)

        if self.config.tts_play:
            self._play(audio)

    def _play(self, audio):
        try:
            import sounddevice as sd

            sd.play(audio, samplerate=self.sample_rate)
            sd.wait()
        except Exception as e:
            print(f"⚠️ Не удалось проиграть звук (нужен sounddevice и аудиоустройство): {e}")

    def _save_wav(self, audio, path):
        try:
            import numpy as np
            import wave

            audio_int16 = (audio * 32767).astype(np.int16)
            with wave.open(path, "w") as wf:
                wf.setnchannels(1)
                wf.setsampwidth(2)
                wf.setframerate(self.sample_rate)
                wf.writeframes(audio_int16.tobytes())
        except Exception as e:
            print(f"⚠️ Не удалось сохранить .wav: {e}")

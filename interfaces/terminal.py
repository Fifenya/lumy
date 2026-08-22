def run_terminal(core):
    print("\n🌙 Люми готова! (консольный режим)")
    print("   Введите 'выход' или 'exit' для завершения")
    print("-" * 50)
    
    while True:
        try:
            user_input = input("\n👤 Вы: ").strip()
            
            if not user_input:
                continue
            
            if user_input.lower() in ["выход", "exit", "quit", "пока"]:
                print("🌙 До встречи! Свети ярко!")
                break
            
            if user_input.lower() == "/clear" and core.memory:
                core.memory.clear()
                print("🧹 Память очищена")
                continue
            
            if user_input.lower() == "/memories" and core.memory:
                count = core.memory.count()
                print(f"📚 Всего воспоминаний: {count}")
                continue
            
            print("🌙 Люми: ", end="", flush=True)
            answer = core.chat(user_input)
            print(answer)
            
            if core.config.tts_engine != "none":
                core.speak(answer)
                
        except KeyboardInterrupt:
            print("\n🌙 Пока-пока!")
            break
        except Exception as e:
            print(f"❌ Ошибка: {e}")
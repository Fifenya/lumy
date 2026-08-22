import gradio as gr

def run_web(core):
    def respond(message, history):
        return core.chat(message)
    
    demo = gr.ChatInterface(
        fn=respond,
        title="🌙 Люми",
        description="Твой AI-ассистент",
        theme="soft"
    )
    
    print(f"🌐 Веб-интерфейс: http://{core.config.web_host}:{core.config.web_port}")
    demo.launch(server_name=core.config.web_host, server_port=core.config.web_port)
import urllib.request, json
req = urllib.request.Request('http://127.0.0.1:8080/v1/chat/completions', data=json.dumps({'model': '/data/data/com.termux/files/home/models/brain_cartridge_v1.gguf', 'messages': [{'role': 'user', 'content': 'Hello'}], 'max_tokens': 32}).encode(), headers={'Content-Type': 'application/json'})
print(urllib.request.urlopen(req).read().decode())

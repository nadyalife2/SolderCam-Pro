# -*- coding: utf-8 -*-
import urllib.request, json
data = json.dumps({'model': '/data/data/com.termux/files/home/models/brain_cartridge_v1.gguf', 'messages': [{'role': 'user', 'content': 'Hello'}], 'max_tokens': 16}).encode()
req = urllib.request.Request('http://192.168.31.161:8080/v1/chat/completions', data=data, headers={'Content-Type': 'application/json'})
try:
    resp = urllib.request.urlopen(req, timeout=10)
    print(resp.status, resp.read().decode())
except Exception as e:
    print('ERROR:', e)

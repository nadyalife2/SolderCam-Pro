# -*- coding: utf-8 -*-
import urllib.request, json
data = json.dumps({'prompt': 'What is tensor parallel computing?', 'max_tokens': 16, 'force_local': True}).encode()
req = urllib.request.Request('http://192.168.31.48:8000/v1/chat/completions', data=data, headers={'Content-Type': 'application/json'})
try:
    resp = urllib.request.urlopen(req, timeout=30)
    print(resp.status, resp.read().decode())
except Exception as e:
    print('ERROR:', e)

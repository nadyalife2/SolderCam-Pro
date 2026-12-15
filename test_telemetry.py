import urllib.request, json
print(json.loads(urllib.request.urlopen('http://127.0.0.1:8000/api/telemetry').read().decode()))

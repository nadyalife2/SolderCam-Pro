import urllib.request, json
req = urllib.request.Request('http://127.0.0.1:8000/api/telemetry', data=json.dumps({'node': 'node3', 'status': 'ok'}).encode(), headers={'Content-Type': 'application/json'})
print(urllib.request.urlopen(req).read().decode())

import urllib.request
req = urllib.request.urlopen('http://192.168.31.48:8000/health', timeout=5)
print(req.status, req.read().decode())

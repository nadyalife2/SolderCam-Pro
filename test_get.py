import socket
s = socket.socket()
s.settimeout(5)
s.connect(('192.168.31.161', 8080))
s.send(b'GET /health HTTP/1.1\r\nHost: 192.168.31.161\r\n\r\n')
print(s.recv(1024).decode())

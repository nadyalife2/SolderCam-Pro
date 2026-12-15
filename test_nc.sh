echo -e 'GET /health HTTP/1.1\r\nHost: 192.168.31.161\r\nConnection: close\r\n\r\n' | toybox nc 192.168.31.161 8080

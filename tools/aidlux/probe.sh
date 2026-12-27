#!/bin/bash
echo "--- 端口探测:"
for p in 80 8000 8001 8080 8088 8090 8099; do
  c=$(curl -s -m 1 -o /dev/null -w '%{http_code}' "http://127.0.0.1:$p/" 2>/dev/null)
  echo "  $p -> ${c:-closed}"
done
echo "--- python:"; python3 -V
echo "--- ping 测试:"
ping -c 1 -W 1 223.5.5.5 2>&1 | tail -3
echo "--- 目录:"
ls -l /home/aidlux/speedtest
echo "--- python 模块:"
python3 -c "import http.server, socketserver, json, urllib.request, socket, subprocess; print('stdlib ok')"

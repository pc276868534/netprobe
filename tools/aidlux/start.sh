#!/bin/bash
# 启动 / 重启 AIDLUX 测速端点
cd "$(dirname "$0")" || exit 1
pkill -f speedtest_server.py >/dev/null 2>&1
sleep 0.5
setsid nohup python3 speedtest_server.py 8001 > server.log 2>&1 &
sleep 1.5
echo "pid=$(pgrep -f speedtest_server.py | head -1)"
echo "self=$(curl -s -m 3 -o /dev/null -w '%{http_code}' http://127.0.0.1:8001/ping)"
echo "lan=$(curl -s -m 4 -o /dev/null -w '%{http_code}' http://192.168.0.x:8001/ping)"
tail -2 server.log

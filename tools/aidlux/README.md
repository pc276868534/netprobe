# tools/aidlux 说明

本目录是 NetProbe 在 AIDLUX（Android + Linux 容器）上的服务端组件，供 APK 自建测速节点与管理台使用。

| 文件 | 作用 |
|---|---|
| `speedtest_server.py` | 测速端点（8001）：`/down` 推零流、`/up` 回收上传、`/ping` 健康检查 |
| `start.sh` | 启动 / 重启端点，打印 pid 与自检码 |
| `probe.sh` | 设备侧端口、python、ping 环境体检 |
| `netprobe-speedtest` | 端点开机自启脚本（SysV init） |
| `netprobe-panel` | 管理台开机自启脚本（SysV init，监听 8091） |

> 说明：管理台主程序 `panel.py`（约 85 KB，内嵌前端页面，含本机节点清单与测速 UI）未随本仓库发布；如需完整管理台，请从原设备 `/home/aidlux/netprobe/panel.py` 取回后放到本目录。本仓库只保证测速端点与启停脚本可直接部署。

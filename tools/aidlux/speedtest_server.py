#!/usr/bin/env python3
# AIDLUX 测速端点（NetProbe 自建节点专用）
#   GET  /down?size=104857600   返回指定字节数的零流（下载测速）
#   GET  /ping                  健康检查
#   POST /up                    读干净请求体后返回 204（上传测速）
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

CHUNK = 64 * 1024
ZEROS = b'\0' * CHUNK


class H(BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, fmt, *args):
        pass

    def _send(self, code, body=b'', ctype='text/plain; charset=utf-8'):
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Cache-Control', 'no-store')
        self.end_headers()
        if body:
            self.wfile.write(body)

    def do_GET(self):
        if self.path.startswith('/down'):
            size = 100 * 1024 * 1024
            if 'size=' in self.path:
                try:
                    size = int(self.path.split('size=')[1].split('&')[0])
                except Exception:
                    pass
            size = max(1, min(size, 2 * 1024 * 1024 * 1024))
            self.send_response(200)
            self.send_header('Content-Type', 'application/octet-stream')
            self.send_header('Content-Length', str(size))
            self.send_header('Cache-Control', 'no-store')
            self.end_headers()
            left = size
            try:
                while left > 0:
                    n = CHUNK if left >= CHUNK else left
                    self.wfile.write(ZEROS[:n])
                    left -= n
            except (BrokenPipeError, ConnectionResetError):
                pass
            return
        if self.path == '/ping':
            self._send(200, b'pong')
            return
        self._send(200, b'NetProbe AIDLUX endpoint ready\n')

    def do_POST(self):
        try:
            total = int(self.headers.get('Content-Length', '0'))
        except Exception:
            total = 0
        read = 0
        try:
            while read < total:
                chunk = self.rfile.read(min(CHUNK, total - read))
                if not chunk:
                    break
                read += len(chunk)
        except Exception:
            pass
        self.send_response(204)
        self.send_header('Content-Length', '0')
        self.end_headers()

    def do_HEAD(self):
        self._send(200)


if __name__ == '__main__':
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8001
    srv = ThreadingHTTPServer(('0.0.0.0', port), H)
    print('NetProbe endpoint listening on 0.0.0.0:%d' % port, flush=True)
    srv.serve_forever()

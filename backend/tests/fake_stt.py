#!/usr/bin/env python3
"""Synthetic protocol fixture ONLY; never an acoustic transcription implementation."""

import argparse
import json
from http.server import BaseHTTPRequestHandler, HTTPServer


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, required=True)
    args = parser.parse_args()

    class Handler(BaseHTTPRequestHandler):
        def do_POST(self):
            size = int(self.headers.get("Content-Length", "0"))
            if self.path != "/v1/audio/transcriptions" or not 0 < size < 9 * 1024 * 1024:
                self.send_error(400)
                return
            payload = self.rfile.read(size)
            if b"synthetic-stt" not in payload or b"RIFF" not in payload:
                self.send_error(400)
                return
            body = json.dumps({"text": "MP03. Les poulpes ont trois cœurs."}).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, *_):
            pass

    with HTTPServer((args.host, args.port), Handler) as server:
        server.serve_forever()


if __name__ == "__main__":
    main()

"""
Local test server for the routes page: serves viewer/ on http://localhost:8000 and answers /routes directly
(no redirect to /routes/), matching production URLs without a trailing slash.

Usage: python3 serve.py [port]
"""
import functools
import http.server
import sys


class RoutesHandler(http.server.SimpleHTTPRequestHandler):

    def do_GET(self):
        path, _, query = self.path.partition('?')
        if path == '/routes':
            self.path = '/routes/index.html' + ('?' + query if query else '')
        super().do_GET()

    def end_headers(self):
        # always fetch the latest page files while developing (tiles too - the browser revalidates cheaply)
        self.send_header('Cache-Control', 'no-cache')
        super().end_headers()


port = int(sys.argv[1]) if len(sys.argv) > 1 else 8000
handler = functools.partial(RoutesHandler, directory='viewer')
print(f'Serving http://localhost:{port}/routes')
http.server.ThreadingHTTPServer(('', port), handler).serve_forever()

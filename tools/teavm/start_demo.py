"""Serve only the extracted AFP demo on the loopback interface."""
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import webbrowser

if __name__ == '__main__':
    root = Path(__file__).resolve().parent
    if not (root/'demo.html').is_file():
        raise SystemExit('Bitte zuerst die AFP-Demo entpacken.')
    handler = partial(SimpleHTTPRequestHandler, directory=str(root))
    with ThreadingHTTPServer(('127.0.0.1',0),handler) as server:
        url = f'http://127.0.0.1:{server.server_port}/demo.html'
        print(url, '– Zum Beenden Strg+C drücken.', flush=True)
        webbrowser.open(url)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass

# A stand-in add-on, WebDAV folder and SMB share for the emulator (10.0.2.2), to prove they connect and play.
import json, os, subprocess, sys, urllib.parse
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
subprocess.run([sys.executable, '-m', 'pip', 'install', '-q', 'soundfile', 'numpy', 'wsgidav', 'cheroot', 'impacket'])
import numpy as np, soundfile as sf
os.makedirs('/tmp/music', exist_ok=True)
t = np.arange(96000 * 200) / 96000
sf.write('/tmp/music/Test Tone.flac', 0.05 * np.sin(2 * np.pi * 440 * t), 96000, subtype='PCM_24')
subprocess.Popen([sys.executable, '-m', 'wsgidav', '--host', '0.0.0.0', '--port', '8081', '--root', '/tmp/music', '--auth', 'anonymous', '--server', 'cheroot'])
smb = subprocess.run(['bash', '-c', 'command -v smbserver.py'], capture_output=True, text=True).stdout.strip()
subprocess.Popen([sys.executable, smb, '-port', '4445', '-smb2support', 'Music', '/tmp/music'])
asked = {}
class H(BaseHTTPRequestHandler):
    def log_message(self, f, *a): print('ADDON-SERVER', self.command, self.path, self.headers.get('Range', ''), flush=True)
    def send(self, body, kind='application/json', code=200, extra=()):
        self.send_response(code)
        self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(body)))
        for k, v in extra: self.send_header(k, v)
        self.end_headers()
        if self.command != 'HEAD': self.wfile.write(body)
    def do_HEAD(self): self.do_GET()
    def do_GET(self):
        u = urllib.parse.urlparse(self.path); q = dict(urllib.parse.parse_qsl(u.query))
        if u.path == '/manifest.json':
            self.send(json.dumps({'id': 'test.flac', 'name': 'Test FLAC add-on', 'version': '1.0.0', 'resources': ['search', 'stream']}).encode())
        elif u.path == '/search':
            title, artist = q.get('title') or q.get('q', ''), q.get('artist') or q.get('q', '')
            self.send(json.dumps({'tracks': [{'id': 't1', 'title': title, 'artist': artist, 'format': 'flac', 'audioQuality': 'HI_RES'}]}).encode())
        elif u.path.startswith('/stream/'):
            self.send(json.dumps({'url': 'http://10.0.2.2:8000/song.flac', 'format': 'flac', 'codec': 'flac', 'bitDepth': 24, 'sampleRate': 96000}).encode())
        elif u.path == '/song.flac':
            data = open('/tmp/music/Test Tone.flac', 'rb').read(); r = self.headers.get('Range')
            if r:
                a, _, b = r.split('=')[1].partition('-'); a = int(a); b = int(b) if b else len(data) - 1
                self.send(data[a:b + 1], 'audio/flac', 206, [('Content-Range', f'bytes {a}-{b}/{len(data)}'), ('Accept-Ranges', 'bytes')])
            else: self.send(data, 'audio/flac', 200, [('Accept-Ranges', 'bytes')])
        else: self.send(b'{}', code=404)
ThreadingHTTPServer(('0.0.0.0', 8000), H).serve_forever()

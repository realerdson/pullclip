"""Tries the bridge on a computer against real sites, as the iPhone would run it: no other
processes for yt-dlp, and Node in place of JavaScriptCore.

    python try_bridge.py <yt-dlp folder> <plugins folder> <work folder> resolve|download <link> [audio] [hq] [mp3]
"""
import json
import os
import subprocess
import sys
import types

real_run = subprocess.run
yt_dlp, plugins, work, op, url, *flags = sys.argv[1:]


def run_js(code):
    path = os.path.join(work, 'challenge.js')
    with open(path, 'w', encoding='utf-8') as file:
        file.write(code)
    allow['node'] = True
    try:
        result = real_run(['node', path], capture_output=True, text=True, encoding='utf-8')
    finally:
        allow['node'] = False
    if result.returncode:
        raise RuntimeError(result.stderr[-300:])
    print('  solved a JavaScript challenge')
    return result.stdout


allow = {'node': False}
real_init = subprocess.Popen.__init__


def init(self, *args, **kwargs):
    if not allow['node']:
        raise OSError(45, 'ios does not support processes.')
    real_init(self, *args, **kwargs)


subprocess.Popen.__init__ = init
last = {}
sys.modules['_pullclip'] = types.SimpleNamespace(run_js=run_js, progress=lambda job, done, total: last.update(done=done, total=total))
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
import pullclip_bridge  # noqa: E402

os.makedirs(work, exist_ok=True)
call = lambda **args: json.loads(pullclip_bridge.call(json.dumps(args)))
print('setup', call(op='setup', yt_dlp=[os.path.join(work, 'missing'), yt_dlp], plugins=plugins, cache=os.path.join(work, 'cache')))
options = {'audio_only': 'audio' in flags, 'high_quality': 'hq' in flags, 'mp3': 'mp3' in flags}
if op == 'resolve':
    answer = call(op='resolve', job='1', url=url, photos='instagram.com' in url, **options)
    if 'result' in answer:
        info = json.loads(answer['result'])
        for entry in info.get('entries') or [info]:
            print({k: (str(entry.get(k))[:90]) for k in ('title', 'ext', 'protocol', 'format_id', 'url')},
                  [f['format_id'] for f in entry.get('requested_formats') or []])
    else:
        print(answer)
else:
    folder = os.path.join(work, 'out')
    answer = call(op='download', job='1', url=url, item=1, folder=folder, **options)
    print(answer, last, {n: os.path.getsize(os.path.join(folder, n)) for n in os.listdir(folder)} if os.path.isdir(folder) else None)

"""What the app asks of yt-dlp. Runs inside the app: Python is embedded, and iOS allows no other
processes, so yt-dlp is used as a library, one YoutubeDL per job, each on its own thread.

Swift calls `call(json)` and gets JSON back: {"result": ...} or {"error": text, "kind": ...}.
The app provides the `_pullclip` module: run_js(code) (JavaScriptCore) and progress(job, bytes, total).
"""
import errno
import importlib
import json
import os
import sys
import threading
import traceback

import _pullclip

# One file holding both picture and sound over plain HTTP(S), so the app's own downloader fetches
# it in the background; MP4 first because every iPhone plays it. Last, "photo": the format id
# the TikTok plugin gives photos. (The Android app's YtDlpExtractor explains these in full.)
FORMAT = 'b[protocol^=http][protocol!*=dash][ext=mp4]/b[protocol^=http][protocol!*=dash]/b/photo'
FORMAT_HIGH = f'b[height>=720][protocol^=http][protocol!*=dash][ext=mp4]/bv[vcodec^=avc]+ba[acodec^=mp4a]/{FORMAT}'
SORT_HIGH = 'res:1080,vcodec:h264,acodec:aac'
FORMAT_AUDIO = 'ba[ext=m4a][protocol^=http][protocol!*=dash]/ba[acodec^=mp4a]/ba[protocol^=http][protocol!*=dash]/ba/b'
FORMAT_MP3 = f'ba[acodec=mp3][protocol^=http][protocol!*=dash]/{FORMAT_AUDIO}'
# The most a TikTok photo post holds (Instagram carousels hold 20).
MAX_FILES = 35

_settings = {}
_cancelled = set()
_lock = threading.Lock()


class Cancelled(BaseException):
    """Not an Exception, so nothing in yt-dlp catches it and goes on."""


def call(request):
    try:
        args = json.loads(request)
        result = _OPERATIONS[args.pop('op')](**args)
        return json.dumps({'result': result})
    except Cancelled:
        return json.dumps({'error': 'cancelled', 'kind': 'cancelled'})
    except BaseException as error:  # SystemExit too: it must not end the app
        full = _is_storage_full(error)
        return json.dumps({
            'error': str(error) or type(error).__name__,
            'kind': 'storage' if full else 'failed',
            'trace': traceback.format_exc()[-2000:],
        })


def _is_storage_full(error):
    seen = 0
    while error is not None and seen < 10:
        if getattr(error, 'errno', None) == errno.ENOSPC or 'No space left' in str(error):
            return True
        error, seen = error.__cause__ or error.__context__, seen + 1
    return False


def setup(yt_dlp, plugins, cache):
    """Loads yt-dlp from the first folder in `yt_dlp` that works; returns its version. Called again
    after an update, with no job running, it swaps the new version in."""
    _settings.update(plugins=plugins, cache=cache)
    error = None
    for folder in yt_dlp:
        for name in [n for n in sys.modules if n.split('.')[0] in ('yt_dlp', 'yt_dlp_ejs', 'yt_dlp_plugins')]:
            del sys.modules[name]
        sys.path[:] = [p for p in sys.path if p != _settings.get('folder')]
        sys.path.insert(0, folder)
        _settings['folder'] = folder
        importlib.invalidate_caches()
        try:
            return _load()
        except Exception as e:
            error = e
    raise error or RuntimeError('no yt-dlp')


def _load():
    import yt_dlp
    import yt_dlp.globals
    import yt_dlp.plugins
    import yt_dlp.version
    yt_dlp.globals.plugin_dirs.value = [_settings['plugins']]
    yt_dlp.plugins.load_all_plugins()
    return yt_dlp.version.__version__


class _Logger:
    """Drops yt-dlp's chatter (it can hold links), stops a cancelled job at its next line, and
    keeps the last error: yt-dlp reports some instead of raising them."""

    def __init__(self, job):
        self.job = job
        self.last_error = None

    def debug(self, message):
        _check(self.job)

    info = warning = debug

    def error(self, message):
        _check(self.job)
        self.last_error = message


def _check(job):
    if job in _cancelled:
        raise Cancelled


def cancel(job):
    with _lock:
        _cancelled.add(job)


def _options(job, url, audio_only, high_quality, mp3, items, extra=()):
    import yt_dlp
    argv = [
        '--ignore-config', '--no-playlist', '--playlist-items', items, '--socket-timeout', '20',
        '--cache-dir', _settings['cache'], '--no-mtime', *extra,
    ]
    if audio_only:
        argv += ['-f', FORMAT_MP3 if mp3 else FORMAT_AUDIO]
    elif high_quality:
        argv += ['-f', FORMAT_HIGH, '-S', SORT_HIGH]
    else:
        argv += ['-f', FORMAT]
    options = yt_dlp.parse_options([*argv, '--', url]).ydl_opts
    # No JavaScript runtimes to start: the JavaScriptCore plugin solves YouTube's challenges.
    options.update(logger=_Logger(job), quiet=True, noprogress=True, js_runtimes={})
    return options


def resolve(job, url, audio_only=False, high_quality=False, mp3=False, photos=False):
    """yt-dlp's description of what is at `url`, as `yt-dlp -J` prints it."""
    import yt_dlp
    # Instagram reports a photo as "no video"; with this it lists the photo instead.
    extra = ['--ignore-no-formats-error'] if photos else []
    try:
        options = _options(job, url, audio_only, high_quality, mp3, f'1:{MAX_FILES}', extra)
        with yt_dlp.YoutubeDL(options) as ydl:
            info = ydl.extract_info(url, download=False)
            if not info:
                raise RuntimeError(options['logger'].last_error or 'nothing found')
            return json.dumps(ydl.sanitize_info(info))
    finally:
        _cancelled.discard(job)


def download(job, url, item, folder, audio_only=False, high_quality=False, mp3=False):
    """Downloads item `item` (from 1) into `folder`, continuing parts already there. Picture and
    sound stay apart (there is no ffmpeg); the app joins them. Returns the files' names."""
    import yt_dlp
    os.makedirs(folder, exist_ok=True)
    done = {}
    total = 0

    def hook(status):
        nonlocal total
        _check(job)
        name = status.get('filename')
        done[name] = status.get('downloaded_bytes') or done.get(name, 0)
        parts = (status.get('info_dict') or {}).get('requested_formats')
        size = status.get('total_bytes') or status.get('total_bytes_estimate') or 0
        if not parts:
            total = max(total, sum(v for k, v in done.items() if k != name) + size)
        _pullclip.progress(job, int(sum(done.values())), int(total))

    options = _options(job, url, audio_only, high_quality, mp3, str(item), ['-o', os.path.join(folder, 'media.%(ext)s')])
    options['progress_hooks'] = [hook]
    try:
        with yt_dlp.YoutubeDL(options) as ydl:
            if ydl.download([url]):
                raise RuntimeError(options['logger'].last_error or 'the download failed')
    finally:
        _cancelled.discard(job)
    unfinished = ('.part', '.ytdl', '.temp')
    return sorted(n for n in os.listdir(folder) if n.startswith('media.') and not n.endswith(unfinished) and '.part-' not in n)


def install(archive, folder):
    """Unpacks a yt-dlp release (a zip with a line of text before it) into `folder`."""
    import zipfile
    with zipfile.ZipFile(archive) as release:
        release.extractall(folder)


_OPERATIONS = {'install': install, 'setup': setup, 'resolve': resolve, 'download': download, 'cancel': cancel}

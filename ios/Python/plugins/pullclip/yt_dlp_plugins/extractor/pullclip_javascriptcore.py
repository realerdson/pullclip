# PullClip's yt-dlp plugin for iPhone: solves YouTube's JavaScript challenges with the phone's own
# JavaScriptCore. yt-dlp normally starts Deno or QuickJS as another program, which iOS forbids.

import _pullclip
from yt_dlp.extractor.youtube.jsc._builtin.ejs import EJSBaseJCP
from yt_dlp.extractor.youtube.jsc.provider import (
    JsChallengeProviderError,
    register_preference,
    register_provider,
)


@register_provider
class PullClipJavaScriptCoreJCP(EJSBaseJCP):
    PROVIDER_NAME = 'javascriptcore'
    PROVIDER_VERSION = '1.0.0'
    BUG_REPORT_LOCATION = 'https://github.com/realerdson/pullclip/issues'
    JS_RUNTIME_NAME = 'javascriptcore'

    def is_available(self, /) -> bool:
        return self._available

    def _run_js_runtime(self, stdin: str, /) -> str:
        try:
            return _pullclip.run_js(stdin)
        except RuntimeError as error:
            raise JsChallengeProviderError(f'JavaScriptCore: {error}') from error


@register_preference(PullClipJavaScriptCoreJCP)
def preference(provider, requests) -> int:
    return 2000

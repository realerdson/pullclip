# PullClip's yt-dlp plugin: TikTok photo posts ("slideshows").
#
# yt-dlp's TikTok extractor only knows /video/ links, so a photo post's link (which short links
# like vt.tiktok.com/... redirect to) is "Unsupported URL". This extractor reuses yt-dlp's own
# TikTok page loading (headers, challenge cookies) and returns each photo as one file, which
# PullClip then downloads like any other link. The format id "photo" lets PullClip's format
# selector pick a file that has neither video nor audio.

from yt_dlp.extractor.tiktok import TikTokIE
from yt_dlp.utils import ExtractorError, traverse_obj, url_or_none


class PullClipTikTokPhotoIE(TikTokIE):
    IE_NAME = 'pullclip:tiktok:photo'
    _VALID_URL = r'https?://(?:www\.|m\.)?tiktok\.com/@(?P<user_id>[\w.-]*)/photo/(?P<id>\d+)'
    _TESTS = []

    def _real_extract(self, url):
        photo_id, user_id = self._match_valid_url(url).group('id', 'user_id')
        page_url = f'https://www.tiktok.com/@{user_id or "_"}/photo/{photo_id}'
        data, status = self._extract_web_data_and_status(page_url, photo_id, fatal=False)
        if not data:
            # TikTok's photo pages stopped carrying the post (it is loaded later, in the browser);
            # the /video/ page of the same id still has it, photos included.
            data, status = self._extract_web_data_and_status(
                f'https://www.tiktok.com/@{user_id or "_"}/video/{photo_id}', photo_id)

        if status in (10216, 10222):
            # 10216: private post; 10222: private account
            self.raise_login_required('This post is private')
        if status == 10204:
            raise ExtractorError('Your IP address is blocked from accessing this post', expected=True)
        if not data or status != 0:
            raise ExtractorError(f'Video unavailable, status code {status}', expected=True)

        return self._photo_post(data, page_url, photo_id)

    def _photo_post(self, data, page_url, photo_id):
        # Each photo lists several copies of the same image (CDN mirrors): take the first usable one.
        images = [
            image_url for image_url in (
                next(filter(None, map(url_or_none, traverse_obj(image, ('imageURL', 'urlList', ...)) or [])), None)
                for image in traverse_obj(data, ('imagePost', 'images', ..., {dict})))
            if image_url]
        if not images:
            # Not a photo post after all: let yt-dlp handle it as a video.
            return self._parse_aweme_video_web(data, page_url, photo_id)

        title = ' '.join((data.get('desc') or '').split())[:80] or None
        entries = [{
            'id': f'{photo_id}_{index}',
            'title': title,
            'formats': [{
                'format_id': 'photo',
                'url': image_url,
                'ext': 'jpg',
                'vcodec': 'none',
                'acodec': 'none',
                'http_headers': {'Referer': 'https://www.tiktok.com/'},
            }],
        } for index, image_url in enumerate(images, start=1)]
        return self.playlist_result(entries, photo_id, title)

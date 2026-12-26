# Logo drawables

`app/src/main/res/drawable*/ic_launcher_*.xml`, `ic_logo_mark.xml` and `ic_wordmark.xml` are generated.
The mark is traced by hand in `drawables.py` (coordinates are pixels of the 1344×756 logo artwork);
the wordmark is "pullclip" set in the app's DM Sans at weight 700.

```sh
pip install --target .pylib fonttools
python tools/logo/wordmark.py .pylib app/src/main/res/font/dm_sans.ttf pullclip 0 > build/wm.json
python tools/logo/drawables.py app/src/main/res build/wm.json
```

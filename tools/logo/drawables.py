"""Writes PullClip's logo drawables from one traced copy of the mark (coordinates are the
pixels of the 1344x756 logo image; the mark's rounded square spans 138..498 x 198..556)."""
import json, sys, os
RES = sys.argv[1]; wm = json.load(open(sys.argv[2]))

TERTIARY, SECONDARY, PRIMARY = "#FFA855F7", "#FFEC4899", "#FF7E22CE"
BG_TOP, BG_BOTTOM = "#FF3B1A5C", "#FF12071F"

# The mark, traced: clip tab, knob, board outline (open where the arrow leaves), first text
# line, and the line that loops back and turns into the download arrow.
STROKES = [
    "M268,303 L268,287 Q268,276 279,276 L303,276 A15,15 0 0 1 333,276 L361,276 Q372,276 372,287 L372,303 Z",
    "M268,289 L237,289 Q219,289 219,307 L219,477 Q219,495 237,495 L344,495",
    "M372,289 L394,289 Q412,289 412,307 L412,434",
    "M261,350 L375,350",
    "M330,382 L271,382 A14,14 0 0 0 271,410 L350,410 Q378,410 378,438 L378,503 M349,474 L378,503 L407,474",
]
KNOB = "M318,268 m-4.5,0 a4.5,4.5 0 1 0 9,0 a4.5,4.5 0 1 0 -9,0"
ART_BOX = (219, 259, 412, 503)  # x0, y0, x1, y1

HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Generated from the pullclip logo; edit the generator, not this file. -->\n'

def gradient(x0, y0, x1, y1, start, end, attr="android:strokeColor"):
    return (f'        <aapt:attr name="{attr}">\n'
            f'            <gradient android:type="linear" android:startX="{x0}" android:startY="{y0}" '
            f'android:endX="{x1}" android:endY="{y1}" android:startColor="{start}" android:endColor="{end}" />\n'
            f'        </aapt:attr>\n')

def art(stroke_width, solid=None, indent="        "):
    x0, y0, x1, y1 = ART_BOX
    out = []
    for d in STROKES:
        if solid:
            out.append(f'{indent}<path android:pathData="{d}" android:strokeWidth="{stroke_width}" '
                       f'android:strokeColor="{solid}" android:strokeLineCap="round" android:strokeLineJoin="round" />')
        else:
            g = gradient(x0, y0, x1, y1, TERTIARY, SECONDARY).replace("        ", indent + "    ", 1)
            g = "".join(indent + l.lstrip(" ") if False else l for l in [g])
            out.append(f'{indent}<path android:pathData="{d}" android:strokeWidth="{stroke_width}" '
                       f'android:strokeLineCap="round" android:strokeLineJoin="round">\n{g}{indent}</path>')
    out.append(f'{indent}<path android:pathData="{KNOB}" android:fillColor="{solid or "#FFB25BEF"}" />')
    return "\n".join(out)

def vector(w, h, vw, vh, body):
    return (HEAD + '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    xmlns:aapt="http://schemas.android.com/aapt"\n'
            f'    android:width="{w}dp" android:height="{h}dp"\n'
            f'    android:viewportWidth="{vw}" android:viewportHeight="{vh}">\n{body}\n</vector>\n')

def write(name, text, folder="drawable"):
    os.makedirs(os.path.join(RES, folder), exist_ok=True)
    open(os.path.join(RES, folder, name), "w", encoding="utf-8", newline="\n").write(text)

# Adaptive icon foreground: the art centred and scaled into the 66dp safe zone of 108dp.
cx, cy = (ART_BOX[0] + ART_BOX[2]) / 2, (ART_BOX[1] + ART_BOX[3]) / 2
scale = 0.19  # keeps the board corners inside the circular mask with some margin
def icon_group(body):
    return (f'    <group android:pivotX="{cx}" android:pivotY="{cy}" android:scaleX="{scale}" android:scaleY="{scale}"\n'
            f'        android:translateX="{54 - cx}" android:translateY="{54 - cy}">\n{body}\n    </group>')
write("ic_launcher_foreground.xml", vector(108, 108, 108, 108, icon_group(art(13))))
write("ic_launcher_monochrome.xml", vector(108, 108, 108, 108, icon_group(art(13, solid="#FFFFFFFF"))))
write("ic_launcher_background.xml", vector(108, 108, 108, 108,
    '    <path android:pathData="M0,0 L108,0 L108,108 L0,108 Z">\n'
    + gradient(0, 0, 108, 108, BG_TOP, BG_BOTTOM, "android:fillColor").replace("        ", "        ")
    + '    </path>'))

# In-app mark: the whole rounded square, as in the logo.
square = "M218,198 L418,198 Q498,198 498,278 L498,476 Q498,556 418,556 L218,556 Q138,556 138,476 L138,278 Q138,198 218,198 Z"
write("ic_logo_mark.xml", vector(40, 40, 360, 358,
    '    <group android:translateX="-138" android:translateY="-198">\n'
    f'        <path android:pathData="{square}">\n'
    + gradient(138, 198, 498, 556, BG_TOP, BG_BOTTOM, "android:fillColor").replace("        ", "            ", 1).replace("\n        <", "\n            <").replace("\n        </aapt", "\n            </aapt")
    + '        </path>\n' + art(11, indent="        ") + '\n    </group>'))

# Wordmark: "pullclip" in DM Sans Bold with the download arrow in the bowl of the p.
bx0, by0, bx1, by1 = wm["bounds"]; p = wm["p"]
pcx, pcy = (p["xMin"] + p["xMax"]) / 2, (p["yTop"] + p["yBot"]) / 2
ah = (p["yBot"] - p["yTop"]) * 0.30; aw = (p["xMax"] - p["xMin"]) * 0.24
arrow = (f"M{pcx:.0f},{pcy - ah:.0f} L{pcx:.0f},{pcy + ah:.0f} "
         f"M{pcx - aw:.0f},{pcy + ah - aw:.0f} L{pcx:.0f},{pcy + ah:.0f} L{pcx + aw:.0f},{pcy + ah - aw:.0f}")
vw, vh = bx1 - bx0, by1 - by0
def wordmark(start, end):
    return vector(round(28 * vw / vh, 1), 28, round(vw), round(vh),
        f'    <group android:translateX="{-bx0:.1f}" android:translateY="{-by0:.1f}">\n'
        + "".join(
            f'        <path android:pathData="{d}">\n'
            + gradient(bx0, 0, bx1, 0, start, end, "android:fillColor")
            + '        </path>\n'
            for d in wm["paths"])
        + f'        <path android:pathData="{arrow}" android:strokeColor="{SECONDARY}" android:strokeWidth="46" '
        'android:strokeLineCap="round" android:strokeLineJoin="round" />\n    </group>')
write("ic_wordmark.xml", wordmark(PRIMARY, TERTIARY))
write("ic_wordmark.xml", wordmark("#FFB57BFA", "#FFE0C3FF"), folder="drawable-night")
print("ok", round(28 * vw / vh, 1))

import sys, json
sys.path.insert(0, sys.argv[1])
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.recordingPen import RecordingPen
from fontTools.pens.boundsPen import BoundsPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import ControlBoundsPen

font = TTFont(sys.argv[2])
print("axes", [(a.axisTag, a.minValue, a.maxValue) for a in font["fvar"].axes], file=sys.stderr)
loc = {a.axisTag: (700 if a.axisTag == "wght" else 14 if a.axisTag == "opsz" else a.defaultValue) for a in font["fvar"].axes}
inst = instantiateVariableFont(font, loc)
gs = inst.getGlyphSet(); cmap = inst.getBestCmap(); hmtx = inst["hmtx"]
upm = inst["head"].unitsPerEm; asc = inst["OS/2"].sTypoAscender; desc = inst["OS/2"].sTypoDescender
xh = inst["OS/2"].sxHeight
text = sys.argv[3]; tracking = int(sys.argv[4])
x = 0; d = []; pinfo = None; allb = ControlBoundsPen(gs)
for i, ch in enumerate(text):
    name = cmap[ord(ch)]
    pen = SVGPathPen(gs, ntos=lambda v: str(round(v)))  # whole font units: no visible loss
    # flip y: font y-up → drawable y-down, baseline at y=asc
    tp = TransformPen(pen, (1, 0, 0, -1, x, asc))
    gs[name].draw(tp)
    gs[name].draw(TransformPen(allb, (1, 0, 0, -1, x, asc)))
    d.append(pen.getCommands())
    if ch == "p" and pinfo is None:
        rec = RecordingPen(); gs[name].draw(rec)
        # split contours and find the smallest (the bowl's counter)
        contours, cur = [], []
        for op, args in rec.value:
            cur.append((op, args))
            if op in ("closePath", "endPath"): contours.append(cur); cur = []
        boxes = []
        for c in contours:
            bp = BoundsPen(gs)
            for op, args in c: getattr(bp, op)(*args)
            boxes.append(bp.bounds)
        inner = min(boxes, key=lambda b: (b[2]-b[0])*(b[3]-b[1]))
        pinfo = dict(xMin=x+inner[0], xMax=x+inner[2], yTop=asc-inner[3], yBot=asc-inner[1])
    x += hmtx[name][0] + (tracking if i < len(text)-1 else 0)
print(json.dumps(dict(bounds=allb.bounds, paths=d, width=x, asc=asc, desc=desc, xh=xh, upm=upm, p=pinfo)))

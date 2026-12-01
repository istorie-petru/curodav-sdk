#!/usr/bin/env python3
"""Draws the Curodav mark from brand.json: logo.svg (squircle + mark), mark.svg, mark-mono.svg, and the Android adaptive icon.

Everything comes from brand/brand.json, so a change of colour, stroke, ring radii or squircle roundness is a one-line edit.
Run from the repo root: python3 brand/make_logo.py
"""
import json, math
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CFG = json.loads((ROOT / "brand.json").read_text())
OUT = ROOT / "out"
RES = ROOT.parent / "apps" / "mini" / "src" / "main" / "res"
OUT.mkdir(exist_ok=True)


def squircle_path(size: float, radius: float, smooth: float, points: int) -> str:
    """A rounded square whose corners are superellipse arcs: smooth=2 is a plain circular corner, higher is more squircle-like."""
    R, S = radius, size
    centres = [(S - R, R, 0), (S - R, S - R, 90), (R, S - R, 180), (R, R, 270)]  # top-right, bottom-right, bottom-left, top-left
    pts = []
    for cx, cy, start in centres:
        for i in range(points + 1):
            t = math.radians(start - 90 + 90 * i / points)
            c, s = math.cos(t), math.sin(t)
            pts.append((cx + R * math.copysign(abs(c) ** (2 / smooth), c), cy + R * math.copysign(abs(s) ** (2 / smooth), s)))
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + " Z"


def mark_svg(color: str, m: dict) -> str:
    c, w = m["center"], m["stroke"]
    ang = math.radians(m["barAngleDeg"])
    ex, ey = c + m["barLength"] * math.cos(ang), c + m["barLength"] * math.sin(ang)
    parts = [f'<circle cx="{c}" cy="{c}" r="{m["dotRadius"]}" fill="{color}"/>']
    for r in m["rings"]:
        parts.append(f'<circle cx="{c}" cy="{c}" r="{r}" fill="none" stroke="{color}" stroke-width="{w}"/>')
    parts.append(f'<line x1="{c}" y1="{c}" x2="{ex:.2f}" y2="{ey:.2f}" stroke="{color}" stroke-width="{w}"/>')
    return "\n  ".join(parts)


def svg(body: str, size: int) -> str:
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {size} {size}" width="{size}" height="{size}">\n  {body}\n</svg>\n'


def vector_drawable(color: str, m: dict, viewport: int, diameter_dp: float) -> str:
    """The mark as an Android vector drawable, centred in the adaptive-icon viewport and scaled to `diameter_dp`."""
    c = m["center"]
    outer = m["rings"][-1] + m["stroke"] / 2
    k = (diameter_dp / 2) / outer
    mid = viewport / 2
    def at(v): return mid + (v - c) * k
    ang = math.radians(m["barAngleDeg"])
    ex, ey = c + m["barLength"] * math.cos(ang), c + m["barLength"] * math.sin(ang)
    def ring(r):
        rr = r * k
        return f"M{mid - rr:.3f},{mid:.3f}a{rr:.3f},{rr:.3f} 0 1,0 {2 * rr:.3f},0a{rr:.3f},{rr:.3f} 0 1,0 {-2 * rr:.3f},0"
    sw = m["stroke"] * k
    paths = [f'<path android:fillColor="{color}" android:pathData="{ring(m["dotRadius"])}"/>']
    for r in m["rings"]:
        paths.append(f'<path android:strokeColor="{color}" android:strokeWidth="{sw:.3f}" android:pathData="{ring(r)}"/>')
    paths.append(f'<path android:strokeColor="{color}" android:strokeWidth="{sw:.3f}" android:strokeLineCap="butt" android:pathData="M{mid:.3f},{mid:.3f}L{at(ex):.3f},{at(ey):.3f}"/>')
    inner = "\n    ".join(paths)
    return (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{viewport}dp" android:height="{viewport}dp" '
            f'android:viewportWidth="{viewport}" android:viewportHeight="{viewport}">\n    {inner}\n</vector>\n')


def main() -> None:
    sq, m, col = CFG["squircle"], CFG["mark"], CFG["colors"]
    path = squircle_path(sq["size"], sq["cornerRadius"], sq["smooth"], sq["points"])
    (OUT / "logo.svg").write_text(svg(f'<path d="{path}" fill="{col["background"]}"/>\n  ' + mark_svg(col["mark"], m), sq["size"]))
    (OUT / "mark.svg").write_text(svg(mark_svg(col["mark"], m), sq["size"]))
    (OUT / "mark-mono.svg").write_text(svg(mark_svg("#000000", m), sq["size"]))
    a = CFG["android"]
    (RES / "drawable").mkdir(parents=True, exist_ok=True)
    (RES / "mipmap-anydpi-v26").mkdir(parents=True, exist_ok=True)
    (RES / "drawable" / "ic_launcher_foreground.xml").write_text(vector_drawable("#FFFFFFFF", m, a["viewport"], a["markDiameterDp"]))
    (RES / "drawable" / "ic_launcher_monochrome.xml").write_text(vector_drawable("#FF000000", m, a["viewport"], a["markDiameterDp"]))
    (RES / "values").mkdir(parents=True, exist_ok=True)
    (RES / "values" / "ic_launcher_background.xml").write_text(
        f'<?xml version="1.0" encoding="utf-8"?>\n<resources><color name="ic_launcher_background">{col["background"]}</color></resources>\n')
    adaptive = ('<?xml version="1.0" encoding="utf-8"?>\n<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
                '    <background android:drawable="@color/ic_launcher_background"/>\n    <foreground android:drawable="@drawable/ic_launcher_foreground"/>\n'
                '    <monochrome android:drawable="@drawable/ic_launcher_monochrome"/>\n</adaptive-icon>\n')
    for name in ("ic_launcher", "ic_launcher_round"):
        (RES / "mipmap-anydpi-v26" / f"{name}.xml").write_text(adaptive)
    print("wrote", OUT, "and Android icon resources")


main()

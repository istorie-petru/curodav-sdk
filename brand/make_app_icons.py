#!/usr/bin/env python3
"""Draws each app's launcher icon and theme from brand.json "apps": the seed colour, the white Material icon, and the
Fidelity colour scheme turned to the seed's hue (same lightness and chroma per role, so contrast stays as approved).

Writes apps/<app>/src/main/res (icon background colour, foreground, monochrome), design-system AppSchemes.kt, and
brand/out/app-icons.png with brand/out/app-themes.html. Run from the repo root: python3 brand/make_app_icons.py
"""
import json, math, re, subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent
CFG = json.loads((ROOT / "brand.json").read_text())
OUT = ROOT / "out"
FIDELITY = json.loads((OUT / "scheme-fidelity.json").read_text())
KOTLIN = ROOT.parent / "design-system" / "src" / "main" / "kotlin" / "org" / "curodav" / "design" / "AppSchemes.kt"
# Every glyph is fitted by its drawn bounds, not its 24-unit box: Material icons fill that box unevenly, so the same
# scale made some look large, some small and some off centre. The glyph's bounds get the area of a GLYPH_DP square
# (never longer than MAX_DP on a side) and their middle sits on the icon's centre. A solid or corner-filling glyph
# looks larger than an open or round one of the same bounds, so an app may set its own "glyphDp" in brand.json.
GLYPH_DP = CFG["android"].get("glyphDp", 42)
MAX_DP = 48
KEEP = {"error", "onError", "errorContainer", "onErrorContainer", "tertiary", "onTertiary", "tertiaryContainer", "onTertiaryContainer"}


def to_lin(c):
    c /= 255
    return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4


def from_lin(c):
    c = 12.92 * c if c <= 0.0031308 else 1.055 * c ** (1 / 2.4) - 0.055
    return c * 255


def oklch(hexv):
    r, g, b = (to_lin(int(hexv[i:i + 2], 16)) for i in (1, 3, 5))
    l = (0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b) ** (1 / 3)
    m = (0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b) ** (1 / 3)
    s = (0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b) ** (1 / 3)
    L = 0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s
    A = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s
    B = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s
    return L, math.hypot(A, B), math.degrees(math.atan2(B, A)) % 360


def from_oklch(L, C, H):
    """The colour, with chroma lowered until it fits sRGB."""
    while True:
        A, B = C * math.cos(math.radians(H)), C * math.sin(math.radians(H))
        l = (L + 0.3963377774 * A + 0.2158037573 * B) ** 3
        m = (L - 0.1055613458 * A - 0.0638541728 * B) ** 3
        s = (L - 0.0894841775 * A - 1.2914855480 * B) ** 3
        rgb = [4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s, -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
               -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s]
        if all(-1e-4 <= v <= 1.0001 for v in rgb) or C < 0.001:
            return "#%02X%02X%02X" % tuple(round(min(255, max(0, from_lin(min(1, max(0, v)))))) for v in rgb)
        C *= 0.97


def lum(h):
    r, g, b = (to_lin(int(h[i:i + 2], 16)) for i in (1, 3, 5))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def contrast(a, b):
    x, y = sorted((lum(a), lum(b)), reverse=True)
    return (x + 0.05) / (y + 0.05)


def turned(scheme, hue):
    base_hue = oklch(FIDELITY["seed"])[2]
    out = {}
    for role, value in scheme.items():
        if role in KEEP:
            out[role] = value
            continue
        L, C, H = oklch(value)
        out[role] = from_oklch(L, C, (H - base_hue + hue) % 360)
    return out


def path_bbox(d):
    """The bounds of an SVG path: lines exactly, curves and arcs by sampling (good to a hundredth of a unit)."""
    toks = re.findall(r"[MmLlHhVvCcSsQqTtAaZz]|-?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?", d)
    pts, i, cmd = [], 0, None
    x = y = sx = sy = 0.0
    last_c = None
    def num():
        nonlocal i
        i += 1
        return float(toks[i - 1])
    def flag():
        # Arc flags may be packed ("011"); take one digit.
        nonlocal i
        t = toks[i]
        if len(t) > 1 and t[0] in "01" and not t.startswith(("0.", "1.")):
            toks[i] = t[1:]
            return float(t[0])
        i += 1
        return float(t)
    while i < len(toks):
        if re.match(r"[A-Za-z]", toks[i]):
            cmd = toks[i]; i += 1
            if cmd in "Zz":
                x, y = sx, sy; pts.append((x, y)); continue
        rel = cmd.islower(); C = cmd.upper()
        ox, oy = (x, y) if rel else (0.0, 0.0)
        if C == "M":
            x, y = ox + num(), oy + num(); sx, sy = x, y; pts.append((x, y)); cmd = "l" if rel else "L"; last_c = None
        elif C == "L":
            x, y = ox + num(), oy + num(); pts.append((x, y)); last_c = None
        elif C == "H":
            x = ox + num(); pts.append((x, y)); last_c = None
        elif C == "V":
            y = (y if rel else 0.0) + num(); pts.append((x, y)); last_c = None
        elif C in "CSQT":
            p0 = (x, y)
            if C == "C": c1 = (ox + num(), oy + num()); c2 = (ox + num(), oy + num())
            elif C == "S": c1 = (2 * x - last_c[0], 2 * y - last_c[1]) if last_c else p0; c2 = (ox + num(), oy + num())
            elif C == "Q": c1 = (ox + num(), oy + num()); c2 = None
            else: c1 = (2 * x - last_c[0], 2 * y - last_c[1]) if last_c else p0; c2 = None
            p3 = (ox + num(), oy + num())
            for k in range(1, 33):
                t = k / 32; u = 1 - t
                if c2: pts.append((u**3*p0[0] + 3*u*u*t*c1[0] + 3*u*t*t*c2[0] + t**3*p3[0], u**3*p0[1] + 3*u*u*t*c1[1] + 3*u*t*t*c2[1] + t**3*p3[1]))
                else: pts.append((u*u*p0[0] + 2*u*t*c1[0] + t*t*p3[0], u*u*p0[1] + 2*u*t*c1[1] + t*t*p3[1]))
            last_c = c2 or c1; x, y = p3
        elif C == "A":
            rx, ry, rot = abs(num()), abs(num()), num(); large, sweep = flag(), flag()
            x2, y2 = ox + num(), oy + num()
            pts.extend(arc_points(x, y, rx, ry, rot, large, sweep, x2, y2)); x, y = x2, y2; last_c = None
    xs, ys = [p[0] for p in pts], [p[1] for p in pts]
    return min(xs), min(ys), max(xs), max(ys)

def arc_points(x1, y1, rx, ry, rot, large, sweep, x2, y2):
    if rx == 0 or ry == 0: return [(x2, y2)]
    phi = math.radians(rot); cp, sp = math.cos(phi), math.sin(phi)
    dx, dy = (x1 - x2) / 2, (y1 - y2) / 2
    x1p, y1p = cp * dx + sp * dy, -sp * dx + cp * dy
    lam = x1p**2 / rx**2 + y1p**2 / ry**2
    if lam > 1: rx *= math.sqrt(lam); ry *= math.sqrt(lam)
    num_ = rx*rx*ry*ry - rx*rx*y1p*y1p - ry*ry*x1p*x1p
    co = math.sqrt(max(0, num_ / (rx*rx*y1p*y1p + ry*ry*x1p*x1p))) * (-1 if large == sweep else 1)
    cxp, cyp = co * rx * y1p / ry, -co * ry * x1p / rx
    cx, cy = cp * cxp - sp * cyp + (x1 + x2) / 2, sp * cxp + cp * cyp + (y1 + y2) / 2
    ang = lambda ux, uy, vx, vy: math.atan2(ux * vy - uy * vx, ux * vx + uy * vy)
    t1 = ang(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    dt = ang((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
    if not sweep and dt > 0: dt -= 2 * math.pi
    elif sweep and dt < 0: dt += 2 * math.pi
    out = []
    for k in range(1, 65):
        t = t1 + dt * k / 64
        out.append((cx + rx * math.cos(t) * cp - ry * math.sin(t) * sp, cy + rx * math.cos(t) * sp + ry * math.sin(t) * cp))
    return out


def fit(paths, side=108.0, glyph=None):
    """Scale and shift that give the glyph its optical size and put its middle on the centre of a `side` square."""
    boxes = [path_bbox(d) for d in paths]
    x0, y0, x1, y1 = min(b[0] for b in boxes), min(b[1] for b in boxes), max(b[2] for b in boxes), max(b[3] for b in boxes)
    w, h = x1 - x0, y1 - y0
    k = min((glyph or GLYPH_DP) / math.sqrt(w * h), MAX_DP / max(w, h)) * side / 108
    return k, side / 2 - (x0 + x1) / 2 * k, side / 2 - (y0 + y1) / 2 * k


def vector(paths, color, glyph=None):
    scale, dx, dy = fit(paths, glyph=glyph)
    body = "\n".join(f'    <path android:fillColor="{color}" android:pathData="{d}"/>' for d in paths)
    return (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="108dp" android:height="108dp" '
            f'android:viewportWidth="108" android:viewportHeight="108">\n  <group android:translateX="{dx:.3f}" android:translateY="{dy:.3f}" '
            f'android:scaleX="{scale:.4f}" android:scaleY="{scale:.4f}">\n{body}\n  </group>\n</vector>\n')


def small(paths):
    """The notification icon: the same drawing filling its square, without the launcher icon's safe margin."""
    body = "\n".join(f'    <path android:fillColor="#FFFFFFFF" android:pathData="{d}"/>' for d in paths)
    return ('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" '
            f'android:viewportWidth="24" android:viewportHeight="24">\n{body}\n</vector>\n')


def main():
    roles = list(FIDELITY["light"])
    kt = ["// Generated by brand/make_app_icons.py from brand.json \"apps\". Edit brand.json and rerun; do not edit by hand.",
          "package org.curodav.design", "", "import androidx.compose.material3.ColorScheme", "import androidx.compose.material3.darkColorScheme",
          "import androidx.compose.material3.lightColorScheme", "import androidx.compose.ui.graphics.Color", ""]
    report, svg = [], []
    for i, (key, app) in enumerate(CFG["apps"].items()):
        hue = oklch(app["seed"])[2]
        schemes = {mode: turned(FIDELITY[mode], hue) for mode in ("light", "dark")}
        for mode, fn in (("light", "lightColorScheme"), ("dark", "darkColorScheme")):
            body = ",\n    ".join(f"{r} = Color(0xFF{schemes[mode][r][1:]})" for r in roles)
            kt.append(f"internal val {app['name']}{mode.capitalize()}: ColorScheme = {fn}(\n    {body},\n)\n")
        for mode in ("light", "dark"):
            s = schemes[mode]
            worst = min(contrast(s[a], s[b]) for a, b in (("onPrimary", "primary"), ("onPrimaryContainer", "primaryContainer"), ("onSurface", "surface"),
                                                           ("onSecondaryContainer", "secondaryContainer")))
            report.append(f"<tr><td>{app['name']}</td><td>{mode}</td><td style='background:{s['primary']};color:{s['onPrimary']}'>{s['primary']}</td>"
                          f"<td style='background:{s['primaryContainer']};color:{s['onPrimaryContainer']}'>{s['primaryContainer']}</td>"
                          f"<td style='background:{s['surface']};color:{s['onSurface']}'>{s['surface']}</td><td>{worst:.1f}:1</td></tr>")
        res = ROOT.parent / "apps" / key / "src" / "main" / "res"
        x = 20 + i * 150
        if app["icon"] == "mark":
            # The Curodav mark is stroked; make_logo.py writes its launcher icon.
            subprocess.run(["python3", str(ROOT / "make_logo.py")], check=True)
            inner = (OUT / "mark.svg").read_text().split(">", 1)[1].rsplit("</svg>", 1)[0]
            m = CFG["mark"]
            k = CFG["android"]["markDiameterDp"] * 120 / 108 / (2 * m["rings"][-1] + m["stroke"])
            art = f'<g transform="translate({60 - m["center"] * k:.2f},{60 - m["center"] * k:.2f}) scale({k:.4f})">{inner}</g>'
        else:
            paths = [d for d in (ROOT / "icons" / f"{app['icon']}.txt").read_text().split("\n") if d.strip()]
            (res / "values" / "ic_launcher_background.xml").write_text(f'<?xml version="1.0" encoding="utf-8"?>\n<resources><color name="ic_launcher_background">{app["seed"]}</color></resources>\n')
            (res / "drawable" / "ic_launcher_foreground.xml").write_text(vector(paths, "#FFFFFFFF", app.get("glyphDp")))
            (res / "drawable" / "ic_launcher_monochrome.xml").write_text(vector(paths, "#FF000000", app.get("glyphDp")))
            (res / "drawable" / "ic_notification.xml").write_text(small(paths))
            k, dx, dy = fit(paths, 120, app.get("glyphDp"))
            art = f'<g transform="translate({dx:.2f},{dy:.2f}) scale({k:.4f})">' + "".join(f'<path d="{d}" fill="#fff"/>' for d in paths) + "</g>"
        svg.append(f'<g transform="translate({x},20)"><rect width="120" height="120" rx="32" fill="{app["seed"]}"/>{art}'
                   f'<text x="60" y="150" text-anchor="middle" font-family="sans-serif" font-size="15">{app["name"]}</text></g>')
    kt.append("/** Each app's own light and dark scheme, by app. */")
    kt.append("internal val AppSchemes: Map<CurodavApp, Pair<ColorScheme, ColorScheme>> = mapOf(\n" +
              ",\n".join(f"    CurodavApp.{a['name']} to ({a['name']}Light to {a['name']}Dark)" for a in CFG["apps"].values()) + ",\n)\n")
    KOTLIN.write_text("\n".join(kt))
    (OUT / "app-themes.html").write_text("<!doctype html><meta charset=utf-8><style>body{font:14px system-ui}td{padding:6px 10px}</style>"
                                         "<table><tr><th>App</th><th>Mode</th><th>primary</th><th>primaryContainer</th><th>surface</th><th>lowest contrast</th></tr>" + "".join(report) + "</table>")
    w = 20 + len(CFG["apps"]) * 150
    (OUT / "app-icons.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="180"><rect width="100%" height="100%" fill="#f4f6f3"/>{"".join(svg)}</svg>')
    subprocess.run(["rsvg-convert", str(OUT / "app-icons.svg"), "-o", str(OUT / "app-icons.png")], check=False)
    print("wrote", KOTLIN, "and", OUT / "app-icons.png")


main()

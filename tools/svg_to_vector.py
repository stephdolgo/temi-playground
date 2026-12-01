#!/usr/bin/env python3
"""
Convert the face SVGs in art/svg/ into Android vector drawables in app/src/main/res/drawable/.

Usage (from the project folder):   python3 tools/svg_to_vector.py

- Files already named face_<layer>_<name>.svg keep their name (face_mouth_smile.svg -> face_mouth_smile.xml).
- Other names are renamed with RENAME below (the names the art was first delivered with).
- Opacity in the SVG is ignored: blush, freckle and mark transparency is set in code (FaceColors.kt),
  so the art can be exported fully opaque.

Handles what Illustrator exports for this art: <path>, <circle>, <ellipse>, <line>, <rect>,
<polygon>, <polyline>, CSS classes in <style>, and translate/rotate transforms.
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "art", "svg")
DST = os.path.join(ROOT, "app", "src", "main", "res", "drawable")
SIZES = os.path.join(ROOT, "app", "src", "main", "java", "com", "example", "temitest", "face", "FaceArtSizes.kt")

# Original file name -> face naming convention (see FaceAssets.kt).
RENAME = {
    "bangs_curly": "face_hair_curly",
    "bangs_saggy": "face_hair_saggy",
    "bangs_spiky": "face_hair_spiky",
    "blush_base_circle": "face_blush_circle",
    "blush_base_oval": "face_blush_oval",
    "blush_lines_two": "face_blushlines_two",
    "blush_lines_three": "face_blushlines_three",
    "dimple_left": "face_crinkles_curve_left",   # crinkles at the outer eye corners, not cheek dimples
    "dimple_right": "face_crinkles_curve_right",
    "eye_left_closeddown": "face_eyes_closeddown_lefteye",
    "eye_right_closeddown": "face_eyes_closeddown_righteye",
    "eye_left_closedup": "face_eyes_closedup_lefteye",
    "eye_right_closedup": "face_eyes_closedup_righteye",
    "eye_left_wink": "face_eyes_wink_lefteye",
    "eye_right_wink": "face_eyes_wink_righteye",
    "eye_neutal_left": "face_eyes_neutral_left",
    "eye_neutral_left": "face_eyes_neutral_left",
    "eye_neutral_right": "face_eyes_neutral_right",
    "eye_normal_center": "face_eyes_neutral_center",
    "eye_round_center": "face_eyes_round_center",
    "eye_round_left": "face_eyes_round_left",
    "eye_round_right": "face_eyes_round_right",
    "eye_squinty_center": "face_eyes_squinty_center",
    "eye_squinty_left": "face_eyes_squinty_left",
    "eye_squinty_right": "face_eyes_squinty_right",
    "eyebrow_center_straight": "face_brows_straight",
    "eyebrow_regular_left": "face_brows_regular_left",
    "eyebrow_regular_right": "face_brows_regular_right",
    "eyebrow_surprise_left": "face_brows_surprise_left",
    "eyebrow_surprise_right": "face_brows_surprise_right",
    "freckles": "face_freckles_dots",
    "glasses_square_lopsided": "face_glasses_square",
    "mole": "face_mole_dot",
}
PREFIX_RENAME = {"mouth_": "face_mouth_", "nose_": "face_nose_"}

# Spread the separate strokes of these parts apart (gap x factor) without thickening the lines,
# e.g. blush lines, so they read as cheek marks rather than tired eye bags.
SPREAD = {}  # e.g. {"face_blushlines_two": 1.6}; blush lines keep their drawn spacing (Steph)
STROKE_MARGIN = 12  # half of the 24-unit stroke: the round cap sticks out this far

SVG_NS = "{http://www.w3.org/2000/svg}"
NUM = r"-?(?:\d+\.?\d*|\.\d+)(?:e-?\d+)?"


def target_name(stem):
    if stem.startswith("face_"):
        return stem
    if stem in RENAME:
        return RENAME[stem]
    for old, new in PREFIX_RENAME.items():
        if stem.startswith(old):
            return new + stem[len(old):]
    return None


def parse_css(text):
    """'.a, .b { fill: #fff; }' -> {'a': {'fill': '#fff'}, 'b': {...}} (later rules win)."""
    rules = {}
    for selectors, body in re.findall(r"([^{}]+)\{([^}]*)\}", text or ""):
        props = dict(
            (k.strip(), v.strip())
            for k, v in (p.split(":", 1) for p in body.split(";") if ":" in p)
        )
        for sel in selectors.split(","):
            sel = sel.strip().lstrip(".")
            rules.setdefault(sel, {}).update(props)
    return rules


def fmt(x):
    s = f"{x:.3f}".rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def shape_to_path(el):
    tag = el.tag.replace(SVG_NS, "")
    a = lambda k, d=0.0: float(el.get(k, d))
    if tag == "path":
        return el.get("d")
    if tag in ("circle", "ellipse"):
        cx, cy = a("cx"), a("cy")
        rx = a("r") if tag == "circle" else a("rx")
        ry = a("r") if tag == "circle" else a("ry")
        return (f"M{fmt(cx - rx)},{fmt(cy)} a{fmt(rx)},{fmt(ry)} 0 1,0 {fmt(2 * rx)},0 "
                f"a{fmt(rx)},{fmt(ry)} 0 1,0 {fmt(-2 * rx)},0 Z")
    if tag == "line":
        return f"M{fmt(a('x1'))},{fmt(a('y1'))} L{fmt(a('x2'))},{fmt(a('y2'))}"
    if tag == "rect":
        x, y, w, h = a("x"), a("y"), a("width"), a("height")
        return f"M{fmt(x)},{fmt(y)} h{fmt(w)} v{fmt(h)} h{fmt(-w)} Z"
    if tag in ("polygon", "polyline"):
        pts = [float(n) for n in re.findall(NUM, el.get("points", ""))]
        pairs = [f"{fmt(pts[i])},{fmt(pts[i + 1])}" for i in range(0, len(pts) - 1, 2)]
        return "M" + " L".join(pairs) + (" Z" if tag == "polygon" else "")
    return None


def transform_attrs(t):
    """Supports 'translate(x y) rotate(deg)' in that order, as Illustrator writes it."""
    if not t:
        return None
    attrs = {}
    m = re.search(rf"translate\(\s*({NUM})[ ,]+({NUM})\s*\)", t)
    if m:
        attrs["android:translateX"] = fmt(float(m.group(1)))
        attrs["android:translateY"] = fmt(float(m.group(2)))
    m = re.search(rf"rotate\(\s*({NUM})\s*\)", t)
    if m:
        attrs["android:rotation"] = fmt(float(m.group(1)))
    leftover = re.sub(rf"(translate|rotate)\([^)]*\)", "", t).strip()
    if leftover:
        raise ValueError(f"unsupported transform: {t}")
    return attrs


def color(c):
    if c is None or c == "none":
        return None
    c = c.strip()
    if re.fullmatch(r"#[0-9a-fA-F]{3}", c):
        c = "#" + "".join(ch * 2 for ch in c[1:])
    if not re.fullmatch(r"#[0-9a-fA-F]{6}", c):
        raise ValueError(f"unsupported color: {c}")
    return c.upper()


def style_of(el, css, inherited):
    style = dict(inherited)
    for cls in (el.get("class") or "").split():
        style.update(css.get(cls, {}))
    for k in ("fill", "stroke", "stroke-width", "stroke-linecap", "stroke-linejoin", "stroke-miterlimit"):
        if el.get(k):
            style[k] = el.get(k)
    return style


def path_xml(d, style, indent):
    fill = color(style.get("fill", "#000000"))  # SVG default fill is black
    stroke = color(style.get("stroke"))
    attrs = [f'android:pathData="{d}"']
    if fill:
        attrs.append(f'android:fillColor="{fill}"')
    if stroke:
        attrs.append(f'android:strokeColor="{stroke}"')
        attrs.append(f'android:strokeWidth="{fmt(float(style.get("stroke-width", "1").replace("px", "")))}"')
        if style.get("stroke-linecap"):
            attrs.append(f'android:strokeLineCap="{style["stroke-linecap"]}"')
        if style.get("stroke-linejoin"):
            attrs.append(f'android:strokeLineJoin="{style["stroke-linejoin"]}"')
        if style.get("stroke-miterlimit"):
            attrs.append(f'android:strokeMiterLimit="{fmt(float(style["stroke-miterlimit"]))}"')
    pad = " " * indent
    return f"{pad}<path\n" + "".join(f"{pad}    {a}\n" for a in attrs[:-1]) + f"{pad}    {attrs[-1]} />\n"


def walk(el, css, inherited, indent, out):
    for child in el:
        tag = child.tag.replace(SVG_NS, "")
        if tag in ("defs", "style", "title", "desc"):
            continue
        style = style_of(child, css, inherited)
        group = transform_attrs(child.get("transform"))
        inner = indent + 4 if group else indent
        body = []
        if tag == "g":
            walk(child, css, style, inner, body)
        else:
            d = shape_to_path(child)
            if d is None:
                raise ValueError(f"unsupported element <{tag}>")
            body.append(path_xml(d, style, inner))
        if group:
            pad = " " * indent
            attrs = " ".join(f'{k}="{v}"' for k, v in group.items())
            out.append(f"{pad}<group {attrs}>\n" + "".join(body) + f"{pad}</group>\n")
        else:
            out.extend(body)


def write_sizes(sizes):
    """Art sizes (viewBox) for every converted part, so the layout can stack parts with gaps."""
    lines = "".join(f'    "{n}" to ({fmt(w)}f to {fmt(h)}f),\n' for n, (w, h) in sorted(sizes.items()))
    with open(SIZES, "w") as f:
        f.write(
            "package com.example.temitest.face\n\n"
            "// Generated by tools/svg_to_vector.py. Don't edit: re-run the script after changing art.\n\n"
            "/** Art size (width to height, in art units) of every face part, by drawable name. */\n"
            "val FACE_ART_SIZES: Map<String, Pair<Float, Float>> = mapOf(\n" + lines + ")\n"
        )


def spread_lines(root, factor):
    """Move <line> elements apart horizontally by [factor]; returns the extra width needed."""
    for el in root.iter(SVG_NS + "line"):
        for k in ("x1", "x2"):
            x = float(el.get(k))
            el.set(k, fmt(STROKE_MARGIN + (x - STROKE_MARGIN) * factor))


def convert(svg_path, spread=None):
    root = ET.parse(svg_path).getroot()
    vb = [float(n) for n in re.findall(NUM, root.get("viewBox", ""))]
    if len(vb) != 4 or vb[0] != 0 or vb[1] != 0:
        raise ValueError("needs viewBox='0 0 w h'")
    w, h = vb[2], vb[3]
    if spread:
        spread_lines(root, spread)
        w = STROKE_MARGIN * 2 + (w - STROKE_MARGIN * 2) * spread
    css = parse_css("".join(s.text or "" for s in root.iter(SVG_NS + "style")))
    body = []
    walk(root, css, {}, 4, body)
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- Generated by tools/svg_to_vector.py from art/svg. Edit the SVG and re-run instead. -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{fmt(w)}dp"\n    android:height="{fmt(h)}dp"\n'
        f'    android:viewportWidth="{fmt(w)}"\n    android:viewportHeight="{fmt(h)}">\n'
        + "".join(body)
        + "</vector>\n"
    ), (w, h)


def main():
    ok, failed = 0, 0
    sizes = {}
    for fname in sorted(os.listdir(SRC)):
        if not fname.endswith(".svg"):
            continue
        stem = fname[:-4]
        name = target_name(stem)
        if not name:
            print(f"SKIP  {fname}: no face_ name (rename it or add it to RENAME)")
            failed += 1
            continue
        try:
            xml, size = convert(os.path.join(SRC, fname), SPREAD.get(name))
            sizes[name] = size
        except Exception as e:  # report and keep going
            print(f"FAIL  {fname}: {e}")
            failed += 1
            continue
        with open(os.path.join(DST, name + ".xml"), "w") as f:
            f.write(xml)
        print(f"ok    {fname:32} -> {name}.xml")
        ok += 1
    write_sizes(sizes)
    print(f"\n{ok} converted, {failed} problems; sizes written to FaceArtSizes.kt")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()

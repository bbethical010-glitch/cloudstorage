#!/usr/bin/env python3

def relative_luminance(hex_color):
    hex_color = hex_color.lstrip('#')
    r = int(hex_color[0:2], 16) / 255.0
    g = int(hex_color[2:4], 16) / 255.0
    b = int(hex_color[4:6], 16) / 255.0

    def cal_c(c):
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4

    r_c = cal_c(r)
    g_c = cal_c(g)
    b_c = cal_c(b)

    return 0.2126 * r_c + 0.7152 * g_c + 0.0722 * b_c

def contrast_ratio(hex1, hex2):
    l1 = relative_luminance(hex1)
    l2 = relative_luminance(hex2)
    lighter = max(l1, l2)
    darker = min(l1, l2)
    return (lighter + 0.05) / (darker + 0.05)

colors = {
    "Sky Crayon": "#6FC2FF",
    "Charcoal Ink": "#383838",
    "Frost White": "#FFFFFF",
    "Cream Paper": "#F4EFEA",
    "Chalk Gray": "#F8F8F7",
    "Pencil Gray": "#A1A1A1",
    "Coral Sketch": "#F38E84",
    "Slate 900 / Black": "#0F172A"
}

pairs_to_test = [
    ("Sky Crayon", "Charcoal Ink", "Primary CTA text (button.tsx, PreviewModal.tsx)"),
    ("Sky Crayon", "Frost White", "Legacy / Badge text (badge.tsx, WebConsole.tsx line 1530 & 1966)"),
    ("Sky Crayon", "Slate 900 / Black", "Alternative dark text"),
    ("Cream Paper", "Charcoal Ink", "NodeOfflineOverlay background & text"),
    ("Coral Sketch", "Frost White", "Destructive button text"),
    ("Coral Sketch", "Charcoal Ink", "Destructive button alternative text"),
]

print("=== WCAG 2.1 CONTRAST RATIO ANALYSIS ===")
for c1_name, c2_name, context in pairs_to_test:
    c1_hex = colors[c1_name]
    c2_hex = colors[c2_name]
    cr = contrast_ratio(c1_hex, c2_hex)
    aa_normal = "PASS" if cr >= 4.5 else "FAIL"
    aa_large = "PASS" if cr >= 3.0 else "FAIL"
    aaa_normal = "PASS" if cr >= 7.0 else "FAIL"
    aaa_large = "PASS" if cr >= 4.5 else "FAIL"
    print(f"Pair: [{c1_name} ({c1_hex}) vs {c2_name} ({c2_hex})]")
    print(f"  Context: {context}")
    print(f"  Ratio: {cr:.2f}:1")
    print(f"  WCAG AA Normal (>=4.5): {aa_normal}")
    print(f"  WCAG AA Large (>=3.0):  {aa_large}")
    print(f"  WCAG AAA Normal (>=7.0): {aaa_normal}")
    print(f"  WCAG AAA Large (>=4.5): {aaa_large}")
    print("-" * 50)

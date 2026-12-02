#!/usr/bin/env python3
"""WCAG contrast checker for colour pairs. Exits 1 if any pair is below the minimum.

Usage: contrast.py [--min 4.5] FG:BG [FG:BG ...]
Colours are #rgb or #rrggbb. A pair may name a translucent foreground or background layer with
an overlay, written FG:BG+OVERLAY@ALPHA, for example  #f0f5fd:#2d5a98+#ffffff@0.08  which checks FG
against BG after a white layer at 8% opacity is put over it (a frosted card on a gradient).
Use 4.5 for body text, 3 for large text (18 pt, or 14 pt bold) and for borders and icons that carry meaning.
"""
import re
import sys


def parse(h):
    h = h.strip().lstrip('#')
    if len(h) == 3:
        h = ''.join(c * 2 for c in h)
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def lum(rgb):
    c = [x / 255 for x in rgb]
    c = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in c]
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


def ratio(a, b):
    x, y = lum(a), lum(b)
    return (max(x, y) + 0.05) / (min(x, y) + 0.05)


def background(spec):
    m = re.match(r'^(#?[0-9a-fA-F]{3,6})(?:\+(#?[0-9a-fA-F]{3,6})@([0-9.]+))?$', spec)
    if not m:
        raise SystemExit('cannot parse background: ' + spec)
    base = parse(m.group(1))
    if m.group(2):
        over, a = parse(m.group(2)), float(m.group(3))
        base = tuple(round(over[i] * a + base[i] * (1 - a)) for i in range(3))
    return base


def main(argv):
    minimum = 4.5
    if argv[:1] == ['--min']:
        minimum, argv = float(argv[1]), argv[2:]
    if not argv:
        print(__doc__); return 2
    failed = 0
    for pair in argv:
        fg, bg = pair.split(':', 1)
        r = ratio(parse(fg), background(bg))
        ok = r >= minimum
        failed += not ok
        print('%s  %5.2f  %s' % ('PASS' if ok else 'FAIL', r, pair))
    print('all pairs pass %.1f:1' % minimum if not failed else '%d pair(s) below %.1f:1' % (failed, minimum))
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))

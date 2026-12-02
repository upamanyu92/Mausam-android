#!/usr/bin/env python3
"""Edit one entry of an Android SharedPreferences XML file.

Usage: setpref.py FILE NAME TYPE VALUE   (TYPE: int | string; an empty VALUE removes the entry)
"""
import re
import sys

path, name, kind, value = sys.argv[1:5]
text = open(path, encoding="utf-8").read()
text = re.sub(r'\s*<(?:int|string|boolean|long|float) name="%s"(?:[^>]*/>|[^>]*>.*?</string>)' % re.escape(name), "", text, flags=re.S)
if value != "":
    entry = '<int name="%s" value="%s" />' % (name, value) if kind == "int" else '<string name="%s">%s</string>' % (name, value)
    text = text.replace("</map>", "    " + entry + "\n</map>")
open(path, "w", encoding="utf-8").write(text)

#!/usr/bin/env python3
"""Finds calls in the core module that the oldest supported Android doesn't have.

Lint looks only at the app module, and the tests run on a newer Java, so such a call would only show as a crash on
an old phone. Run it after the classes were built: python3 tools/check-android-12.py
"""
import glob
import os
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
CLASSES = os.path.join(ROOT, "core/build/classes/kotlin/main")
OLDEST = int(re.search(r'minSdk = "(\d+)"', open(os.path.join(ROOT, "gradle/libs.versions.toml")).read()).group(1))


def number(text, otherwise=1):
    return int(float(text)) if text else otherwise


def read_android():
    """By class: since when it is there, its methods, and what it is made of."""
    sdk = os.environ.get("ANDROID_HOME") or os.path.expanduser("~/android")
    lists = sorted(glob.glob(os.path.join(sdk, "platforms/*/data/api-versions.xml")))
    if not lists:
        sys.exit("No Android SDK found. Set ANDROID_HOME.")
    known = {}
    for one in ET.parse(lists[-1]).getroot().iter("class"):
        since = number(one.get("since"))
        methods = {method.get("name"): number(method.get("since"), since) for method in one.iter("method")}
        known[one.get("name")] = since, methods, [parent.get("name") for kind in ("extends", "implements") for parent in one.iter(kind)]
    return known


def since(known, name, method):
    """The first Android with this method, in the class or what it inherits from. None when nobody knows."""
    if name not in known:
        return None
    first, methods, parents = known[name]
    found = [max(first, methods[method])] if method in methods else []
    found += [one for one in (since(known, parent, method) for parent in parents) if one]
    return min(found) if found else None


def main():
    classes = glob.glob(CLASSES + "/**/*.class", recursive=True)
    if not classes:
        sys.exit("Build the core module first.")
    known, problems = read_android(), set()
    for start in range(0, len(classes), 200):
        text = subprocess.run(["javap", "-c", "-p", *classes[start:start + 200]], capture_output=True, text=True, check=True).stdout
        where = ""
        for line in text.splitlines():
            if re.match(r"\S.*(class|interface) ", line):
                where = re.search(r"(?:class|interface) ([\w.$]+)", line).group(1)
            call = re.search(r'// (?:Interface)?Method ([\w/$]+)\."?([\w<>$]+)"?:(\S+)', line)
            if call and call.group(1) in known:
                first = since(known, call.group(1), call.group(2) + call.group(3))
                if first is None or first > OLDEST:
                    problems.add(f"{where}: {call.group(1)}.{call.group(2)} needs API {first or 'of no Android'}")
    print("\n".join(sorted(problems)) or f"Every call is there since API {OLDEST}.")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())

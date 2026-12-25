"""Makes core/src/main/resources/countries.bin, the borders of all countries, for `Countries.kt`.

    npm pack world-atlas@2.0.2 && tar xzf world-atlas-2.0.2.tgz && pip install pycountry
    python3 tools/make_countries.py package/countries-10m.json core/src/main/resources/countries.bin

The data is Natural Earth 1:10m, which is in the public domain. Numbers are written as in Protocol
Buffers, seven bits in each byte. A line keeps its two ends, so neighbours still share their border.
"""

import json
import sys

import pycountry

# Without a number in the data. The rest are reefs, or bases in another country.
OTHERS = {
    "Kosovo": "XK", "N. Cyprus": "CY", "Cyprus U.N. Buffer Zone": "CY", "Dhekelia": "CY", "Akrotiri": "CY",
    "Somaliland": "SO", "Siachen Glacier": "IN", "Baikonur": "KZ", "USNB Guantanamo Bay": "CU",
}
STEPS = 1000  # For one degree, so a step is about 100 m.
BORDER, COAST = 0.003, 0.01  # How far a simpler line may be away, in degrees.


def simpler(points, tolerance):
    """Douglas and Peucker."""
    keep = {0, len(points) - 1}
    todo = [(0, len(points) - 1)]
    while todo:
        first, last = todo.pop()
        (ax, ay), (bx, by) = points[first], points[last]
        dx, dy = bx - ax, by - ay
        length = dx * dx + dy * dy
        worst, at = 0.0, None
        for i in range(first + 1, last):
            x, y = points[i]
            t = max(0.0, min(1.0, ((x - ax) * dx + (y - ay) * dy) / length)) if length else 0.0
            away = (x - ax - t * dx) ** 2 + (y - ay - t * dy) ** 2
            if away > worst:
                worst, at = away, i
        if worst > tolerance * tolerance:
            keep.add(at)
            todo += [(first, at), (at, last)]
    return [points[i] for i in sorted(keep)]


def main(source, target):
    world = json.load(open(source))
    sx, sy = world["transform"]["scale"]
    tx, ty = world["transform"]["translate"]
    lines = []
    for arc in world["arcs"]:
        x = y = 0
        line = []
        for dx, dy in arc:
            x, y = x + dx, y + dy
            line.append((x * sx + tx, y * sy + ty))
        lines.append(line)

    countries = {}
    for shape in world["objects"]["countries"]["geometries"]:
        known = pycountry.countries.get(numeric=str(shape.get("id")))
        code = known.alpha_2 if known else OTHERS.get(shape["properties"]["name"])
        if code is None or not shape.get("arcs"):
            continue
        polygons = shape["arcs"] if shape["type"] == "MultiPolygon" else [shape["arcs"]]
        for ring in (ring for polygon in polygons for ring in polygon):
            for arc in ring:
                # A line that is there twice lies inside the country.
                countries.setdefault(code, set()).symmetric_difference_update({arc if arc >= 0 else ~arc})

    used = {}
    for code, arcs in countries.items():
        for arc in arcs:
            used.setdefault(arc, []).append(code)
    order = {arc: number for number, arc in enumerate(sorted(used))}

    out = bytearray()

    def number(value):
        while value > 127:
            out.append(value & 127 | 128)
            value >>= 7
        out.append(value)

    def signed(value):
        number(value * 2 if value >= 0 else -value * 2 - 1)

    number(len(order))
    points = 0
    for arc in order:
        tolerance = BORDER if len(used[arc]) > 1 else COAST
        line = simpler(lines[arc], tolerance)
        while len(line) < 4 and lines[arc][0] == lines[arc][-1] and tolerance > 1e-5:
            tolerance /= 2  # A small island stays an island.
            line = simpler(lines[arc], tolerance)
        steps = [(round(x * STEPS), round(y * STEPS)) for x, y in line]
        steps = [p for i, p in enumerate(steps) if i == 0 or p != steps[i - 1]]
        points += len(steps)
        number(len(steps))
        x = y = 0
        for px, py in steps:
            signed(px - x)
            signed(py - y)
            x, y = px, py
    number(len(countries))
    for code in sorted(countries):
        out += code.encode()
        arcs = sorted(order[arc] for arc in countries[code])
        number(len(arcs))
        before = 0
        for arc in arcs:
            number(arc - before)
            before = arc
    open(target, "wb").write(out)
    print(f"{len(countries)} countries, {points} points, {len(out)} bytes")


main(*sys.argv[1:])

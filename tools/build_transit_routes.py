#!/usr/bin/env python3
"""Builds app/src/main/assets/transit_routes.json from the GTFS timetables on data.gov.my.

The live vehicle feeds carry only route codes. This file adds each route's name, colour and
line on the map, so the app does not have to download the timetables, which take up to 5 MB
per network. Run it again when bus routes change:

    python3 tools/build_transit_routes.py [folder with already downloaded zips]

Data: data.gov.my, CC BY 4.0.
"""
import collections
import csv
import io
import json
import math
import os
import re
import sys
import time
import urllib.request
import zipfile

BASE = "https://api.data.gov.my/gtfs-static/"
OUT = os.path.join(os.path.dirname(__file__), "../app/src/main/assets/transit_routes.json")
NETWORKS = {
    "rapid-kl": "prasarana/?category=rapid-bus-kl",
    "mrt-feeder": "prasarana/?category=rapid-bus-mrtfeeder",
    "rapid-penang": "prasarana/?category=rapid-bus-penang",
    "mybas-johor": "mybas-johor/",
    "mybas-melaka": "mybas-melaka/",
    "mybas-seremban-a": "mybas-seremban-a/",
    "mybas-seremban-b": "mybas-seremban-b/",
    "mybas-ipoh": "mybas-ipoh/",
    "mybas-kangar": "mybas-kangar/",
    "mybas-alor-setar": "mybas-alor-setar/",
    "mybas-kota-bharu": "mybas-kota-bharu/",
    "mybas-kuala-terengganu": "mybas-kuala-terengganu/",
    "mybas-kuching": "mybas-kuching/",
}
KEEP_CAPS = {"KL", "JB", "LRT", "MRT", "BRT", "KTM", "KLIA", "KLCC", "UITM", "USIM", "UKM", "UPM", "UM", "UTM", "USM", "UNIMAP", "UUM",
             "MITC", "AEON", "RTC", "USJ", "SS", "PJ", "IOI", "TBS", "II", "III", "IV", "PPR", "HKL", "UTC", "PWTC", "CIQ", "MBKT"}


def load(name, path, folder):
    local = os.path.join(folder, name + ".zip") if folder else None
    if local and os.path.exists(local):
        return zipfile.ZipFile(local)
    time.sleep(16)  # The service allows four timetable downloads a minute.
    with urllib.request.urlopen(BASE + path, timeout=120) as answer:
        return zipfile.ZipFile(io.BytesIO(answer.read()))


def rows(archive, name):
    if name not in archive.namelist():
        return
    yield from csv.DictReader(io.TextIOWrapper(archive.open(name), "utf-8-sig"))


def tidy(text):
    """Operators write names in capitals; keep those only for abbreviations."""
    text = re.sub(r"\s*[~]\s*|\s+-\s*|\s*-\s+", " – ", (text or "").strip())
    text = re.sub(r"\s+", " ", text)
    letters = [c for c in text if c.isalpha()]
    if sum(c.isupper() for c in letters) < 0.8 * len(letters):
        return text

    def word(match):
        w = match.group(0)
        if w in KEEP_CAPS:
            return {"UITM": "UiTM", "UNIMAP": "UniMAP"}.get(w, w)
        return w.lower() if w == "VIA" else w.capitalize()

    return re.sub(r"\b[A-Z]+\b", word, text)


def simplify(points, tolerance):
    """Douglas-Peucker on metres."""
    if len(points) < 3:
        return points
    k = math.cos(math.radians(points[0][0])) * 111_320
    flat = [(lon * k, lat * 110_540) for lat, lon in points]
    keep = {0, len(points) - 1}
    stack = [(0, len(points) - 1)]
    while stack:
        a, b = stack.pop()
        (ax, ay), (bx, by) = flat[a], flat[b]
        dx, dy = bx - ax, by - ay
        length = dx * dx + dy * dy
        worst, index = 0, None
        for i in range(a + 1, b):
            px, py = flat[i]
            t = 0 if length == 0 else max(0, min(1, ((px - ax) * dx + (py - ay) * dy) / length))
            d = (px - ax - t * dx) ** 2 + (py - ay - t * dy) ** 2
            if d > worst:
                worst, index = d, i
        if index is not None and worst > tolerance ** 2:
            keep.add(index)
            stack += [(a, index), (index, b)]
    return [points[i] for i in sorted(keep)]


def encode(points):
    """Google's encoded polyline format, five decimals."""
    out, last = [], [0, 0]
    for point in points:
        for axis in (0, 1):
            value = round(point[axis] * 1e5)
            delta, last[axis] = value - last[axis], value
            delta = ~(delta << 1) if delta < 0 else delta << 1
            while delta >= 0x20:
                out.append(chr((0x20 | (delta & 0x1F)) + 63))
                delta >>= 5
            out.append(chr(delta + 63))
    return "".join(out)


def build(name, archive):
    trips = list(rows(archive, "trips.txt"))
    shape_use, headsigns, prefixes = (collections.defaultdict(collections.Counter) for _ in range(3))
    for trip in trips:
        route = trip["route_id"]
        if trip.get("shape_id"):
            shape_use[route][(trip.get("direction_id", ""), trip["shape_id"])] += 1
        if (trip.get("trip_headsign") or "").strip():
            headsigns[route][trip["trip_headsign"].strip()] += 1
        prefixes[trip["trip_id"].split("_")[0]][route] += 1

    wanted, by_route = set(), {}
    for route, uses in shape_use.items():
        best = {}
        for (direction, shape), _ in uses.most_common():
            best.setdefault(direction, shape)
        by_route[route] = list(dict.fromkeys(best.values()))
        wanted.update(by_route[route])

    shapes = collections.defaultdict(list)
    for p in rows(archive, "shapes.txt"):
        if p["shape_id"] in wanted:
            shapes[p["shape_id"]].append((float(p["shape_pt_sequence"]), float(p["shape_pt_lat"]), float(p["shape_pt_lon"])))
    lines = {k: encode(simplify([(a, b) for _, a, b in sorted(v)], 25)) for k, v in shapes.items()}

    # Feeds without route ids still name the trip; its first part belongs to one route.
    trip_keys = collections.defaultdict(list)
    for prefix, owners in prefixes.items():
        if len(owners) == 1 and prefix.isdigit() and name.startswith("mybas") and name not in ("mybas-johor", "mybas-melaka"):
            trip_keys[next(iter(owners))].append(prefix)

    routes = []
    for r in rows(archive, "routes.txt"):
        rid = r["route_id"]
        short, long = (r.get("route_short_name") or "").strip(), (r.get("route_long_name") or "").strip()
        code = short if short and len(short) <= 6 else (long if long and len(long) <= 6 else rid)
        title = next((x for x in (long, short) if len(x) > 6), "") or next(iter(headsigns[rid] and [headsigns[rid].most_common(1)[0][0]]), "")
        entry = {"c": code, "t": tidy(title) if title != code else ""}
        ids = sorted({rid, long, short} - {""} if name in ("mrt-feeder", "rapid-penang") else {rid})
        if ids != [code]:
            entry["i"] = ids
        if trip_keys[rid]:
            entry["p"] = trip_keys[rid]
        entry["s"] = list(dict.fromkeys(lines[s] for s in by_route.get(rid, []) if s in lines))
        routes.append(entry)

    stops = [(float(s["stop_lat"]), float(s["stop_lon"])) for s in rows(archive, "stops.txt") if s.get("stop_lat") and s.get("stop_lon")]
    lat, lon = sorted(a for a, _ in stops), sorted(b for _, b in stops)
    cut = len(stops) // 50  # A few stops are misplaced by hundreds of kilometres.
    box = [round(x, 3) for x in (lat[cut], lon[cut], lat[-1 - cut], lon[-1 - cut])]
    return {"box": box, "routes": routes}


def main():
    folder = sys.argv[1] if len(sys.argv) > 1 else None
    csv.field_size_limit(10 ** 8)
    result = {name: build(name, load(name, path, folder)) for name, path in NETWORKS.items()}
    with open(OUT, "w", encoding="utf-8") as out:
        json.dump(result, out, ensure_ascii=False, separators=(",", ":"))
    for name, network in result.items():
        print(f"{name}: {len(network['routes'])} routes, box {network['box']}")
    print(f"{os.path.getsize(OUT) / 1024:.0f} KB")


if __name__ == "__main__":
    main()

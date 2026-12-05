#!/usr/bin/env python3
"""Build a standalone ODbL height-check extract. Requires Python osmium."""
import argparse
import math
import re
import sys
from decimal import Decimal, ROUND_FLOOR
from pathlib import Path
import osmium

MOTOR = set("motorway motorway_link trunk trunk_link primary primary_link secondary secondary_link tertiary tertiary_link unclassified residential living_street service road track".split())

def height_inches(raw):
    if not raw:
        return None
    value = raw.strip().lower().replace("′", "'").replace("″", '"')
    feet = re.fullmatch(r"""(\d+(?:\.\d+)?)\s*(?:'|ft|feet|foot)\s*(?:(\d+(?:\.\d+)?)\s*(?:"|in|inches)?)?""", value)
    metric = re.fullmatch(r"(\d+(?:\.\d+)?)\s*(?:m|meter|metre)?", value)
    if feet:
        inch = Decimal(feet[1]) * 12 + Decimal(feet[2] or '0')
    elif metric:
        inch = Decimal(metric[1]) / Decimal('0.0254')
    else:
        return None
    n = int(inch.to_integral_value(rounding=ROUND_FLOOR))
    return n if 36 <= n <= 192 else None

def limit(tags):
    values = [height_inches(tags.get(key)) for key in ("maxheight", "maxheight:physical")]
    return min((n for n in values if n is not None), default=None)

def point(node):
    return (node.location.lat, node.location.lon) if node.location.valid() else None

def approach(center, neighbor):
    if not neighbor or center == neighbor:
        return None
    lat, lon = center
    a, b = neighbor
    length = math.hypot((a-lat)*111195, (b-lon)*111195*math.cos(math.radians(lat)))
    t = min(1, 22/length)
    return (lat+(a-lat)*t, lon+(b-lon)*t)

class Heights(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.nodes = {}
        self.rows = set()

    def node(self, node):
        inches = limit(node.tags)
        if inches:
            self.nodes[node.id] = inches

    def way(self, way):
        if way.tags.get("highway") not in MOTOR or len(way.nodes) < 2:
            return
        label = way.tags.get("name") or way.tags.get("ref") or "Unnamed road"
        label = " ".join(label.split())[:100].replace("|", "/")
        inches = limit(way.tags)
        if inches:
            coords = [point(n) for n in way.nodes]
            if all(coords):
                self.rows.add((f"w{way.id}", inches, label, tuple(coords)))
        if not any(n.ref in self.nodes for n in way.nodes):
            return
        for index, n in enumerate(way.nodes):
            height = self.nodes.get(n.ref)
            if not height:
                continue
            center = point(n)
            if not center:
                continue
            before = approach(center, point(way.nodes[index-1])) if index else None
            after = approach(center, point(way.nodes[index+1])) if index+1 < len(way.nodes) else None
            coords = tuple(p for p in (before, center, after) if p)
            if len(coords) > 1:
                self.rows.add((f"n{n.ref}", height, label, coords))

def main():
    cli = argparse.ArgumentParser()
    cli.add_argument("pbf")
    cli.add_argument("output")
    cli.add_argument("--date", required=True, help="Extract date as YYYY-MM-DD")
    a = cli.parse_args()
    if not re.fullmatch(r"\d{4}-\d\d-\d\d", a.date):
        cli.error("Expected YYYY-MM-DD")
    handler = Heights()
    handler.apply_file(a.pbf, locations=True)
    if not handler.rows:
        sys.exit("No height restrictions extracted")
    with Path(a.output).open("w", encoding="utf-8", newline="\n") as output:
        output.write(f"# pa-height-v1\t{a.date}\t© OpenStreetMap contributors · ODbL 1.0\n")
        for osm_id, inches, label, coords in sorted(handler.rows):
            geometry = ";".join(f"{lat:.6f},{lon:.6f}" for lat, lon in coords)
            output.write(f"{osm_id}\t{inches}\t{label}\t{geometry}\n")
    print(f"Exported {len(handler.rows)} mapped height records.")

if __name__ == "__main__":
    main()

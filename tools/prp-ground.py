"""Close the ground-floor cutaways in the survey PRP mesh. Coordinates in metres."""
import gzip
import json
import math
import struct
from collections import defaultdict
import sys
from pathlib import Path

from shapely import get_parts, union_all
from shapely.geometry import LineString, MultiPoint, Polygon, box
from shapely.geometry.polygon import orient
from shapely.ops import nearest_points

data = json.loads((Path(sys.argv[1]) / 'campus.json').read_text(encoding='utf8'))
unit = next(u for u in data['units'] if u['id'] == 'B099')
lon, lat = unit['origin']
bounds = box(-120, -140, 120, 160)


def xy(point):
    return (point[0] - lon) * 108480, (point[1] - lat) * 111300


def corridor(key, radius):
    # Reproduce the rectangular cuts and end extensions in the survey generator.
    shapes = []
    for path in data[key]:
        pts = list(map(xy, path))
        for a, b in zip(pts, pts[1:]):
            line = LineString([a, b])
            if line.length < .03 or not bounds.intersects(line):
                continue
            d = radius * .75 / line.length
            ends = [(x + (x-u)*d, y + (y-v)*d) for (x, y), (u, v) in [(a, b), (b, a)]]
            shapes.append(LineString(ends).buffer(radius, cap_style='flat'))
    return union_all(shapes)


# Only service lanes cross these wings. Leave clearance beyond each paved edge.
road = corridor('roads', 2.28)
walk = corridor('paths', 1.12)
clear = road.union(walk)
old_road = corridor('roads', 3.83)
old_walk = corridor('paths', 1.28)
faces = []
stone, base, frame, glass = (217, 213, 202), (161, 157, 148), (99, 104, 112), (54, 68, 81)


def panel(a, b, bottom, top, color):
    length = math.dist(a, b)
    if length < .012:
        return
    # Match the static southwest lighting used for the rest of the model.
    sun = max(0, (.436*(b[0]-a[0]) - .453*(b[1]-a[1])) / length)
    rgb = [round(v*(.62 + .57*sun)**.455) for v in color]
    faces.append([a, b, bottom, top, rgb])


def edges(poly):
    for ring in [poly.exterior, *poly.interiors]:
        yield from zip(ring.coords, list(ring.coords)[1:])


def segments(shape):
    for line in get_parts(shape):
        if line.geom_type == 'LineString':
            yield from zip(line.coords, list(line.coords)[1:])


def pier(x, y, height):
    foot = box(x-.29, y-.29, x+.29, y+.29)
    if foot.intersects(clear):
        return
    for a, b in edges(foot):
        panel(a, b, 0, .35, base)
        panel(a, b, .35, height, stone)


cut_zone = old_road.union(old_walk).buffer(.32)
for u in data['units']:
    if u.get('parent') != 'B099' or u['source'] in ('prp-entry', 'prp-annex'):
        continue
    wing = orient(Polygon(list(map(xy, u['block']))))
    # A continuous inset envelope closes the sides and backs of the cut bays.
    # Where a route passes underneath, its edges become the arcade's inner walls.
    core = wing.buffer(-.16, join_style='mitre').difference(clear)
    for poly in get_parts(core):
        if poly.area < .5:
            continue
        for a, b in edges(orient(poly)):
            for p, q in segments(LineString([a, b]).intersection(cut_zone)):
                length = math.dist(p, q)
                panel(p, q, 0, .5, base)
                panel(p, q, .5, .88, stone)
                panel(p, q, .88, 2.62, glass)
                panel(p, q, 2.62, 2.86, frame)
                panel(p, q, 2.86, 4.32, stone)
                if length > 1:
                    count = math.ceil(length / 2.6)
                    for i in range(count):
                        x, y = LineString([p, q]).interpolate((i+.5)/count, normalized=True).coords[0]
                        for v, w in edges(box(x-.095, y-.095, x+.095, y+.095)):
                            panel(v, w, .48, 2.94, frame)

    # Tie the cut ends back to the facade. Keep the full clear height at crossings.
    for a, b in edges(wing):
        edge = LineString([a, b])
        for opening, height in [(old_road, 4.22), (old_walk.difference(old_road), 2.72)]:
            for p, q in segments(edge.intersection(opening)):
                length = math.dist(p, q)
                if length < .02:
                    continue
                dx, dy = .06*(q[1]-p[1])/length, .06*(p[0]-q[0])/length
                panel((p[0]+dx, p[1]+dy), (q[0]+dx, q[1]+dy), height, height+.24, stone)
                span = LineString([p, q])
                count = max(1, math.ceil(span.length / 4.4))
                for i in range(count+1):
                    point = span.interpolate(i/count, normalized=True)
                    pier(point.x, point.y, height+.04)


raw = gzip.decompress((Path(sys.argv[1])/'B099.bin.gz').read_bytes())
nv, ni = struct.unpack_from('<II', raw)
vertices = [(x/160, -z/160, y/160) for x, y, z in struct.iter_unpack('<hhh10x', raw[12:12+16*nv])]
indices = struct.unpack_from(f'<{ni}I', raw, 12+16*nv)
parents = {}
def root(v):
    while parents[v] != v:
        parents[v] = parents[parents[v]]
        v = parents[v]
    return v

slabs = []
for j in range(0, ni, 3):
    a, b, c = (vertices[k] for k in indices[j:j+3])
    for v in (a, b, c):
        parents.setdefault(v, v)
    parents[root(b)] = parents[root(c)] = root(a)
    if a[2] == b[2] == c[2] == 7.46875:
        slabs.append(Polygon([a[:2], b[:2], c[:2]]))
groups = defaultdict(list)
for v in parents:
    groups[root(v)].append(v)
# Use the original cap and profile, moving only severed columns. The upper
# ends must still sit under the deck they support, outside the traffic lane.
deck = union_all(slabs).buffer(-.18)
usable = deck.difference(clear.buffer(.46))
moves = set()
for key, group in groups.items():
    high = max(p[2] for p in group)
    if high not in (7.5, 7.48125, 29.85) or not any(v[2] == 4.21875 for v in group):
        continue
    cap = MultiPoint([v[:2] for v in group]).convex_hull
    if cap.area >= .6:  # Main wall with a passage, handled above
        continue
    center = cap.centroid
    target = usable if high < 8 else clear.buffer(.46).difference(clear.buffer(.4))
    if high > 8 and center.distance(clear) >= .46:
        target = center
    position = nearest_points(center, target)[1]
    assert center.distance(position) < 3, 'Column moved beyond its supporting slab'
    # Extrude the cap again so even partly clipped posts have a full base.
    dx, dy = position.x-center.x, position.y-center.y
    for a, b in edges(orient(cap)):
        p, q = (a[0]+dx, a[1]+dy), (b[0]+dx, b[1]+dy)
        panel(p, q, 0, high, stone)
    moves.add(key)
remove = [i for i, v in enumerate(vertices) if root(v) in moves]
json.dump(dict(panels=faces, remove=remove), sys.stdout)

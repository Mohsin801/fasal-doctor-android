"""Builds app/src/main/assets/pk_districts.geojson from geoBoundaries (gbOpen, PAK).

Input (download from https://github.com/wmgeolab/geoBoundaries, releaseData/gbOpen/PAK/):
  ADM2/geoBoundaries-PAK-ADM2_simplified.geojson   districts (126, "Districts", Public Domain)
  ADM1/geoBoundaries-PAK-ADM1_simplified.geojson   provinces (7), used only to find each district's province

ADM3 is tehsils (554), so ADM2 is the district level.

Output: one feature per district with only {code, name, name_ur, province}. Coordinates are rounded to
4 decimals (about 11 m), which is far finer than the simplified outlines. The codes (PK001...)
are sorted by province, then name. They are stored in Firestore (outbreak counters and scans),
so never renumber them once the app is released.

Usage (stdlib only):
  python -I tools/geo/prepare_districts.py ADM2.geojson ADM1.geojson app/src/main/assets/pk_districts.geojson
"""

import json
import sys

# ADM1 shapeName -> the province key the app translates (R.string.province_<key>).
PROVINCE_KEYS = {
    "Punjab": "punjab",
    "Sindh": "sindh",
    "Khyber Pakhtunkhwa": "kp",
    "Balochistan": "balochistan",
    "Gilgit-Baltistan": "gb",
    "Azad Kashmir": "ajk",
    "Islamabad Capital Territory": "ict",
}
PROVINCE_ORDER = list(PROVINCE_KEYS.values())

# Spelling fixes for geoBoundaries names.
NAME_FIXES = {"Sheikhpura": "Sheikhupura"}

# Urdu names (written by hand; ask a native speaker to check them). Every district needs one.
URDU_NAMES = {
    # Punjab
    "Attock": "اٹک", "Bahawalnagar": "بہاولنگر", "Bahawalpur": "بہاولپور", "Bhakkar": "بھکر",
    "Chakwal": "چکوال", "Dera Ghazi Khan": "ڈیرہ غازی خان", "Faisalabad": "فیصل آباد",
    "Gujranwala": "گوجرانوالہ", "Gujrat": "گجرات", "Hafizabad": "حافظ آباد", "Jhang": "جھنگ",
    "Jhelum": "جہلم", "Kasur": "قصور", "Khanewal": "خانیوال", "Khushab": "خوشاب", "Lahore": "لاہور",
    "Layyah": "لیہ", "Lodhran": "لودھراں", "Mandi Bahauddin": "منڈی بہاؤالدین", "Mianwali": "میانوالی",
    "Multan": "ملتان", "Muzaffargarh": "مظفر گڑھ", "Narowal": "نارووال", "Okara": "اوکاڑہ",
    "Pakpattan": "پاکپتن", "Rahim Yar Khan": "رحیم یار خان", "Rajanpur": "راجن پور",
    "Rawalpindi": "راولپنڈی", "Sahiwal": "ساہیوال", "Sargodha": "سرگودھا", "Sheikhupura": "شیخوپورہ",
    "Sialkot": "سیالکوٹ", "Toba Tek Singh": "ٹوبہ ٹیک سنگھ", "Vihari": "وہاڑی",
    # Sindh
    "Badin": "بدین", "Dadu": "دادو", "Ghotki": "گھوٹکی", "Hyderabad": "حیدرآباد", "Jacobabad": "جیکب آباد",
    "Jamshoro": "جامشورو", "Karachi": "کراچی", "Kashmore": "کشمور", "Khairpur": "خیرپور",
    "Matiari": "مٹیاری", "Mirpurkhas": "میرپور خاص", "Naushehro Feroze": "نوشہرو فیروز",
    "Nawabshah": "نوابشاہ", "Qambar Shahdadkot": "قمبر شہدادکوٹ", "Sanghar": "سانگھڑ",
    "Shikarpur": "شکارپور", "Sukkur": "سکھر", "Tando Allahyar": "ٹنڈو الہ یار",
    "Tando Muhammad Khan": "ٹنڈو محمد خان", "Tharparkar": "تھرپارکر", "Thatta": "ٹھٹہ", "Umerkot": "عمرکوٹ",
    # Khyber Pakhtunkhwa
    "Abbottabad": "ایبٹ آباد", "Bajaur": "باجوڑ", "Bannu": "بنوں", "Battagram": "بٹگرام", "Buner": "بونیر",
    "Charsadda": "چارسدہ", "Chitral": "چترال", "Dera Ismail Khan": "ڈیرہ اسماعیل خان", "Hangu": "ہنگو",
    "Haripur": "ہری پور", "Karak": "کرک", "Khyber": "خیبر", "Kohat": "کوہاٹ", "Kohistan": "کوہستان",
    "Kurram": "کرم", "Lakki Marwat": "لکی مروت", "Lower Dir": "لوئر دیر", "Malakand": "ملاکنڈ",
    "Mansehra": "مانسہرہ", "Mardan": "مردان", "Mohmand": "مہمند", "North Waziristan": "شمالی وزیرستان",
    "Nowshera": "نوشہرہ", "Orakzai": "اورکزئی", "Peshawar": "پشاور", "Shangla": "شانگلہ",
    "South Waziristan": "جنوبی وزیرستان", "Swabi": "صوابی", "Swat": "سوات", "Tank": "ٹانک",
    "Upper Dir": "اپر دیر",
    # Balochistan
    "Awaran": "آواران", "Barkhan": "بارکھان", "Chagai": "چاغی", "Dera Bugti": "ڈیرہ بگٹی",
    "Gwadar": "گوادر", "Jafarabad": "جعفرآباد", "Jhal Magsi": "جھل مگسی", "Kachhi": "کچھی",
    "Kalat": "قلات", "Kech": "کیچ", "Kharan": "خاران", "Khuzdar": "خضدار", "Kohlu": "کوہلو",
    "Lasbela": "لسبیلہ", "Loralai": "لورالائی", "Mastung": "مستونگ", "Musakhel": "موسیٰ خیل",
    "Nasirabad": "نصیر آباد", "Nushki": "نوشکی", "Panjgur": "پنجگور", "Pishin": "پشین",
    "Qilla Abdullah": "قلعہ عبداللہ", "Qilla Saifullah": "قلعہ سیف اللہ", "Quetta": "کوئٹہ",
    "Sibi": "سبی", "Zhob": "ژوب", "Ziarat": "زیارت",
    # Gilgit-Baltistan
    "Astore": "استور", "Diamer": "دیامر", "Ghanche": "گانچھے", "Ghizer": "غذر", "Gilgit": "گلگت",
    "Hunza": "ہنزہ", "Kharmang": "کھرمنگ", "Nagar": "نگر", "Shigar": "شگر", "Skardu": "سکردو",
    # Azad Kashmir, Islamabad
    "Azad Kashmir": "آزاد کشمیر", "Islamabad Capital Territory": "اسلام آباد",
}
DECIMALS = 4
MAX_BYTES = 2 * 1024 * 1024

# Spot checks: these must land in these provinces, or the province join is broken.
EXPECTED = {
    "Lahore": "punjab", "Multan": "punjab", "Faisalabad": "punjab", "Karachi": "sindh",
    "Hyderabad": "sindh", "Peshawar": "kp", "Quetta": "balochistan", "Gilgit": "gb",
    "Islamabad Capital Territory": "ict", "Azad Kashmir": "ajk",
}


def polygons(geometry):
    if geometry["type"] == "Polygon":
        return [geometry["coordinates"]]
    if geometry["type"] == "MultiPolygon":
        return geometry["coordinates"]
    raise ValueError(geometry["type"])


def ring_contains(ring, x, y):
    inside = False
    j = len(ring) - 1
    for i in range(len(ring)):
        xi, yi = ring[i][0], ring[i][1]
        xj, yj = ring[j][0], ring[j][1]
        if (yi > y) != (yj > y) and x < (xj - xi) * (y - yi) / (yj - yi) + xi:
            inside = not inside
        j = i
    return inside


def polygon_contains(poly, x, y):
    return ring_contains(poly[0], x, y) and not any(ring_contains(h, x, y) for h in poly[1:])


def ring_area(ring):
    return abs(sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(ring, ring[1:]))) / 2


def interior_point(poly):
    """A point inside the polygon: the middle of the widest span on the middle scan line."""
    outer = poly[0]
    ys = [p[1] for p in outer]
    y = (min(ys) + max(ys)) / 2 + 1e-7
    xs = []
    for ring in poly:
        for a, b in zip(ring, ring[1:]):
            if (a[1] > y) != (b[1] > y):
                xs.append(a[0] + (y - a[1]) * (b[0] - a[0]) / (b[1] - a[1]))
    xs.sort()
    spans = [(xs[i + 1] - xs[i], (xs[i] + xs[i + 1]) / 2) for i in range(0, len(xs) - 1, 2)]
    return max(spans)[1], y


def round_ring(ring):
    out = []
    for x, y, *_ in ring:
        p = [round(x, DECIMALS), round(y, DECIMALS)]
        if not out or out[-1] != p:
            out.append(p)
    if out[0] != out[-1]:
        out.append(out[0])
    return out


def main(adm2_path, adm1_path, out_path):
    with open(adm2_path, encoding="utf-8") as f:
        districts = json.load(f)["features"]
    with open(adm1_path, encoding="utf-8") as f:
        provinces = [
            (PROVINCE_KEYS[p["properties"]["shapeName"]], polygons(p["geometry"]))
            for p in json.load(f)["features"]
        ]

    rows = []
    for feature in districts:
        name = feature["properties"]["shapeName"].strip()
        name = NAME_FIXES.get(name, name)
        if name not in URDU_NAMES:
            raise SystemExit(f"{name}: no Urdu name")
        polys = polygons(feature["geometry"])
        largest = max(polys, key=lambda p: ring_area(p[0]))
        x, y = interior_point(largest)
        matches = [key for key, pp in provinces if any(polygon_contains(p, x, y) for p in pp)]
        if len(matches) != 1:
            raise SystemExit(f"{name}: interior point {x:.4f},{y:.4f} is in provinces {matches}")
        rounded = []
        for poly in polys:
            rings = [round_ring(r) for r in poly]
            if len(rings[0]) >= 4:
                rounded.append([r for r in rings if len(r) >= 4])
        geometry = (
            {"type": "Polygon", "coordinates": rounded[0]}
            if len(rounded) == 1
            else {"type": "MultiPolygon", "coordinates": rounded}
        )
        rows.append((matches[0], name, geometry))

    names = [r[1] for r in rows]
    if len(set(names)) != len(names):
        raise SystemExit("duplicate district names")
    for name, province in EXPECTED.items():
        got = next(r[0] for r in rows if r[1] == name)
        if got != province:
            raise SystemExit(f"{name} landed in {got}, expected {province}")

    rows.sort(key=lambda r: (PROVINCE_ORDER.index(r[0]), r[1]))
    features = [
        {
            "type": "Feature",
            "properties": {"code": f"PK{i:03d}", "name": name, "name_ur": URDU_NAMES[name], "province": province},
            "geometry": geometry,
        }
        for i, (province, name, geometry) in enumerate(rows, start=1)
    ]
    collection = {
        "type": "FeatureCollection",
        "attribution": "District boundaries: geoBoundaries (www.geoboundaries.org), gbOpen PAK ADM2, "
        "CC BY 4.0; source data Wikipedia (public domain). Simplified for Fasal Doctor.",
        "features": features,
    }
    text = json.dumps(collection, ensure_ascii=False, separators=(",", ":"))
    if len(text.encode("utf-8")) > MAX_BYTES:
        raise SystemExit(f"output is {len(text)} bytes, over 2 MB: simplify further")
    with open(out_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)

    per_province = {k: sum(1 for r in rows if r[0] == k) for k in PROVINCE_ORDER}
    points = sum(len(r) for f in features for p in polygons(f["geometry"]) for r in p)
    print(f"{len(features)} districts, {points} points, {len(text) / 1024:.0f} KB -> {out_path}")
    print(per_province)


if __name__ == "__main__":
    main(*sys.argv[1:4])

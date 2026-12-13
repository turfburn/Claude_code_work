import sqlite3, json, math, re, sys
db, out = sys.argv[1], sys.argv[2]
c = sqlite3.connect(db)
cols = "name,type,ra,dec,const,majax,minax,vmag,bmag,sbrightn,messier,identifiers,commonnames,ngc,ic"
rows = [dict(zip(cols.split(','), r)) for r in c.execute(f"select {cols} from objects")]
objs = {}
def mag(r):
    if r['vmag'] is not None: return r['vmag']
    if r['bmag'] is not None: return round(r['bmag'] - 0.7, 1)  # rough B-V for DSOs
    return None
def rec(r, cat, num):
    return {"id": f"{cat}{num}", "cat": cat, "num": num, "ngc": r['name'], "type": r['type'],
            "ra": round(math.degrees(r['ra']), 5), "dec": round(math.degrees(r['dec']), 5),
            "con": r['const'], "mag": mag(r), "maj": r['majax'], "min": r['minax'],
            "sb": r['sbrightn'], "name": (r['commonnames'] or '').split(',')[0]}
caldwell = {}
for r in rows:
    if r['ra'] is None or r['type'] == 'NonEx': continue
    if r['messier']:
        n = int(r['messier']); k = f"M{n}"
        if k not in objs or r['type'] != 'Dup': objs[k] = rec(r, 'M', n)
    m = re.search(r'(?:^|,)C (\d{3})(?:,|$)', r['identifiers'] or '')
    if m:
        n = int(m.group(1)); k = f"C{n}"
        if k not in objs or r['type'] != 'Dup': objs[k] = rec(r, 'C', n)
res = sorted(objs.values(), key=lambda o: (o['cat'], o['num']))
missing = {'M': sorted(set(range(1,111)) - {o['num'] for o in res if o['cat']=='M'}),
           'C': sorted(set(range(1,110)) - {o['num'] for o in res if o['cat']=='C'})}
print(len(res), "missing", missing, "dups", [o['id'] for o in res if o['type']=='Dup'], "nomag", [o['id'] for o in res if o['mag'] is None])
json.dump(res, open(out, 'w'), separators=(',', ':'))

# --- patches for objects OpenNGC does not tag (hand-entered values flagged src='manual') ---
by = {r['name']: r for r in rows}
res.append({**rec(by['NGC5866'], 'M', 102), "name": "Spindle (M102 per NGC 5866 convention)"})
res.append({**rec(by['NGC0869'], 'C', 14), "name": "Double Cluster", "ngc": "NGC0869+NGC0884"})
manual = [
  ("C", 9,  "Sh2-155", "EmN", 344.20, 62.62, "Cep", 7.7, 50, 30, "Cave Nebula"),
  ("C", 41, "Mel025",  "OCl",  66.75, 15.87, "Tau", 0.5, 330, 330, "Hyades"),
  ("C", 99, "Coalsack","DrkN",193.25,-62.50, "Cru", None, 420, 300, "Coalsack"),
]
for cat,n,ngc,t,ra,dec,con,m,a,b,nm in manual:
    res.append({"id":f"{cat}{n}","cat":cat,"num":n,"ngc":ngc,"type":t,"ra":ra,"dec":dec,"con":con,
                "mag":m,"maj":a,"min":b,"sb":None,"name":nm,"src":"manual"})
for o in res:
    if o['id'] in {'C68':9.7,'C82':5.2,'C94':4.2,'C102':1.9} and o['mag'] is None:
        o['mag'] = {'C68':9.7,'C82':5.2,'C94':4.2,'C102':1.9}[o['id']]; o['src'] = 'manual-mag'
res.sort(key=lambda o: (o['cat'], o['num']))
assert len({o['id'] for o in res}) == 219, len(res)
json.dump(res, open(out, 'w'), separators=(',', ':'))
print("final", len(res))

import json, sys, time, urllib.request, urllib.parse
cat = json.load(open(sys.argv[1]))
UA = "SkyPlannerApp/0.5 (Android astronomy planner)"
def q(titles):
    url = "https://en.wikipedia.org/w/api.php?" + urllib.parse.urlencode({"action":"query","format":"json","redirects":1,"titles":"|".join(titles)})
    for i in range(6):
        try:
            return json.load(urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=30))
        except urllib.error.HTTPError as e:
            if e.code != 429: raise
            time.sleep(20)
    raise SystemExit("rate limited")
want = {o['id']: (f"Messier {o['num']}" if o['cat']=='M' else f"Caldwell {o['num']}") for o in cat}
for p in ["Mercury (planet)","Venus","Mars","Jupiter","Saturn","Uranus","Neptune","Moon"]: want[p]=p
ids = list(want); out = {}
for i in range(0, len(ids), 50):
    chunk = ids[i:i+50]; r = q([want[k] for k in chunk])["query"]
    red = {x["from"]: x["to"] for x in r.get("redirects", [])}
    norm = {x["from"]: x["to"] for x in r.get("normalized", [])}
    pages = {p["title"]: p for p in r["pages"].values()}
    for k in chunk:
        t = norm.get(want[k], want[k]); t = red.get(t, t)
        p = pages.get(t)
        out[k] = None if (p is None or "missing" in p) else t
    time.sleep(2)
print("missing:", [k for k,v in out.items() if v is None])
json.dump(out, open(sys.argv[2], "w"), indent=0)

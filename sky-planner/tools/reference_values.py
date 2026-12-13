"""Generate independent reference positions with astropy (builtin ephemeris, no refraction)
for app/src/test/resources/reference.json. Run: python tools/reference_values.py OUT.json"""
import json, sys
import numpy as np
from astropy.utils import iers
iers.conf.auto_download = False
iers.conf.auto_max_age = None
from astropy.time import Time
from astropy.coordinates import EarthLocation, AltAz, SkyCoord, get_body, solar_system_ephemeris
import astropy.units as u

sites = {"midwest": (43.0, -89.4), "sydney": (-33.87, 151.21), "fairbanks": (64.84, -147.72)}
times = ["2026-12-14T04:00:00", "2027-03-20T02:30:00", "2027-06-21T05:00:00", "2026-08-12T03:00:00"]
fixed = {"M31": (10.68479, 41.26906), "M13": (250.42346, 36.46131), "M42": (83.81867, -5.38967), "M57": (283.39629, 33.02897)}
bodies = ["sun", "moon", "mercury", "venus", "mars", "jupiter", "saturn", "uranus", "neptune"]
out = {"positions": [], "twilight": []}
with solar_system_ephemeris.set("builtin"):
    for sname, (lat, lon) in sites.items():
        loc = EarthLocation(lat=lat * u.deg, lon=lon * u.deg, height=0 * u.m)
        for ts in times:
            t = Time(ts, scale="utc")
            frame = AltAz(obstime=t, location=loc, pressure=0 * u.hPa)
            for b in bodies:
                aa = get_body(b, t, loc).transform_to(frame)
                out["positions"].append({"site": sname, "lat": lat, "lon": lon, "utc": ts + "Z", "body": b,
                                         "alt": float(aa.alt.deg), "az": float(aa.az.deg)})
            for k, (ra, dec) in fixed.items():
                aa = SkyCoord(ra * u.deg, dec * u.deg, frame="icrs").transform_to(frame)
                out["positions"].append({"site": sname, "lat": lat, "lon": lon, "utc": ts + "Z", "body": k,
                                         "ra": ra, "dec": dec, "alt": float(aa.alt.deg), "az": float(aa.az.deg)})
        # astronomical dusk (sun alt -18 falling) after local noon on a few dates, 30 s resolution
        for d in ["2026-12-13", "2027-03-20", "2026-09-01"]:
            noon_utc = Time(d + "T12:00:00") - lon / 15 * u.hour
            grid = noon_utc + np.arange(0, 24 * 120) * 30 * u.s
            alt = get_body("sun", grid, loc).transform_to(AltAz(obstime=grid, location=loc, pressure=0 * u.hPa)).alt.deg
            for thr, key in [(-0.833, "sunset"), (-18.0, "astroDusk")]:
                idx = np.where((alt[:-1] > thr) & (alt[1:] <= thr))[0]
                if len(idx):
                    out["twilight"].append({"site": sname, "lat": lat, "lon": lon, "localNoonDate": d,
                                            "event": key, "utc": grid[idx[0] + 1].isot + "Z"})
json.dump(out, open(sys.argv[1], "w"), indent=0)
print(len(out["positions"]), "positions,", len(out["twilight"]), "twilight events")

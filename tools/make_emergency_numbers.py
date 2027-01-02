"""Makes core/src/main/resources/emergency-numbers.txt and prints where the sources differ. See docs/EMERGENCY_NUMBERS.md.

    pip install pycountry
    python3 tools/make_emergency_numbers.py eccdata.txt library.txt advice core/src/main/resources/emergency-numbers.txt

eccdata.txt   Android's list, from the address in docs/EMERGENCY_NUMBERS.md
library.txt   a line for each region of libphonenumber: the region and all numbers of 2 to 5 digits with isEmergencyNumber
advice        a folder with https://www.gov.uk/api/content/foreign-travel-advice/<country> as <country>.json
"""

import collections
import glob
import html
import json
import os
import re
import sys

import pycountry

S = ("POLICE", "AMBULANCE", "FIRE")
EU = set("AT BE BG HR CY CZ DK EE FI FR DE GR HU IE IT LV LT LU MT NL PL PT RO SK SI ES SE IS LI NO CH".split())

# The names in the travel advice that pycountry doesn't know.
M={'bolivia':'BO','bonaire-sint-eustatius-saba':'BQ','british-virgin-islands':'VG','brunei':'BN','cape-verde':'CV','congo':'CG','cook-islands-tokelau-and-niue':'CK','cote-d-ivoire':'CI','curacao':'CW','democratic-republic-of-the-congo':'CD','falkland-islands':'FK','federated-states-of-micronesia':'FM','iran':'IR','kosovo':'XK','laos':'LA','macao':'MO','moldova':'MD','naoero':'NR','north-korea':'KP','palestine':'PS','pitcairn-island':'PN','reunion':'RE','russia':'RU','sao-tome-and-principe':'ST','sint-maarten':'SX','south-georgia-and-south-sandwich-islands':'GS','south-korea':'KR','st-helena-ascension-and-tristan-da-cunha':'SH','st-kitts-and-nevis':'KN','st-lucia':'LC','st-martin-and-st-barthelemy':'MF','st-pierre-and-miquelon':'PM','st-vincent-and-the-grenadines':'VC','syria':'SY','taiwan':'TW','tanzania':'TZ','the-bahamas':'BS','the-gambia':'GM','turkey':'TR','usa':'US','venezuela':'VE','vietnam':'VN','hong-kong':'HK','guinea-bissau':'GW','timor-leste':'TL','british-indian-ocean-territory':'IO','antarctica-british-antarctic-territory':'AQ'}

# What the patterns below can't read. Look at these again when the travel advice has changed.
OVER={
'AM':{s:['911'] for s in S},'ME':{s:['112'] for s in S},'NA':{s:['10111','999','112'] for s in S},'GH':{s:['999','112'] for s in S},
'MZ':{'POLICE':['112'],'AMBULANCE':['112'],'FIRE':['112','198']},'RS':{'POLICE':['112','192'],'AMBULANCE':['112','194'],'FIRE':['112','193']},
'XK':{'POLICE':['112','192'],'AMBULANCE':['112','194'],'FIRE':['112','193']},'TJ':{'POLICE':['102'],'AMBULANCE':['103'],'FIRE':['101']},
'MG':{'POLICE':['117'],'AMBULANCE':['117'],'FIRE':['118']},'MC':{s:['112','18'] for s in S},'IQ':{s:['911'] for s in S},'TM':{'POLICE':['002'],'AMBULANCE':['003'],'FIRE':['001']},
'GF':{'POLICE':['112','17'],'AMBULANCE':['112','15'],'FIRE':['112','18']},'ZA':{'POLICE':['112','10111'],'AMBULANCE':['112','10177'],'FIRE':['112','10177']},
'AT':{'POLICE':['112','133'],'AMBULANCE':['112','144'],'FIRE':['112','122']},'AF':{'POLICE':['119']},'GA':{'POLICE':['177'],'AMBULANCE':['117'],'FIRE':['177']},
'ET':{'POLICE':['911']},'CF':{'POLICE':['117'],'AMBULANCE':['117'],'FIRE':['117','118']}}


def country(name):
    return M.get(name) or pycountry.countries.lookup(name.replace("-", " ")).alpha_2


def numbers(text):
    return re.findall(r"(?:(?<=^)|(?<=or )|(?<=, )|(?<=/))(\d{2,6})(?=$| or|,|/|\.| \(| from| on)", text)


def advice(path):
    """The lines below "Emergency services"."""
    for part in json.load(open(path))["details"].get("parts", []):
        if "help" not in part["slug"] and "emergenc" not in part["slug"]:
            continue
        found = re.search(r"<h2[^>]*>\s*Emergency (services|numbers|contacts|phone)[^<]*</h2>(.*?)(<h2|$)", part["body"], re.S | re.I)
        if found:
            lines = re.split(r"</p>|</li>|</h3>|</td>|<br", found[2])
            return [re.sub(r"\s+", " ", html.unescape(re.sub("<[^>]*>", "", line).lstrip("/>"))).strip() for line in lines]
    return []


def services(lines):
    result = {x: [] for x in S}
    for line in lines:
        every = re.match(r"^(Telephone|All emergencies)[^\d+]*(.*?)\s*\((ambulance.*?)\)", line)
        one = re.match(r"^([A-Za-z ,()]*?)\s*:\s*(\d.*)$", line)
        if every:
            text, who = every[2], every[3]
        elif one and not re.search("ourist|ilitary|raffic|ountain", one[1]):
            text, who = one[2], one[1].lower()
        else:
            continue
        for x in S:
            if x.lower() in who:
                result[x] += numbers(text.strip())
    return result


def main(android, library, folder, target):
    G = {}
    for path in sorted(glob.glob(folder + "/*.json")):
        code = country(os.path.basename(path)[:-5])
        G[code] = OVER.get(code) or services(advice(path))
    G["BL"], G["NU"] = G["MF"], G["CK"]
    A = collections.defaultdict(lambda: {x: [] for x in S})
    for block in re.split(r"\ncountries \{", open(android).read())[1:]:
        code = re.search(r'iso_code: "(\w+)"', block)[1]
        for ecc in re.split(r"eccs \{", block)[1:]:
            for x in re.findall(r"types: (\w+)", ecc):
                if x in S:
                    A[code][x].append(re.search(r'phone_number: "([^"]+)"', ecc)[1])
    L = {line.split()[0]: set(line.split()[1:]) for line in open(library)}

    R = {}
    for c in sorted(set(A) | set(G) | set(L)):
        g, a, l, r = {x: G.get(c, {}).get(x, []) for x in S}, A[c], L.get(c, set()), {}
        both = [n for n in g["POLICE"] if all(n in g[x] for x in S) and (n in l or all(n in a[x] for x in S))]
        if not both:
            both = [n for n in a["POLICE"] if all(n in a[x] for x in S) and n in l and (not any(g.values()) or c in EU and n == "112")]
        if both:
            r["ALL"] = both[0]
        for x in S:
            sure = [n for n in g[x] if n in l or n in a[x]] if g[x] else [n for n in a[x] if n in l]
            if not sure and not both:
                print(c, x, "travel advice", g[x], "Android", a[x], "libphonenumber", sorted(l)[:12])
            own = [n for n in sure if n not in both]
            if own:
                r[x] = own[0]
        R[c] = r

    # By hand, with the reasons in docs/EMERGENCY_NUMBERS.md.
    for c in ("MH", "LR", "SS", "CD", "CG", "GM", "KP", "SO"):
        R[c] = {}
    for c, x in (("DJ", "AMBULANCE"), ("ET", "AMBULANCE"), ("ET", "FIRE"), ("ST", "AMBULANCE"), ("ST", "POLICE")):
        R[c].pop(x, None)
    R["GI"], R["JE"], R["AX"], R["BL"] = {"ALL": "999"}, {"ALL": "999"}, {"ALL": "112"}, dict(R["MF"])
    R["LK"]["AMBULANCE"] = "1990"

    with open(target, "w") as out:
        out.write("# country, one number for all three, police, ambulance, fire brigade. See docs/EMERGENCY_NUMBERS.md before changing a line.\n")
        for c in sorted(R):
            if R[c]:
                out.write(" ".join([c] + [R[c].get(x, "-") for x in ("ALL",) + S]) + "\n")


if __name__ == "__main__":
    main(*sys.argv[1:])

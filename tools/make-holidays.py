#!/usr/bin/env python3
"""Writes core/src/main/resources/holidays.txt: the national day and the public holidays of every country.

pip install holidays, then run it from the top of the repository. The national days were chosen by hand, see docs/COUNTRY_INFO.md.
"""
import re
from collections import defaultdict
from datetime import date, timedelta
from pathlib import Path

import holidays

YEARS = range(2027, 2037)
RESOURCES = Path("core/src/main/resources")
FRENCH = "BL FR GF GP MF MQ NC PF PM RE WF YT"
AMERICAN = "AS GU MP PR US VI"

# Month and day, or the name in the library of one that moves.
NATIONAL = {
    "AD": "09-08", "AE": "12-02", "AF": "08-19", "AG": "11-01", "AI": "05-30", "AL": "11-28", "AM": "09-21", "AO": "11-11", "AR": "07-09",
    "AT": "10-26", "AU": "01-26", "AW": "03-18", "AX": "06-09", "AZ": "05-28", "BA": "03-01", "BB": "11-30", "BD": "03-26", "BE": "07-21",
    "BF": "12-11", "BG": "03-03", "BH": "12-16", "BI": "07-01", "BJ": "08-01", "BM": "Bermuda Day", "BN": "02-23", "BO": "08-06",
    "BQ": "King's Day", "BR": "09-07", "BS": "07-10", "BT": "12-17", "BW": "09-30", "BY": "07-03", "BZ": "09-21", "CA": "07-01",
    "CC": "01-26", "CD": "06-30", "CF": "12-01", "CG": "08-15", "CH": "08-01", "CI": "08-07", "CK": "08-04", "CL": "09-18", "CM": "05-20",
    "CN": "10-01", "CO": "07-20", "CR": "09-15", "CU": "01-01", "CV": "07-05", "CW": "07-02", "CX": "01-26", "CY": "10-01", "CZ": "10-28",
    "DE": "10-03", "DJ": "06-27", "DK": "06-05", "DM": "11-03", "DO": "02-27", "DZ": "07-05", "EC": "08-10", "EE": "02-24", "EG": "07-23",
    "ER": "05-24", "ES": "10-12", "ET": "05-28", "FI": "12-06", "FJ": "10-10", "FK": "06-14", "FM": "11-03", "FO": "07-29", "GA": "08-17",
    "GD": "02-07", "GE": "05-26", "GG": "05-09", "GH": "03-06", "GI": "09-10", "GL": "06-21", "GM": "02-18", "GN": "10-02", "GQ": "10-12",
    "GR": "03-25", "GT": "09-15", "GW": "09-24", "GY": "02-23", "HK": "10-01", "HN": "09-15", "HR": "05-30", "HT": "01-01", "HU": "08-20",
    "ID": "08-17", "IE": "03-17", "IL": "Independence Day", "IM": "07-05", "IN": "01-26", "IQ": "10-03", "IR": "Islamic Revolution Day", "IS": "06-17",
    "IT": "06-02", "JE": "05-09", "JM": "08-06", "JO": "05-25", "JP": "02-11", "KE": "12-12", "KG": "08-31", "KH": "11-09", "KI": "07-12",
    "KM": "07-06", "KN": "09-19", "KP": "09-09", "KR": "08-15", "KW": "02-25", "KY": "Constitution Day", "KZ": "12-16", "LA": "12-02",
    "LB": "11-22", "LC": "02-22", "LI": "08-15", "LK": "02-04", "LR": "07-26", "LS": "10-04", "LT": "02-16", "LU": "06-23", "LV": "11-18",
    "LY": "12-24", "MA": "07-30", "MC": "11-19", "MD": "08-27", "ME": "07-13", "MG": "06-26", "MH": "05-01", "MK": "09-08", "ML": "09-22",
    "MM": "01-04", "MN": "12-29", "MO": "10-01", "MR": "11-28", "MT": "09-21", "MU": "03-12", "MV": "07-26", "MW": "07-06", "MX": "09-16",
    "MY": "08-31", "MZ": "06-25", "NA": "03-21", "NE": "12-18", "NF": "06-08", "NG": "10-01", "NI": "09-15", "NL": "King's Day", "NO": "05-17",
    "NP": "Constitution Day", "NR": "01-31", "NU": "10-19", "NZ": "02-06", "OM": "11-20", "PA": "11-03", "PE": "07-28", "PG": "09-16",
    "PH": "06-12", "PK": "03-23", "PL": "11-11", "PS": "11-15", "PT": "06-10", "PW": "10-01", "PY": "05-15", "QA": "12-18", "RO": "12-01",
    "RS": "02-15", "RU": "06-12", "RW": "07-01", "SA": "09-23", "SB": "07-07", "SC": "06-29", "SD": "01-01", "SE": "06-06", "SG": "08-09",
    "SI": "06-25", "SJ": "05-17", "SK": "09-01", "SL": "04-27", "SM": "09-03", "SN": "04-04", "SO": "07-01", "SR": "11-25", "SS": "07-09",
    "ST": "07-12", "SV": "09-15", "SX": "11-11", "SY": "04-17", "SZ": "09-06", "TC": "Constitution Day", "TD": "08-11", "TG": "04-27", "TH": "12-05",
    "TJ": "09-09", "TL": "05-20", "TM": "09-27", "TN": "03-20", "TO": "11-04", "TR": "10-29", "TT": "08-31", "TV": "10-01", "TW": "10-10",
    "TZ": "12-09", "UA": "08-24", "UG": "10-09", "UY": "08-25", "UZ": "09-01", "VA": "02-11", "VC": "10-27", "VE": "07-05", "VG": "07-01",
    "VN": "09-02", "VU": "07-30", "WS": "06-01", "XK": "02-17", "YE": "05-22", "ZA": "04-27", "ZM": "10-24", "ZW": "04-18",
    **dict.fromkeys(FRENCH.split(), "07-14"), **dict.fromkeys(AMERICAN.split(), "07-04"),
}


def days_of(country):
    """Name to its days. A day off for one that falls on a weekend is left out, and one that really moves is taken."""
    try:
        listed = holidays.country_holidays(country, years=YEARS, language="en_US")
    except NotImplementedError:
        return {}
    found = defaultdict(dict)
    off = defaultdict(list)
    for day, names in sorted(listed.items()):
        if day.year not in YEARS:
            continue
        for name in names.split("; "):
            about = "estimated" in name
            plain = re.sub(r"\s*\((?:[^()]*(?:observed|estimated)[^()]*)\)", "", name).strip()
            if "observed" in name:
                off[plain].append((day, about))
            elif not re.search(r"substitut|day off|in lieu|bridge|alternative holiday|election|day preceding|second day of (?!christmas)|last day of year", name, re.I):
                found[plain][day] = about
    for name, moved in off.items():
        for day, about in moved:
            if not any(abs((day - known).days) < 8 for known in found[name]):
                found[name][day] = about
    for name in [one for one in found if one.endswith(" Holiday") and one.removesuffix(" Holiday") in found]:
        found[name.removesuffix(" Holiday")].update(found.pop(name))
    return {name: days for name, days in found.items() if days}


def written(days):
    """Runs of days as the first one with +n. One that is the same every year stands only once."""
    runs = []
    for day, about in sorted(days.items()):
        if runs and runs[-1][0] + timedelta(runs[-1][1] + 1) == day:
            runs[-1][1] += 1
        else:
            runs.append([day, 0, about])
    fixed = {(f"{first:%m-%d}", more, about) for first, more, about in runs}
    if len(fixed) == 1 and len(runs) == len(YEARS):
        first, more, _ = fixed.pop()
        return first + (f"+{more}" if more else "")
    return ",".join(f"{first:%y%m%d}" + (f"+{more}" if more else "") + ("~" if about else "") for first, more, about in runs)


def main():
    out = ["# country, N for the national day, name, days. Made by tools/make-holidays.py, see docs/COUNTRY_INFO.md. ~ is an estimate by the moon."]
    for line in (RESOURCES / "country-facts.txt").read_text().splitlines():
        if line.startswith("#"):
            continue
        country = line[:2]
        days = days_of(country)
        national = NATIONAL.get(country)
        if national and national[0].isdigit():
            same = [name for name, known in days.items() if sum(f"{day:%m-%d}" == national for day in known) >= 7]
            if not same:  # It is celebrated on another day than it is named for.
                close = [date(year, *map(int, national.split("-"))) for year in YEARS]
                same = [name for name, known in days.items() if re.search("national day|independ|republic|constitution|revolution|liberation|statehood", name, re.I)
                        and sum(any(abs((day - one).days) < 5 for day in known) for one in close) >= 7]
            name = next((one for one in same if re.search("national|independ|republic|constitution|unity", one, re.I)), same[0] if same else "National Day")
            days.pop(name, None)
            out.append(f"{country}\tN\t{name}\t{national}")
        elif national:
            out.append(f"{country}\tN\t{national}\t{written(days.pop(national))}")
        out += [f"{country}\t-\t{name}\t{written(known)}" for name, known in days.items()]
    (RESOURCES / "holidays.txt").write_text("\n".join(out) + "\n")


if __name__ == "__main__":
    main()

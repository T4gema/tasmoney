#!/usr/bin/env python3
"""Elenco degli strumenti quotati a Milano, per i suggerimenti mentre si scrive.

Fonte: ESMA, Financial Instruments Reference Data System (FIRDS), https://registers.esma.europa.eu
Scrive androidApp/src/main/assets/instruments.tsv: tipo, ISIN, nome. Da rilanciare prima di una nuova versione.
"""
import datetime, json, pathlib, time, urllib.parse, urllib.request

URL = "https://registers.esma.europa.eu/solr/esma_registers_firds/select?"
# Mercato e, dove serve, filtro: EuroTLX ha centinaia di migliaia di certificati.
VENUES = {
    "ETFP": ("E", None), "MTAA": ("S", None), "BGEM": ("S", None), "EXGM": ("S", "gnr_cfi_code:E*"),
    "MOTX": ("B", None), "XMOT": ("B", None), "ETLX": ("B", "gnr_cfi_code:DB*"),
}
ROWS = 5000


def records(mic, extra):
    today = datetime.date.today().isoformat() + "T00:00:00Z"
    start = 0
    while True:
        q = [("q", f"mic:{mic}"), ("fq", "type_s:parent"), ("fq", f"-mrkt_trdng_trmination_date:[* TO {today}]"),
             ("fl", "isin,gnr_full_name,gnr_cfi_code,valid_from_date"), ("wt", "json"),
             ("sort", "id asc"), ("rows", ROWS), ("start", start)] + ([("fq", extra)] if extra else [])
        for attempt in range(4):
            try:
                with urllib.request.urlopen(URL + urllib.parse.urlencode(q), timeout=120) as r:
                    page = json.load(r)["response"]
                break
            except OSError:
                if attempt == 3: raise
                time.sleep(5)
        yield from page["docs"]
        start += ROWS
        if start >= page["numFound"]: return


def main():
    found = {}
    for mic, (kind, extra) in VENUES.items():
        latest = {}
        for d in records(mic, extra):
            if d["valid_from_date"] >= latest.get(d["isin"], {"valid_from_date": ""})["valid_from_date"]: latest[d["isin"]] = d
        for isin, d in latest.items():
            name = " ".join(d.get("gnr_full_name", "").split())
            if name: found.setdefault(isin, (kind, name))
        print(mic, len(latest))
    out = pathlib.Path(__file__).parent.parent / "androidApp/src/main/assets/instruments.tsv"
    out.parent.mkdir(exist_ok=True)
    out.write_text("".join(f"{k}\t{i}\t{n}\n" for i, (k, n) in sorted(found.items(), key=lambda x: (x[1], x[0]))))
    print(len(found), "strumenti,", out.stat().st_size, "byte")


if __name__ == "__main__":
    main()

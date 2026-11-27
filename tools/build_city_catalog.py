"""Build the bundled Android city database from GeoNames India and admin exports."""
import csv
import sqlite3
import sys
import unicodedata
from pathlib import Path
from zipfile import ZipFile


def admin_names(path):
    with open(path, encoding="utf-8") as source:
        return {row[0]: row[1] for row in csv.reader(source, delimiter="\t")
                if row and row[0].startswith("IN.")}


def normalize(name):
    return "".join(letter for letter in unicodedata.normalize("NFD", name.lower())
                   if unicodedata.category(letter) not in {"Mn", "Mc", "Me"}).strip()


def build(country, states, districts, output):
    states, districts = admin_names(states), admin_names(districts)
    Path(output).unlink(missing_ok=True)
    with sqlite3.connect(output) as database, ZipFile(country).open("IN.txt") as source:
        database.executescript("""
            CREATE TABLE places (id INTEGER PRIMARY KEY, name TEXT NOT NULL, state TEXT NOT NULL,
                district TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, population INTEGER NOT NULL);
            CREATE TABLE names (term TEXT NOT NULL, id INTEGER NOT NULL, PRIMARY KEY (term, id)) WITHOUT ROWID;
        """)
        for line in source:
            fields = line.decode("utf-8").rstrip("\n").split("\t")
            if fields[6] != "P" or fields[7] in {"PPLQ", "PPLH", "PPLW", "PPLX", "PPLS"}:
                continue
            identifier, name, ascii_name, aliases, latitude, longitude = fields[:6]
            state_code = "IN." + fields[10]
            state = states.get(state_code, "India")
            district = districts.get(state_code + "." + fields[11], "")
            if district == state:
                district = ""
            database.execute("INSERT INTO places VALUES (?, ?, ?, ?, ?, ?, ?)",
                             (identifier, name, state, district, latitude, longitude, fields[14]))
            names = {normalize(value) for value in (name, ascii_name, *aliases.split(","))
                     if value.strip() and len(value) <= 160}
            database.executemany("INSERT INTO names VALUES (?, ?)", [(term, identifier) for term in names])
        print(database.execute("SELECT count(*) FROM places").fetchone()[0], "places")
        print(database.execute("SELECT count(*) FROM names").fetchone()[0], "names and aliases")


if __name__ == "__main__":
    if len(sys.argv) != 5:
        raise SystemExit("Usage: build_city_catalog.py IN.zip admin1CodesASCII.txt admin2Codes.txt indian_places.db")
    build(*sys.argv[1:])

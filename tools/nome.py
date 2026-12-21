"""Cambia il nome visibile dell'app su Android e iPhone.

Uso: python3 tools/nome.py NuovoNome
Non tocca l'identificativo (io.github.t4gema.tasmoney): finché resta quello, i telefoni aggiornano l'app e tengono i dati.
"""
import pathlib, re, sys

name = sys.argv[1] if len(sys.argv) == 2 else ""
if not re.fullmatch(r"\w{2,30}", name):
    sys.exit(__doc__)
root = pathlib.Path(__file__).resolve().parent.parent
res = "androidApp/src/main/res/"
for path, pattern, count in [
    (res + "values/strings.xml", r'(name="app_name"[^>]*>)[^<]+()', 1),
    (res + "values/strings.xml", r"(>Import into )[^<]+()", 1),
    (res + "values-it/strings.xml", r"(>Importa in )[^<]+()", 1),
    ("iosApp/Budget.xcodeproj/project.pbxproj", r"(CFBundleDisplayName = )[^;]+()", 2),
    ("README.md", r"\A(# ).+()", 1),
]:
    file = root / path
    text, found = re.subn(pattern, rf"\g<1>{name}\g<2>", file.read_text())
    if found != count:
        sys.exit(f"{path}: attesi {count} punti, trovati {found}")
    file.write_text(text)
print("Nome cambiato in", name)

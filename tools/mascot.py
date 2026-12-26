"""Disegno della mascotte: un diavolo della Tasmania in stile manga, in bianco e nero.

Unica fonte del disegno. Genera MascotArt.kt (usato da app e widget) e le icone Android.
Uso: python3 tools/mascot.py            aggiorna i file del progetto
     python3 tools/mascot.py anteprima  scrive solo gli SVG nella cartella indicata come secondo argomento
"""
import math, pathlib, re, sys

K, W = "#2E2A26", "#FAF6EE"
MOODS = ["Calm", "Alert", "Worried", "Asleep"]


def mirror(d):
    """Specchia un tracciato (solo comandi assoluti M L Q C Z) rispetto a x=100."""
    out, i = [], 0
    for tok in re.findall(r"[MLQCZ]|-?\d+\.?\d*", d):
        if tok.isalpha():
            out.append(tok); i = 0
        else:
            out.append(f"{200 - float(tok):g}" if i % 2 == 0 else tok); i += 1
    return " ".join(out)


def fit(layers, s=0.85):
    """Rimpicciolisce la figura, tenendola appoggiata in basso."""
    def point(m):
        x, y = float(m[1]), float(m[2])
        return f"{100 + (x - 100) * s:.4g} {200 - (200 - y) * s:.4g}"
    return [(c, re.sub(r"(-?\d+\.?\d*) (-?\d+\.?\d*)", point, d), round(w * s, 2)) for c, d, w in layers]


def both(*layers):
    return [l for c, d, w in layers for l in ((c, d, w), (c, mirror(d), w))]


def circle(x, y, r):
    k = r * 0.5523
    return (f"M{x - r:g} {y:g} C{x - r:g} {y - k:g} {x - k:g} {y - r:g} {x:g} {y - r:g} "
            f"C{x + k:g} {y - r:g} {x + r:g} {y - k:g} {x + r:g} {y:g} "
            f"C{x + r:g} {y + k:g} {x + k:g} {y + r:g} {x:g} {y + r:g} "
            f"C{x - k:g} {y + r:g} {x - r:g} {y + k:g} {x - r:g} {y:g} Z")


def tone(square=False):
    """Retino: puntini più grandi verso il basso."""
    d = []
    for row in range(26):
        for col in range(26):
            x, y = col * 8 + (row % 2) * 4, row * 8
            r = 0.9 + 2.4 * max(0, (y - 20) / 180)
            if square or (x - 100) ** 2 + (y - 100) ** 2 < 99 ** 2:
                d.append(f"M{x - r:.1f} {y:g} L{x:g} {y - r:.1f} L{x + r:.1f} {y:g} L{x:g} {y + r:.1f} Z")
    return [(K, " ".join(d), 0)]


def rays(n, inner, width, jitter):
    """Linee di concentrazione."""
    d = []
    for i in range(n):
        a = 2 * math.pi * i / n + 0.05 * math.sin(i * 7)
        r = inner + jitter * (0.5 + 0.5 * math.sin(i * 12.9))
        p = lambda ang, rad: f"{100 + rad * math.cos(ang):.1f} {100 + rad * math.sin(ang):.1f}"
        w = width * (0.6 + 0.4 * math.cos(i * 5))
        d.append(f"M{p(a, r)} L{p(a - w, 104)} L{p(a + w, 104)} Z")
    return [(K, " ".join(d), 0)]


def gloom():
    """Righe verticali dall'alto: sconforto."""
    d = []
    for i in range(34):
        x = 3 + i * 6
        y = 62 + 44 * abs(math.sin(i * 1.7))
        d.append(f"M{x - 1.3:g} 0 L{x + 1.3:g} 0 L{x:g} {y:.1f} Z")
    return [(K, " ".join(d), 0)]


def ears(mood):
    if mood == "Alert":
        return both((K, "M120 62 L134 4 Q166 2 178 34 Q180 62 160 84 Z", 0),
                    (W, "M138 50 L143 17 Q160 18 167 38 Q168 54 158 68 L155 50 L150 62 L147 45 Z", 0))
    if mood == "Calm":
        return both((K, "M118 64 L142 8 Q174 12 182 46 Q180 72 160 88 Z", 0),
                    (W, "M140 54 L149 22 Q166 28 170 49 Q169 62 159 74 L157 57 L151 66 L149 50 Z", 0))
    return both((K, "M120 62 L166 30 Q194 46 194 78 Q184 94 162 94 Z", 0),
                (W, "M148 64 L168 43 Q182 56 183 75 Q176 84 164 84 L170 70 L158 76 L162 62 Z", 0))


BODY = [
    (K, "M100 150 L136 146 L146 156 L154 152 L158 166 L172 164 L172 178 L186 182 L190 204 L10 204 L14 182 "
        "L28 178 L28 164 L42 166 L46 152 L54 156 L64 146 Z", 0),
    # Banda bianca sul petto, a ciuffi
    (W, "M48 170 L62 178 L68 172 L80 184 L88 176 L100 190 L112 176 L120 184 L132 172 L138 178 L152 170 "
        "L144 188 L134 184 L128 196 L116 190 L108 204 L92 204 L84 190 L72 196 L66 184 L56 188 Z", 0),
]

HEAD = [
    # Sagoma: ciuffo a punte, guance a ciuffi, mento stretto
    (K, "M92 22 L102 44 L120 16 L118 46 L142 34 L136 56 L160 60 L158 74 L184 92 L165 94 L182 114 L161 111 L170 132 "
        "L149 127 L146 144 L126 158 L100 168 L74 158 L54 144 L51 127 L30 132 L39 111 L18 114 L35 94 L16 92 L42 74 "
        "L40 60 L64 56 L58 34 L82 46 Z", 0),
    # Riflessi sul ciuffo
    (W, "M104 50 L115 30 L113 52 L126 44 L112 64 L110 56 L102 70 Z", 0),
    (W, "M90 36 L97 52 L95 64 L88 50 Z", 0),
    (W, "M70 52 L82 60 L84 70 L74 62 Z", 0),
]
CHEEKS = both((W, "M164 98 L172 106 L158 103 Z", 0), (W, "M160 115 L163 123 L151 118 Z", 0))

MUZZLE = [
    (W, "M100 98 L112 112 L132 122 L138 136 L124 152 L100 161 L76 152 L62 136 L68 122 L88 112 Z", 0),
    # Naso
    (K, "M84 111 Q100 103 116 111 L110 122 L100 128 L90 122 Z", 0),
    (W, "M90 112 Q96 109 101 110 L97 114 Z", 0),
]
HATCH = both((K, "M127 126 L134 129", 1.6), (K, "M128 131 L135 135", 1.6), (K, "M127 136 L132 140", 1.6))


def eyes(mood):
    if mood == "Asleep":
        return both((W, "M112 94 Q130 108 154 90 L156 95 Q132 116 112 99 Z", 0),
                    (W, "M122 105 L120 111 L126 107 Z", 0), (W, "M134 106 L135 113 L139 105 Z", 0),
                    (W, "M146 100 L150 106 L150 98 Z", 0))
    if mood == "Worried":
        return both((W, "M112 88 L124 74 L146 78 L156 94 L146 106 L122 106 Z", 0),
                    (K, circle(133, 92, 6), 0), (W, circle(135, 90, 2), 0),
                    (W, "M112 74 L134 62 L152 70 L134 67 Z", 0),
                    (K, "M122 100 L127 104 M129 101 L133 105", 1.4))
    # Occhi grandi e aperti, angolo esterno appuntito: simpatico, mai minaccioso
    if mood == "Alert":
        eye, (x, y, r) = "M112 94 Q116 70 136 68 Q152 70 160 82 L153 100 Q134 112 116 104 Z", (133, 89, 10)
        lid = "M109 96 Q113 67 136 63 Q154 65 166 80 L158 82 Q149 73 136 73 Q121 74 115 94 Z"
        brow = "M112 62 Q124 48 146 54 L152 60 Q128 55 116 66 Z"
    else:
        eye, (x, y, r) = "M112 96 Q116 76 136 73 Q152 75 160 86 L153 102 Q134 112 116 105 Z", (134, 92, 12)
        lid = "M109 98 Q113 72 136 68 Q154 70 167 84 L159 86 Q149 78 136 78 Q121 79 115 96 Z"
        brow = "M116 69 Q130 58 150 65 L155 71 Q132 65 120 73 Z"
    return both((W, eye, 0), (K, circle(x, y, r), 0)) + [
        # I riflessi stanno dalla stessa parte nei due occhi
        *[(W, circle(cx - 3.5, y - 4, r * 0.38), 0) for cx in (x, 200 - x)],
        *[(W, circle(cx + 4, y + 4.5, r * 0.18), 0) for cx in (x, 200 - x)],
    ] + both((K, lid, 0), (W, brow, 0))


def mouth(mood):
    if mood == "Calm":  # sorriso aperto con le zanne
        return [(K, "M100 128 L100 133", 2.2),
                (K, "M70 129 Q84 137 100 132 Q116 137 130 129 Q126 153 100 156 Q74 153 70 129 Z", 0),
                (W, "M76 133 L86 135 L82 143 Z", 0), (W, "M124 133 L114 135 L118 143 Z", 0),
                (W, "M86 149 Q100 141 114 149 Q108 153 100 153.5 Q92 153 86 149 Z", 0)]
    if mood == "Alert":  # una piccola "o" con una zanna
        return [(K, "M100 128 L100 136", 2.2), (K, "M89 139 Q100 134 111 139 Q110 151 100 152 Q90 151 89 139 Z", 0),
                (W, "M104 138 L109 139 L107 144 Z", 0)]
    if mood == "Worried":  # la bocca spalancata tipica dei diavoli
        return [(K, "M74 134 L100 131 L126 134 L122 154 L100 163 L78 154 Z", 0),
                (W, "M79 135 L90 134 L86 145 Z", 0), (W, "M121 135 L110 134 L114 145 Z", 0),
                (W, "M88 157 L91 149 L96 159 Z", 0), (W, "M112 157 L109 149 L104 159 Z", 0)]
    return [(K, "M100 128 L100 136", 2.2), (K, "M84 138 Q91 145 100 138 Q109 145 116 138", 2.6),
            (K, "M108 141 L114 140 L112 147 Z", 0)]


# La zampa destra, sollevata a coprire l'occhio quando gli importi sono nascosti. Sale dal basso: sotto continua oltre il bordo.
PAW = ("M126 206 L122 124 Q104 112 105 92 Q105 78 114 78 Q117 64 128 66 Q136 57 146 66 Q158 63 161 77 "
       "Q172 82 170 98 Q168 114 157 123 L172 206 L172 360 L126 360 Z")


def paw():
    return [(W, PAW, 9), (K, PAW, 0), (W, "M121 80 Q121 88 124 95", 2.6), (W, "M137 71 Q136 82 137 92", 2.6),
            (W, "M153 78 Q152 87 149 94", 2.6)]


def extras(mood):
    if mood == "Worried":
        drop = "M176 44 Q190 64 178 70 Q164 68 176 44 Z"
        return [(W, drop, 0), (K, drop, 3)]
    if mood == "Asleep":  # la bolla al naso di chi dorme nei manga
        bubble = circle(127, 128, 15)
        return [(W, bubble, 0), (K, bubble, 3), (K, "M118 122 Q121 117 127 117", 2)]
    return []


def sleep():
    def z(x, y, s):
        return (f"M{x} {y} L{x + s} {y} L{x + s} {y + s * .26:g} L{x + s * .45:g} {y + s * .74:g} L{x + s} {y + s * .74:g} "
                f"L{x + s} {y + s} L{x} {y + s} L{x} {y + s * .74:g} L{x + s * .55:g} {y + s * .26:g} L{x} {y + s * .26:g} Z")
    return [(K, z(92, 30, 12), 0), (K, z(108, 12, 19), 0), (K, z(134, 26, 12), 0)]


def background(mood):
    return {"Calm": tone, "Alert": lambda: rays(60, 62, 0.034, 26), "Worried": gloom, "Asleep": sleep}[mood]()


def figure(mood):
    """Contorno bianco attorno alla figura, come un ritaglio adesivo: la stacca dallo sfondo."""
    return body(mood) + fit(eyes(mood) + extras(mood))


def svg(layers, disc=True):
    body = "".join(
        f'<path d="{d}" fill="{c}"/>' if not w else
        f'<path d="{d}" fill="none" stroke="{c}" stroke-width="{w}" stroke-linejoin="round" stroke-linecap="round"/>'
        for c, d, w in layers)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200"><clipPath id="c"><circle cx="100" cy="100" r="98"/>'
            f'</clipPath><g clip-path="url(#c)"><rect width="200" height="200" fill="#fff"/>{body}</g>'
            f'<circle cx="100" cy="100" r="97" fill="none" stroke="#2E2A26" stroke-width="5"/></svg>')


ANDROID = 'xmlns:android="http://schemas.android.com/apk/res/android"'


def kotlin():
    def rows(layers):
        return "\n".join(f'        Ink({"true" if c == W else "false"}, {w:g}f, "{d}"),' for c, d, w in layers)
    out = ["// Generato da tools/mascot.py: modificare quello, non questo file.", "package app.budgetmensile.ui", "",
           "import app.budgetmensile.Mood", "",
           "/** Un tracciato bianco o nero in uno spazio di 200×200; [stroke] zero significa riempito. */",
           "internal class Ink(val white: Boolean, val stroke: Float, val path: String)", "",
           "internal class Pose(val background: List<Ink>, val figure: List<Ink>, val eyes: List<Ink>, val front: List<Ink>)", "",
           "internal fun pose(mood: Mood): Pose = when (mood) {"]
    out += [f"    Mood.{m} -> {m.lower()}" for m in MOODS] + ["}", ""]
    for m in MOODS:
        out.append(f"private val {m.lower()} by lazy {{\n    Pose(")
        for part in (background(m), body(m), fit(eyes(m)), fit(extras(m))):
            out.append(f"    listOf(\n{rows(part)}\n    ),")
        out.append("    )\n}\n")
    out.append("/** Per battere le palpebre. */\ninternal val closedEyes by lazy {\n    listOf(\n" + rows(fit(eyes("Asleep"))) + "\n    )\n}\n")
    out.append("/** Le zampe sugli occhi: destra e sinistra, si muovono da sole. */\ninternal val paws by lazy {\n    listOf(")
    for part in (paw(), [(c, mirror(d), w) for c, d, w in paw()]):
        out.append(f"    listOf(\n{rows(fit(part))}\n    ),")
    out.append("    )\n}\n")
    return "\n".join(out)


def vector(layers, size=108, group=""):
    def path(c, d, w):
        ink = f'android:strokeColor="{c}" android:strokeWidth="{w}" android:strokeLineJoin="round" android:strokeLineCap="round"' if w else f'android:fillColor="{c}" android:fillType="evenOdd"'
        return f'        <path {ink} android:pathData="{d}" />\n'
    return (f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Generato da tools/mascot.py -->\n<vector {ANDROID}\n'
            f'    android:width="{size}dp" android:height="{size}dp" android:viewportWidth="108" android:viewportHeight="108">\n'
            f'    <group {group}>\n' + "".join(path(*l) for l in layers) + "    </group>\n</vector>\n")


def monochrome():
    """Per le icone a tema: una sola tinta, con i bianchi forati."""
    head = " ".join([HEAD[0][1], MUZZLE[0][1], MUZZLE[1][1]] + [d for _, d, w in eyes("Calm")[:4]])
    ear = ears("Calm")
    return fit([(K, f"{ear[0][1]} {ear[2][1]}", 0), (K, f"{ear[1][1]} {ear[3][1]}", 0), (K, f"{BODY[0][1]} {BODY[1][1]}", 0),
                (K, head, 0), (K, "M78 138 Q100 148 122 138", 3)])


def body(mood):
    outline = [(W, d, 9) for c, d, w in ears(mood)[:2] + HEAD[:1] + BODY[:1]]
    return fit(outline + BODY + ears(mood) + HEAD + CHEEKS + MUZZLE + HATCH + mouth(mood))


if __name__ == "__main__" and len(sys.argv) == 1:
    root = pathlib.Path(__file__).resolve().parent.parent
    (root / "composeApp/src/commonMain/kotlin/app/budgetmensile/ui/MascotArt.kt").write_text(kotlin())
    res = root / "androidApp/src/main/res/drawable"
    place = 'android:scaleX="0.38" android:scaleY="0.38" android:translateX="16" android:translateY="14"'
    (res / "ic_mascot.xml").write_text(vector(body("Calm") + fit(eyes("Calm")), group=place))
    (res / "ic_mascot_mono.xml").write_text(vector(monochrome(), group=place))
    (res / "ic_background.xml").write_text(vector(
        [(W, "M0 0 L200 0 L200 200 L0 200 Z", 0)] + tone(square=True), group='android:scaleX="0.54" android:scaleY="0.54"'))


if __name__ == "__main__" and len(sys.argv) > 2 and sys.argv[1] == "anteprima":
    for m in MOODS:
        pathlib.Path(sys.argv[2], f"{m}.svg").write_text(svg(background(m) + figure(m)))
        hiding = fit(paw() + [(c, mirror(d), w) for c, d, w in paw()])
        pathlib.Path(sys.argv[2], f"{m}-zampe.svg").write_text(svg(background(m) + figure(m) + hiding))

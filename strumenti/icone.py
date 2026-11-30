"""Icone di SolidOS per il telefono, nello stile del video (iOS): tessera arrotondata a «squircle»,
sfumatura morbida, riflesso leggero in alto, disegno bianco pulito con una piccola ombra.
Uso: python3 strumenti/icone.py <cartella> → scrive icone.html; poi lo si fotografa con Chrome."""
import sys

SQ = "M23 0H77C91 0 100 9 100 23V77C100 91 91 100 77 100H23C9 100 0 91 0 77V23C0 9 9 0 23 0Z"
n = [0]


def gid():
    n[0] += 1
    return f"g{n[0]}"


def fondo(alto, basso, angolo=None):
    i = gid()
    x2, y2 = ("1", "1") if angolo else ("0", "1")
    return (f'<defs><linearGradient id="{i}" x1="0" y1="0" x2="{x2}" y2="{y2}"><stop offset="0" stop-color="{alto}"/><stop offset="1" stop-color="{basso}"/></linearGradient></defs>'
            f'<path d="{SQ}" fill="url(#{i})"/>')


def riflesso():
    i = gid()
    return (f'<defs><linearGradient id="{i}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#fff" stop-opacity=".28"/><stop offset=".5" stop-color="#fff" stop-opacity="0"/></linearGradient></defs>'
            f'<path d="{SQ}" fill="url(#{i})"/>')


OMBRA = '<defs><filter id="om" x="-20%" y="-20%" width="140%" height="140%"><feDropShadow dx="0" dy="1.2" stdDeviation="1.2" flood-color="#000" flood-opacity=".22"/></filter></defs>'


def g(contenuto):
    return f'<g filter="url(#om)">{contenuto}</g>'


CORNETTA = ("M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72"
            "c.13.96.36 1.9.7 2.81a2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45c.91.34 1.85.57 2.81.7A2 2 0 0 1 22 16.92z")

ICONE = {
    "telefono": lambda: fondo("#6EF58C", "#13C443") + g(f'<g transform="translate(23 23) scale(2.25)"><path fill="#fff" d="{CORNETTA}"/></g>'),
    "messaggi": lambda: fondo("#6EF58C", "#13C443") + g('<path d="M50 22c-19.9 0-36 12.5-36 28 0 8.7 5.1 16.5 13.1 21.6-.6 4.6-3 8.7-6.6 11.4 7.4.6 14.5-1.9 19.5-6.4 3.2.8 6.6 1.3 10 1.3 19.9 0 36-12.5 36-28S69.9 22 50 22z" fill="#fff"/>'),
    "videochiamate": lambda: fondo("#6EF58C", "#13C443") + g('<rect x="17" y="33" width="44" height="34" rx="9" fill="#fff"/><path d="M64 45l19-11v32L64 55z" fill="#fff"/>'),
    "fotocamera": lambda: fondo("#F2F2F7", "#A8A8B0") + riflesso() + g('<path d="M22 37a6 6 0 0 1 6-6h9l5-7h16l5 7h9a6 6 0 0 1 6 6v29a6 6 0 0 1-6 6H28a6 6 0 0 1-6-6z" fill="#3A3A3C"/>'
                                                       '<circle cx="50" cy="51" r="13" fill="#1C1C1E" stroke="#8E8E93" stroke-width="3"/><circle cx="50" cy="51" r="6" fill="#2C3E66"/><circle cx="70" cy="38" r="2.5" fill="#FFD60A"/>'),
    "foto": lambda: '<path d="' + SQ + '" fill="#fff"/>' + "".join(
        f'<ellipse cx="50" cy="31" rx="9.5" ry="15" fill="{c}" opacity=".85" transform="rotate({k * 45} 50 50)"/>'
        for k, c in enumerate(["#FFB800", "#FF8A00", "#FF3B30", "#E8337A", "#AF52DE", "#3478F6", "#34C7E8", "#4CD964"])),
    "calendario": lambda: '<path d="' + SQ + '" fill="#fff"/>',
    "orologio": lambda: fondo("#2C2C2E", "#000000"),
    "note": lambda: '<path d="' + SQ + '" fill="#fff"/>' + f'<path d="M0 50C0 12 12 0 50 0S100 12 100 50V27H0Z" fill="url(#{gid()}n)"/>'.replace(
        f'url(#g{n[0]}n)', 'url(#notetop)') + '<defs><linearGradient id="notetop" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFE16B"/><stop offset="1" stop-color="#FFCC00"/></linearGradient></defs>'
        + "".join(f'<rect x="14" y="{y}" width="72" height="1.6" fill="#D8D8DC"/>' for y in (44, 56, 68, 80))
        + '<g fill="#BDBDC2">' + "".join(f'<circle cx="{x}" cy="34" r="1.3"/>' for x in range(13, 90, 5)) + '</g>',
    "promemoria": lambda: '<path d="' + SQ + '" fill="#fff"/>' + "".join(
        f'<circle cx="25" cy="{y}" r="6.5" fill="{c}"/><circle cx="25" cy="{y}" r="3.6" fill="#fff"/><rect x="38" y="{y - 1.6}" width="42" height="3.2" rx="1.6" fill="#D1D1D6"/>'
        for y, c in ((30, "#0A84FF"), (50, "#FF3B30"), (70, "#FF9500"))),
    "mail": lambda: fondo("#5AC8FA", "#1A73E8") + g('<rect x="18" y="29" width="64" height="44" rx="7" fill="#fff"/><path d="M20 32l30 23 30-23" fill="none" stroke="#7FB2F0" stroke-width="3.4" stroke-linejoin="round"/>'),
    "web": lambda: '<path d="' + SQ + '" fill="#fff"/>' + f'<defs><linearGradient id="saf" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3FC1FF"/><stop offset="1" stop-color="#1062E6"/></linearGradient></defs>'
        '<circle cx="50" cy="50" r="38" fill="url(#saf)"/>' + "".join(f'<rect x="49.3" y="14" width="1.4" height="{6 if k % 2 == 0 else 3.5}" fill="#fff" transform="rotate({k * 15} 50 50)"/>' for k in range(24))
        + '<path d="M50 50L71 29 55 55z" fill="#FF3B30"/><path d="M50 50L29 71 45 45z" fill="#fff"/>',
    "mappe": lambda: '<path d="' + SQ + '" fill="#E9F3DD"/>' + '<path d="M0 62C25 55 40 72 100 48V100H0Z" fill="#CDE8B8"/><path d="M58 0L36 100" stroke="#FFD24D" stroke-width="10"/>'
        '<path d="M0 34L100 52" stroke="#fff" stroke-width="7"/><path d="M28 78C40 66 52 60 66 40" fill="none" stroke="#0A84FF" stroke-width="5" stroke-linecap="round"/>'
        '<circle cx="66" cy="38" r="9" fill="#FF3B30"/><circle cx="66" cy="38" r="3.6" fill="#fff"/>',
    "meteo": lambda: fondo("#4BB6FF", "#1C67E6") + '<circle cx="38" cy="38" r="14" fill="#FFD60A"/>' + g('<path d="M30 74a14 14 0 0 1 2.5-27.8A18 18 0 0 1 67 50a12 12 0 0 1 3 24z" fill="#fff"/>'),
    "musica": lambda: fondo("#FF6E86", "#F81E40") + g('<path d="M41 28l32-7v40.5a8.5 8.5 0 1 1-5-7.7V34l-22 5v29.5a8.5 8.5 0 1 1-5-7.7z" fill="#fff"/>'),
    "impostazioni": lambda: fondo("#D1D1D6", "#8E8E93") + riflesso() + '<g transform="translate(50 50)">' + "".join(
        f'<rect x="-4.5" y="-35" width="9" height="12" rx="2" fill="#4A4A4E" transform="rotate({k * 30})"/>' for k in range(12))
        + '<circle r="27" fill="#4A4A4E"/><circle r="20" fill="#C7C7CC"/><circle r="13" fill="#4A4A4E"/><circle r="7" fill="#C7C7CC"/></g>',
    "calcolatrice": lambda: fondo("#3A3A3C", "#1C1C1E") + "".join(
        f'<circle cx="{x}" cy="{y}" r="8.4" fill="{"#FF9F0A" if x == 72 else ("#A5A5AA" if y == 28 else "#505055")}"/>' for y in (28, 50, 72) for x in (28, 50, 72)),
    "contatti": lambda: fondo("#E5E5EA", "#BDBDC4") + '<rect x="82" y="22" width="6" height="14" rx="2" fill="#FF9F0A"/><rect x="82" y="40" width="6" height="14" rx="2" fill="#34C759"/><rect x="82" y="58" width="6" height="14" rx="2" fill="#0A84FF"/>'
        + g('<circle cx="47" cy="40" r="13" fill="#8E8E93"/><path d="M22 78a25 22 0 0 1 50 0z" fill="#8E8E93"/>'),
    "dove": lambda: fondo("#5BE584", "#16B74A") + '<circle cx="50" cy="50" r="30" fill="none" stroke="#fff" stroke-width="7"/><circle cx="50" cy="50" r="16" fill="none" stroke="#fff" stroke-opacity=".6" stroke-width="5"/>'
        + '<circle cx="50" cy="50" r="7" fill="#0A84FF" stroke="#fff" stroke-width="3"/>',
    "file": lambda: '<path d="' + SQ + '" fill="#fff"/>' + '<defs><linearGradient id="fil" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#6CC4FF"/><stop offset="1" stop-color="#1A7CF5"/></linearGradient></defs>'
        '<path d="M16 32a6 6 0 0 1 6-6h16l7 7h33a6 6 0 0 1 6 6v3H16z" fill="#1466DB"/><rect x="16" y="38" width="68" height="40" rx="7" fill="url(#fil)"/>',
    "password": lambda: fondo("#7DC7FF", "#2D7BEF") + g('<circle cx="38" cy="44" r="14" fill="none" stroke="#fff" stroke-width="7"/><path d="M48 53l22 22M60 65l6-6M66 71l6-6" stroke="#fff" stroke-width="7" stroke-linecap="round"/>'),
    "registratore": lambda: fondo("#2C2C2E", "#000000") + "".join(
        f'<rect x="{15 + k * 7.6}" y="{50 - h / 2}" width="4.2" height="{h}" rx="2.1" fill="{"#FF453A" if k in (5, 6) else "#fff"}"/>' for k, h in enumerate((10, 18, 30, 44, 26, 52, 38, 20, 32, 14))),
    "store": lambda: fondo("#3ED0FF", "#0B6BF2") + g('<path d="M42 24l20 36M58 24L34 66M28 60h44M66 66l6 10" stroke="#fff" stroke-width="7" stroke-linecap="round" fill="none"/>'),
    "vicina": lambda: fondo("#5AC8FA", "#0A6CF0") + g('<path d="M26 58a26 26 0 0 1 48 0M34 62a17 17 0 0 1 32 0M42 66a8 8 0 0 1 16 0" fill="none" stroke="#fff" stroke-width="5.5" stroke-linecap="round"/><path d="M50 66v14" stroke="#fff" stroke-width="5.5" stroke-linecap="round"/>'),
    "wallet": lambda: fondo("#2C2C2E", "#000000") + "".join(f'<rect x="17" y="{y}" width="66" height="38" rx="7" fill="{c}"/>' for c, y in (("#FF9F0A", 22), ("#34C759", 32), ("#0A84FF", 42)))
        + '<path d="M17 58h66v16a7 7 0 0 1-7 7H24a7 7 0 0 1-7-7z" fill="#1C1C1E"/>',
    "documenti": lambda: fondo("#FFB340", "#FF8A00") + g('<path d="M30 20h28l14 14v42a5 5 0 0 1-5 5H30a5 5 0 0 1-5-5V25a5 5 0 0 1 5-5z" fill="#fff"/><path d="M58 20v10a4 4 0 0 0 4 4h10z" fill="#FFE2B8"/>'
        + "".join(f'<rect x="33" y="{y}" width="{w}" height="3.4" rx="1.7" fill="#FFB340"/>' for y, w in ((44, 30), (53, 30), (62, 30), (71, 20)))),
}

if __name__ == "__main__":
    pezzi = []
    for nome, f in ICONE.items():
        corpo = f()
        pezzi.append(f'<div class="i" id="{nome}"><svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100" width="192" height="192">{OMBRA}<clipPath id="c{nome}"><path d="{SQ}"/></clipPath><g clip-path="url(#c{nome})">{corpo}</g></svg></div>')
    html = ('<html><body style="margin:0;background:transparent"><style>.i{width:192px;height:192px;float:left}</style>' + "".join(pezzi) + "</body></html>")
    open(sys.argv[1] + "/icone.html", "w").write(html)
    print(" ".join(ICONE))

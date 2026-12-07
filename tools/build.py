"""Monta o jogo em UM arquivo HTML jogável offline (jogo/criaturas-do-brasil.html).

Uso: python3 -I tools/build.py
 - gera jogo/src/bestiario.js a partir de jogo/dados/bestiario.json + atlas.json + tamanhos.json
 - embute os scripts e os atlas (base64) dentro do HTML.
"""
import base64
import json
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
JOGO = RAIZ / "jogo"
REGIOES = ["amazonia", "caatinga", "cerrado", "pantanal", "mata", "pampa"]


def gerar_bestiario() -> None:
    base = json.loads((JOGO / "dados" / "bestiario.json").read_text(encoding="utf-8"))
    tam = json.loads((RAIZ / "tools" / "sprites" / "tamanhos.json").read_text(encoding="utf-8"))
    atlas = json.loads((JOGO / "assets" / "atlas.json").read_text(encoding="utf-8"))
    out = []
    for c in base:
        n = str(c["n"])
        out.append({**c, "regiao": REGIOES[(c["n"] - 1) // 10], "tam": tam[n]["tam"], "corpo": tam[n]["corpo"],
                    "olha": tam[n]["olha"], "mundo": atlas[n]["mundo"], "retrato": atlas[n]["retrato"]})
    js = ("/** Bestiário oficial (nomes e tipos do README do Felipe). GERADO por tools/build.py — edite jogo/dados/bestiario.json.\n"
          " *  mundo/retrato = [x,y,w,h] nos atlas; tam P/M/G; corpo = plano de animação; olha = para onde o desenho olha. */\n"
          "var BESTIARIO=" + json.dumps(out, ensure_ascii=False, separators=(",", ":")).replace("},{", "},\n{") + ";\n")
    (JOGO / "src" / "bestiario.js").write_text(js, encoding="utf-8")


def montar() -> None:
    html = (JOGO / "index.html").read_text(encoding="utf-8")
    import re
    for nome in re.findall(r'<script src="src/([\w-]+)\.js"></script>', html):
        tag = f'<script src="src/{nome}.js"></script>'
        js = (JOGO / "src" / f"{nome}.js").read_text(encoding="utf-8")
        html = html.replace(tag, "<script>\n" + js.replace("</script", "<\\/script") + "\n</script>")
    srcs = {}
    for arq in sorted((JOGO / "assets").glob("atlas_*.png")):
        k = arq.stem[len("atlas_"):]
        b = base64.b64encode(arq.read_bytes()).decode()
        srcs[k] = "data:image/png;base64," + b
    html = html.replace("<!--ATLAS-->", "<script>window.ATLAS_SRC=" + json.dumps(srcs) + ";</script>")
    destino = JOGO / "criaturas-do-brasil.html"
    destino.write_text(html, encoding="utf-8")
    print("ok", destino, round(destino.stat().st_size / 1024), "KB")


if __name__ == "__main__":
    gerar_bestiario()
    montar()

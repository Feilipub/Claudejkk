"""Converte as folhas de caminhada geradas por IA (herói, treinador, treinadora) em
sprites de humanos no MESMO traço das 60 criaturas (fundo removido, redução com
escala comum por folha, paleta mestra, até 15 cores por quadro, contorno 1 px).

Uso:
    python3 -I tools/sprites/converter_humanos.py jogo/arte-origem jogo/assets

Entrada: <origem>/heroi-folha-ia.png, treinador-folha-ia.png, treinadora-folha-ia.png
         (1024x1152: 4 colunas x 4 linhas, célula 256x288; linhas = baixo, esq, dir, cima)
         e prof-ipe-retrato-ia.png (retrato de frente).
Saída:   atlas_humanos.png + atlas_humanos.json:
         para cada visual, 4 direções x 4 quadros (célula 28x32, pés no centro inferior)
         na ordem Emerald [parado, pé esq., parado/passagem, pé dir.] e um retrato 32x32.
Variantes de roupa/cabelo são trocas de paleta programáticas sobre as 3 folhas.
"""
import importlib.util
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

AQUI = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("cc", AQUI / "converter_criaturas.py")
cc = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cc)

CEL_W, CEL_H = 28, 32
ALTURA = 32          # altura do humano no mundo (2 tiles)
RET = 32             # retrato (rosto)
DIRS = ["baixo", "esq", "dir", "cima"]

# ----------------------------------------------------------------------------
# Trocas de paleta (em HSV, sobre a arte original, antes de reduzir)
# cada regra: (nome, seletor, alvo)
#   seletor: dict com h=(h0,h1) em graus (pode cruzar 360), s=(s0,s1), v=(v0,v1),
#            faixa=(y0,y1) fração vertical do quadro (0 topo .. 1 pés)
#   alvo:    dict com h=novo matiz (graus) | ds=fator de saturação | dv=fator de valor
#            | s=saturação fixa | v=valor fixo
# ----------------------------------------------------------------------------
JAQ_AZUL = dict(h=(195, 245), s=(0.35, 1), v=(0.2, 1))            # jaqueta do herói
BONE_VERDE = dict(h=(80, 160), s=(0.3, 1), v=(0.2, 1), faixa=(0, 0.3))
CAM_VERM = dict(h=(345, 20), s=(0.45, 1), v=(0.3, 1), faixa=(0.2, 0.7))   # jaqueta do treinador
BONE_PRETO = dict(h=(0, 360), s=(0, 1), v=(0, 0.28), faixa=(0, 0.22))     # boné preto do treinador
CAB_CASTANHO = dict(h=(10, 40), s=(0.35, 1), v=(0.15, 0.7), faixa=(0, 0.42))
BLUSA_AMARELA = dict(h=(38, 68), s=(0.4, 1), v=(0.45, 1), faixa=(0.15, 0.6))
SAIA_AZUL = dict(h=(195, 240), s=(0.3, 1), v=(0.15, 1), faixa=(0.45, 0.8))
PELE = dict(h=(8, 40), s=(0.15, 0.6), v=(0.6, 1))
BOTA_MARROM = dict(h=(10, 35), s=(0.45, 1), v=(0.25, 0.75), faixa=(0.7, 1))

VISUAIS = {
    # nome: (folha, [regras])
    "heroi":      ("heroi", []),
    "menino2":    ("treinador", []),
    "menina":     ("treinadora", []),
    "heroina":    ("treinadora", [(BLUSA_AMARELA, dict(h=345, ds=0.9)), (SAIA_AZUL, dict(h=225, dv=0.8))]),
    "prof":       ("treinador", [(CAM_VERM, dict(s=0.04, v=0.95)), (CAB_CASTANHO, dict(h=125, ds=1.0, dv=0.9)),
                                 (BONE_PRETO, dict(h=125, s=0.6, v=0.45))]),
    "guardiao":   ("treinador", [(CAM_VERM, dict(h=140, ds=0.9, dv=0.75)), (PELE, dict(dv=0.72, ds=1.3)),
                                 (BONE_PRETO, dict(h=42, s=0.75, v=0.7))]),
    "guardia":    ("treinadora", [(BLUSA_AMARELA, dict(h=140, ds=0.9, dv=0.8)), (CAB_CASTANHO, dict(s=0.1, v=0.12)),
                                  (SAIA_AZUL, dict(h=30, ds=0.7, dv=0.7)), (PELE, dict(dv=0.8, ds=1.2))]),
    "cinzento":   ("treinador", [(CAM_VERM, dict(s=0.04, dv=0.55)), (CAB_CASTANHO, dict(s=0.05, v=0.15))]),
    "morador":    ("treinador", [(CAM_VERM, dict(h=275, ds=0.6)), (CAB_CASTANHO, dict(s=0.05, v=0.62)),
                                 (BONE_PRETO, dict(s=0.05, v=0.62))]),
    "lojista":    ("treinadora", [(BLUSA_AMARELA, dict(h=22, ds=1.0)), (CAB_CASTANHO, dict(s=0.05, v=0.7))]),
    "vovo":       ("treinador", [(CAM_VERM, dict(h=40, ds=0.3, dv=1.1)), (CAB_CASTANHO, dict(s=0.03, v=0.9)),
                                 (BONE_PRETO, dict(h=40, s=0.25, v=0.8))]),
    "vaqueiro":   ("treinador", [(CAM_VERM, dict(h=28, ds=0.85, dv=0.62)), (BONE_PRETO, dict(h=28, s=0.7, v=0.45))]),
    "pescador":   ("treinador", [(CAM_VERM, dict(h=200, ds=0.6, dv=1.05)), (BONE_PRETO, dict(h=48, s=0.6, v=0.8))]),
    "crianca":    ("treinadora", [(BLUSA_AMARELA, dict(h=170, ds=0.8)), (SAIA_AZUL, dict(h=20, ds=0.8))]),
    "biologa":    ("treinadora", [(BLUSA_AMARELA, dict(s=0.03, v=0.95)), (CAB_CASTANHO, dict(s=0.1, v=0.12))]),
    "enfermeira": ("treinadora", [(BLUSA_AMARELA, dict(h=335, ds=0.6, dv=1.05)), (SAIA_AZUL, dict(s=0.04, v=0.95))]),
}
ESCALA_VISUAL = {"crianca": 0.86}


def rgb_para_hsv(a):
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    mx = a.max(-1); mn = a.min(-1); d = mx - mn
    h = np.zeros_like(mx)
    m = d > 1e-6
    rc = np.where(m, (mx - r) / np.where(m, d, 1), 0); gc = np.where(m, (mx - g) / np.where(m, d, 1), 0); bc = np.where(m, (mx - b) / np.where(m, d, 1), 0)
    h = np.where(mx == r, bc - gc, np.where(mx == g, 2 + rc - bc, 4 + gc - rc))
    h = (h / 6) % 1
    s = np.where(mx > 0, d / np.where(mx > 0, mx, 1), 0)
    return h, s, mx


def hsv_para_rgb(h, s, v):
    i = np.floor(h * 6).astype(int) % 6; f = h * 6 - np.floor(h * 6)
    p = v * (1 - s); q = v * (1 - s * f); t = v * (1 - s * (1 - f))
    r = np.choose(i, [v, q, p, p, t, v]); g = np.choose(i, [t, v, v, q, p, p]); b = np.choose(i, [p, p, t, v, v, q])
    return np.stack([r, g, b], -1)


def recolorir(img, regras):
    """Aplica as regras de troca de paleta num quadro RGBA (float 0..1)."""
    a = np.asarray(img).astype(np.float32) / 255
    rgb, al = a[..., :3], a[..., 3]
    h, s, v = rgb_para_hsv(rgb)
    H, W = al.shape
    ys = (np.arange(H) / H)[:, None].repeat(W, 1)
    for sel, alvo in regras:
        h0, h1 = sel.get("h", (0, 360))
        hd = h * 360
        mh = (hd >= h0) & (hd <= h1) if h0 <= h1 else (hd >= h0) | (hd <= h1)
        s0, s1 = sel.get("s", (0, 1)); v0, v1 = sel.get("v", (0, 1)); f0, f1 = sel.get("faixa", (0, 1))
        m = (al > 0.5) & mh & (s >= s0) & (s <= s1) & (v >= v0) & (v <= v1) & (ys >= f0) & (ys <= f1)
        if not m.any():
            continue
        hn, sn, vn = h.copy(), s.copy(), v.copy()
        if "h" in alvo: hn[m] = (alvo["h"] / 360) % 1
        if "s" in alvo: sn[m] = alvo["s"]
        if "ds" in alvo: sn[m] = np.clip(s[m] * alvo["ds"], 0, 1)
        if "v" in alvo: vn[m] = alvo["v"] * (0.55 + 0.45 * v[m] / max(v[m].max(), 1e-6))  # mantém o sombreado
        if "dv" in alvo: vn[m] = np.clip(v[m] * alvo["dv"], 0, 1)
        novo = hsv_para_rgb(hn, sn, vn)
        rgb = np.where(m[..., None], novo, rgb)
        h, s, v = rgb_para_hsv(rgb)
    out = np.dstack([np.clip(rgb, 0, 1), al])
    return Image.fromarray((out * 255).astype(np.uint8))


def cortar_folha(caminho):
    im = Image.open(caminho).convert("RGBA")
    bg = Image.new("RGBA", im.size, (255, 255, 255, 255)); bg.alpha_composite(im)
    cels = []
    for r in range(4):
        linha = []
        for c in range(4):
            cel = bg.crop((c * 256, r * 288, (c + 1) * 256, (r + 1) * 288))
            linha.append(cc.realcar(cc.remover_fundo(cel)))
        cels.append(linha)
    return cels


def reduzir_escala(img, escala):
    """Reduz com fator fixo (todos os quadros de uma folha com a mesma escala)."""
    bbox = img.getchannel("A").point(lambda v: 255 if v > 0 else 0).getbbox()
    rec = img.crop(bbox)
    w, h = rec.size
    nw, nh = max(1, round(w * escala)), max(1, round(h * escala))
    a = np.asarray(rec).astype(np.float32) / 255
    a[..., :3] *= a[..., 3:4]
    pm = Image.fromarray((a * 255).astype(np.uint8))
    r = np.asarray(pm.resize((nw, nh), Image.BOX)).astype(np.float32) / 255
    al = r[..., 3:4]
    rgb = np.where(al > 0, r[..., :3] / np.maximum(al, 1e-6), 0)
    alpha = (al[..., 0] > 0.5).astype(np.float32)
    return Image.fromarray((np.dstack([np.clip(rgb, 0, 1), alpha]) * 255).astype(np.uint8))


def ordem_quadros(linha, dir_):
    """Ordem Emerald: [parado, pé esquerdo, parado/passagem, pé direito]."""
    if dir_ == "baixo":
        esp = linha[1].transpose(Image.FLIP_LEFT_RIGHT)
        return [linha[0], linha[1], linha[0], esp]
    return [linha[0], linha[1], linha[2], linha[3]]


def main():
    origem, saida = Path(sys.argv[1]), Path(sys.argv[2])
    saida.mkdir(parents=True, exist_ok=True)
    folhas = {n: cortar_folha(origem / f"{n}-folha-ia.png") for n in ["heroi", "treinador", "treinadora"]}
    print("folhas cortadas", file=sys.stderr)

    # escala comum por folha: o quadro parado de frente fica com ALTURA px (menos 2 do contorno)
    escalas = {}
    for n, cels in folhas.items():
        bbox = cels[0][0].getchannel("A").point(lambda v: 255 if v > 0 else 0).getbbox()
        escalas[n] = (ALTURA - 2) / (bbox[3] - bbox[1])

    # quadros reduzidos de todos os visuais (antes da paleta)
    quadros = {}
    for vis, (folha, regras) in VISUAIS.items():
        esc = escalas[folha] * ESCALA_VISUAL.get(vis, 1)
        quadros[vis] = {}
        for di, d in enumerate(DIRS):
            linha = [recolorir(q, regras) if regras else q for q in folhas[folha][di]]
            quadros[vis][d] = [reduzir_escala(q, esc) for q in ordem_quadros(linha, d)]
        # retrato: rosto do quadro parado de frente, em escala maior
        frente = recolorir(folhas[folha][0][0], regras) if regras else folhas[folha][0][0]
        grande = reduzir_escala(frente, escalas[folha] * 3)
        cabeca = grande.crop(((grande.width - RET + 2) // 2, 0, (grande.width - RET + 2) // 2 + RET - 2, RET - 2))
        quadros[vis]["retrato"] = cabeca
        print("visual", vis, file=sys.stderr)

    # paleta mestra dos humanos
    amostras = []
    for vis in quadros:
        for d in DIRS:
            for q in quadros[vis][d]:
                a = np.asarray(q).astype(np.float32); amostras.append(a[a[..., 3] > 0][:, :3])
    todas = np.concatenate(amostras)
    rng = np.random.default_rng(3)
    todas = todas[rng.choice(len(todas), min(30000, len(todas)), replace=False)]
    paleta = cc.kmeans(todas, 40)

    # retrato do professor (arte própria)
    prof = Image.open(origem / "prof-ipe-retrato-ia.png").convert("RGBA")
    bgp = Image.new("RGBA", prof.size, (255, 255, 255, 255)); bgp.alpha_composite(prof)
    prof_limpo = cc.realcar(cc.recortar(cc.remover_fundo(bgp)))
    prof_ret = cc.contorno(cc.quantizar(cc.reduzir(prof_limpo, 62), paleta))

    # monta o atlas: uma linha por visual: 16 quadros (28x32) + retrato (32x32)
    visuais = list(VISUAIS)
    largura = 16 * CEL_W + RET + 4
    altura = len(visuais) * CEL_H + prof_ret.height + 2
    atlas = Image.new("RGBA", (largura, altura), (0, 0, 0, 0))
    info = {"celula": [CEL_W, CEL_H], "dirs": DIRS, "visuais": {}}
    for vi, vis in enumerate(visuais):
        y = vi * CEL_H
        for di, d in enumerate(DIRS):
            for qi, q in enumerate(quadros[vis][d]):
                s = cc.contorno(cc.quantizar(q, paleta))
                x = (di * 4 + qi) * CEL_W
                atlas.paste(s, (x + (CEL_W - s.width) // 2, y + CEL_H - s.height))
        r = cc.contorno(cc.quantizar(quadros[vis]["retrato"], paleta))
        atlas.paste(r, (16 * CEL_W + 2, y))
        info["visuais"][vis] = {"linha": vi, "retrato": [16 * CEL_W + 2, y, r.width, r.height]}
    atlas.paste(prof_ret, (0, len(visuais) * CEL_H + 2))
    info["retratoProf"] = [0, len(visuais) * CEL_H + 2, prof_ret.width, prof_ret.height]
    atlas.save(saida / "atlas_humanos.png", optimize=True)
    (saida / "atlas_humanos.json").write_text(json.dumps(info), encoding="utf-8")
    print("ok", saida / "atlas_humanos.png", atlas.size)


if __name__ == "__main__":
    main()

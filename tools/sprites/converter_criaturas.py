"""Converte as 60 artes conceituais do bestiário em sprites pixel art de traço único.

Uso:
    python3 -I tools/sprites/converter_criaturas.py <pasta_criaturas> <pasta_saida>

O que faz com cada desenho (o mesmo processo para todos, por isso o traço fica igual):
  1. remove o fundo branco (preenchimento a partir das bordas);
  2. recorta e reduz para a caixa do tamanho da criatura (P/M/G);
  3. mapeia para UMA paleta mestra compartilhada (64 cores, k-means sobre as 60);
  4. limita cada sprite a 15 cores (regra do GBA);
  5. aplica o mesmo contorno escuro de 1 px (estilo Emerald) e um realce de luz.
Gera: atlas_mundo.png (sprites do mapa), atlas_retrato.png (Brasilex/menus)
e atlas.json com as posições.
"""
import json
import re
import sys
from collections import deque
from pathlib import Path

import numpy as np
from PIL import Image, ImageEnhance

# Tamanho de cada criatura no mundo (altura máx. em px do sprite nativo).
# Herói = 24 px de altura. P = pequena, M = média, G = grande.
TAMANHO = {"P": 20, "M": 26, "G": 32}
CAIXA_RETRATO = 64
CONTORNO = (24, 16, 32)


def remover_fundo(img: Image.Image) -> Image.Image:
    a = np.asarray(img.convert("RGB")).astype(np.int16)
    h, w, _ = a.shape
    mx = a.max(axis=2)
    mn = a.min(axis=2)
    claro = (mn > 228) & ((mx - mn) < 22)
    fundo = np.zeros((h, w), bool)
    q = deque()
    for x in range(w):
        for y in (0, h - 1):
            if claro[y, x] and not fundo[y, x]:
                fundo[y, x] = True
                q.append((y, x))
    for y in range(h):
        for x in (0, w - 1):
            if claro[y, x] and not fundo[y, x]:
                fundo[y, x] = True
                q.append((y, x))
    while q:
        y, x = q.popleft()
        for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            ny, nx = y + dy, x + dx
            if 0 <= ny < h and 0 <= nx < w and claro[ny, nx] and not fundo[ny, nx]:
                fundo[ny, nx] = True
                q.append((ny, nx))
    # halo branco: descasca pixels claros encostados no fundo (6 passadas)
    quase = (mn > 200) & ((mx - mn) < 30)
    for _ in range(6):
        viz = np.zeros_like(fundo)
        viz[1:] |= fundo[:-1]
        viz[:-1] |= fundo[1:]
        viz[:, 1:] |= fundo[:, :-1]
        viz[:, :-1] |= fundo[:, 1:]
        fundo |= viz & quase
    alpha = np.where(fundo, 0, 255).astype(np.uint8)
    out = np.dstack([a.astype(np.uint8), alpha])
    return Image.fromarray(out, "RGBA")


def recortar(img: Image.Image) -> Image.Image:
    bbox = img.getchannel("A").point(lambda v: 255 if v > 0 else 0).getbbox()
    return img.crop(bbox)


def reduzir(img: Image.Image, alvo: int) -> Image.Image:
    w, h = img.size
    s = alvo / max(w, h)
    nw, nh = max(1, round(w * s)), max(1, round(h * s))
    # premultiplica para não vazar o branco do fundo nas bordas
    a = np.asarray(img).astype(np.float32) / 255
    a[..., :3] *= a[..., 3:4]
    pm = Image.fromarray((a * 255).astype(np.uint8), "RGBA")
    r = np.asarray(pm.resize((nw, nh), Image.BOX)).astype(np.float32) / 255
    al = r[..., 3:4]
    rgb = np.where(al > 0, r[..., :3] / np.maximum(al, 1e-6), 0)
    alpha = (al[..., 0] > 0.5).astype(np.float32)
    out = np.dstack([np.clip(rgb, 0, 1), alpha])
    return Image.fromarray((out * 255).astype(np.uint8), "RGBA")


def realcar(img: Image.Image) -> Image.Image:
    rgb = img.convert("RGB")
    rgb = ImageEnhance.Color(rgb).enhance(1.25)
    rgb = ImageEnhance.Contrast(rgb).enhance(1.15)
    out = rgb.convert("RGBA")
    out.putalpha(img.getchannel("A"))
    return out


def kmeans(px: np.ndarray, k: int, it: int = 25, seed: int = 7) -> np.ndarray:
    rng = np.random.default_rng(seed)
    c = px[rng.choice(len(px), k, replace=False)].astype(np.float32)
    for _ in range(it):
        d = ((px[:, None, :] - c[None, :, :]) ** 2).sum(-1)
        lab = d.argmin(1)
        for j in range(k):
            m = px[lab == j]
            if len(m):
                c[j] = m.mean(0)
    return c


def quantizar(img: Image.Image, paleta: np.ndarray, max_cores: int = 15) -> Image.Image:
    a = np.asarray(img).astype(np.float32)
    rgb, al = a[..., :3], a[..., 3]
    m = al > 0
    px = rgb[m]
    d = ((px[:, None, :] - paleta[None]) ** 2).sum(-1)
    lab = d.argmin(1)
    usados, cont = np.unique(lab, return_counts=True)
    if len(usados) > max_cores:
        manter = usados[np.argsort(-cont)[:max_cores]]
        sub = paleta[manter]
        d2 = ((px[:, None, :] - sub[None]) ** 2).sum(-1)
        lab = manter[d2.argmin(1)]
    novo = rgb.copy()
    novo[m] = paleta[lab]
    out = np.dstack([novo, al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def contorno(img: Image.Image) -> Image.Image:
    a = np.asarray(img).copy()
    h, w = a.shape[:2]
    pad = np.zeros((h + 2, w + 2, 4), np.uint8)
    pad[1:-1, 1:-1] = a
    al = pad[..., 3] > 0
    viz = np.zeros_like(al)
    for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        viz |= np.roll(np.roll(al, dy, 0), dx, 1)
    borda = viz & ~al
    pad[borda] = (*CONTORNO, 255)
    # escurece levemente os pixels internos encostados no contorno (volume)
    return Image.fromarray(pad)


def main() -> None:
    src = Path(sys.argv[1])
    out = Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    meta = json.loads((Path(__file__).parent / "tamanhos.json").read_text(encoding="utf-8"))
    arquivos = {}
    for f in src.glob("*.webp"):
        m = re.match(r"media-generation-(\d+)-", f.name)
        if m:
            arquivos[int(m.group(1))] = f
    assert len(arquivos) == 60, f"esperava 60 desenhos, achei {len(arquivos)}"

    limpos = {}
    for n in sorted(arquivos):
        img = Image.open(arquivos[n])
        img.thumbnail((512, 512))
        limpos[n] = realcar(recortar(remover_fundo(img)))
        print("fundo removido", n, file=sys.stderr)

    # paleta mestra compartilhada: amostra de todas as criaturas juntas
    amostras = []
    for n, im in limpos.items():
        r = reduzir(im, 48)
        a = np.asarray(r).astype(np.float32)
        amostras.append(a[a[..., 3] > 0][:, :3])
    todas = np.concatenate(amostras)
    rng = np.random.default_rng(1)
    todas = todas[rng.choice(len(todas), min(20000, len(todas)), replace=False)]
    paleta = kmeans(todas, 64)

    mundo, retrato, info = [], [], {}
    for n in sorted(limpos):
        tam = TAMANHO[meta[str(n)]["tam"]]
        w_img = contorno(quantizar(reduzir(limpos[n], tam - 2), paleta))
        r_img = contorno(quantizar(reduzir(limpos[n], CAIXA_RETRATO - 2), paleta))
        mundo.append(w_img)
        retrato.append(r_img)

    def montar(lista, cel):
        cols = 10
        atlas = Image.new("RGBA", (cols * cel, 6 * cel), (0, 0, 0, 0))
        pos = []
        for i, im in enumerate(lista):
            x, y = (i % cols) * cel, (i // cols) * cel
            atlas.paste(im, (x + (cel - im.width) // 2, y + cel - im.height))
            pos.append([x + (cel - im.width) // 2, y + cel - im.height, im.width, im.height])
        return atlas, pos

    am, pm = montar(mundo, 34)
    ar, pr = montar(retrato, 66)
    am.save(out / "atlas_mundo.png", optimize=True)
    ar.save(out / "atlas_retrato.png", optimize=True)
    for i, n in enumerate(sorted(limpos)):
        info[n] = {"mundo": pm[i], "retrato": pr[i]}
    (out / "atlas.json").write_text(json.dumps(info), encoding="utf-8")
    print("ok", out)


if __name__ == "__main__":
    main()

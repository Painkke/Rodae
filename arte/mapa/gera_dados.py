#!/usr/bin/env python3
"""Gera app/src/main/res/raw/mapa_ap.txt, os dados do mapa em pixel.

Fontes: limites dos municípios do IBGE (via github.com/tbrugz/geodata-br) e costa, rios e
estradas do Natural Earth (domínio público). Uso: gera_dados.py PASTA_COM_AS_FONTES
Cada linha é um item; as coordenadas são inteiros em milésimos de grau, e cada ponto depois do
primeiro guarda só a diferença para o anterior (o arquivo fica pequeno e fácil de ler no app).
"""
import json, math, sys, os
FONTE = sys.argv[1]
AQUI = os.path.dirname(os.path.abspath(__file__))
SAIDA = os.path.join(AQUI, '../../app/src/main/res/raw/mapa_ap.txt')
REG = (-60.0, -6.0, -44.0, 9.0)          # até onde a costa é guardada
COBRE = (-55.2, -1.6, -49.6, 4.7)        # onde o mapa em pixel vale (o estado, com folga)
G = json.load(open(os.path.join(FONTE, 'regiao.json')))
AP = json.load(open(os.path.join(FONTE, 'ap.json')))
SEDE = {}
for l in open(os.path.join(FONTE, 'mun.csv'), encoding='utf-8'):
    c = l.strip().split(',')
    if c[0].startswith('16') and len(c[0]) == 7: SEDE[c[1]] = (float(c[3]), float(c[2]))

def simplifica(p, tol):
    """Douglas-Peucker sem recursão."""
    if len(p) < 3: return p
    fica = [False] * len(p); fica[0] = fica[-1] = True; pilha = [(0, len(p) - 1)]
    while pilha:
        a, b = pilha.pop(); (x1, y1), (x2, y2) = p[a], p[b]; dx, dy = x2 - x1, y2 - y1; n = math.hypot(dx, dy); m, k = 0, -1
        for i in range(a + 1, b):
            x, y = p[i]; d = abs(dy * (x - x1) - dx * (y - y1)) / n if n else math.hypot(x - x1, y - y1)
            if d > m: m, k = d, i
        if m > tol: fica[k] = True; pilha += [(a, k), (k, b)]
    return [q for q, f in zip(p, fica) if f]

def recorta(anel, r):
    """Sutherland-Hodgman num retângulo."""
    def lado(p, d, meia, inter):
        out = []
        for i in range(len(p)):
            a, b = p[i - 1], p[i]
            if meia(b):
                if not meia(a): out.append(inter(a, b))
                out.append(b)
            elif meia(a): out.append(inter(a, b))
        return out
    def ix(v): return lambda a, b: (v, a[1] + (b[1] - a[1]) * (v - a[0]) / (b[0] - a[0]))
    def iy(v): return lambda a, b: (a[0] + (b[0] - a[0]) * (v - a[1]) / (b[1] - a[1]), v)
    p = [tuple(q) for q in anel]
    for meia, inter in ((lambda q: q[0] >= r[0], ix(r[0])), (lambda q: q[0] <= r[2], ix(r[2])), (lambda q: q[1] >= r[1], iy(r[1])), (lambda q: q[1] <= r[3], iy(r[3]))):
        if not p: return []
        p = lado(p, 0, meia, inter)
    return p

def cod(p):
    q = [(round(x * 1000), round(y * 1000)) for x, y in p]; out = []; ax = ay = 0
    for i, (x, y) in enumerate(q):
        if i and (x, y) == (ax, ay): continue
        out += [x - ax, y - ay]; ax, ay = x, y
    return ' '.join(map(str, out))

L = ['# Dados do mapa em pixel. Veja arte/mapa/gera_dados.py']
L.append('E|Amapá|AP|' + '|'.join(map(str, COBRE)) + '|Macapá')
nt = 0
for pol in G['terra']:
    for anel in pol:
        r = recorta(anel, REG)
        if len(r) < 3: continue
        xs = [q[0] for q in r]; ys = [q[1] for q in r]
        if (max(xs) - min(xs)) * (max(ys) - min(ys)) < 0.0006: continue      # ilhota que não daria 1 pixel
        r = simplifica(r + [r[0]], 0.003)
        L.append('T|' + cod(r)); nt += len(r)
nm = 0
for f in sorted(AP['features'], key=lambda f: f['properties']['name']):
    n = f['properties']['name']; g = f['geometry']; ps = g['coordinates'] if g['type'] == 'MultiPolygon' else [g['coordinates']]
    an = [cod(r) for p in ps for r in p]; nm += sum(len(r) for p in ps for r in p)
    L.append(f'M|{n}|{SEDE[n][0]:.4f}|{SEDE[n][1]:.4f}|' + ';'.join(an))
for r in G['rios']:
    if r['nome'] in ('Amapari', 'Jari', 'Maroni', 'Litani', 'Amapari River', 'Jari River', 'Maroni River', 'Litani River'):
        L.append(f"R|{r['nome']}|" + cod(simplifica([tuple(q) for q in r['pts']], 0.004)))
SERRAS = [(-54.2, 2.12), (-53.75, 2.02), (-53.3, 1.98), (-52.95, 2.05), (-52.6, 2.25), (-53.6, 1.72), (-53.05, 1.7), (-52.35, 2.62), (-52.0, 2.75), (-52.15, 3.05), (-52.45, 1.35), (-52.1, 1.25), (-52.75, 1.2)]
for x, y in SERRAS: L.append(f'S|{x}|{y}')
for e in G['estradas']:
    xs = [p[0] for p in e['pts']]; ys = [p[1] for p in e['pts']]
    if min(xs) > -53.6 and max(xs) < -49.8 and min(ys) > -1.4 and max(ys) < 4.5: L.append(f"V|{'BR-156' if e['tipo'] == 'Road' else ''}|" + cod(simplifica([tuple(q) for q in e['pts']], 0.003)))
os.makedirs(os.path.dirname(SAIDA), exist_ok=True)
open(SAIDA, 'w', encoding='utf-8').write('\n'.join(L) + '\n')
print('costa', nt, 'pontos; municípios', nm, 'pontos;', os.path.getsize(SAIDA) // 1024, 'KB;', len(L), 'linhas')

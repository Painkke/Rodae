"""Dados de mentira para as fotos das telas: uma moto, abastecimentos, carimbos e a viagem Macapá -> Oiapoque."""
import json, math, time
from pathlib import Path

RAIZ = Path(__file__).resolve().parents[2]
MAPA = RAIZ / "app/src/main/res/raw/mapa_ap.txt"


def ler_mapa():
    vias, sedes = [], {}
    for l in MAPA.read_text().splitlines():
        c = l.split("|")
        if c[0] == "V":
            n = list(map(int, c[2].split())); x = y = 0; p = []
            for i in range(0, len(n), 2):
                x += n[i]; y += n[i + 1]; p.append((y / 1000, x / 1000))
            vias.append(p)
        elif c[0] == "M":
            sedes[c[1]] = (float(c[3]), float(c[2]))
    return vias, sedes


def km(a, b):
    r = 6371; la, lb = map(math.radians, (a[0], b[0])); dlo = math.radians(b[1] - a[1]); dla = lb - la
    return 2 * r * math.asin(math.sqrt(math.sin(dla / 2) ** 2 + math.cos(la) * math.cos(lb) * math.sin(dlo / 2) ** 2))


def rota_oiapoque():
    vias, sedes = ler_mapa()
    r = [sedes["Macapá"]]
    for i in (6, 5, 4, 3, 1, 0):
        s = vias[i]
        r += s if km(r[-1], s[0]) < km(r[-1], s[-1]) else s[::-1]
    r.append(sedes["Oiapoque"])
    # Pontos a cada ~400 m, como a rota de verdade
    fino = [r[0]]
    for a, b in zip(r, r[1:]):
        n = max(1, int(km(a, b) / 0.4))
        fino += [(a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n) for k in range(1, n + 1)]
    return fino, sedes


def acumulado(r, total=590.0):
    ac = [0.0]
    for a, b in zip(r, r[1:]): ac.append(ac[-1] + km(a, b))
    f = total / ac[-1]
    return [x * f for x in ac]


def no_km(r, ac, k):
    i = next(i for i, x in enumerate(ac) if x >= k)
    return r[i]


def p(pt): return {"lat": pt[0], "lon": pt[1]}


def reta(pontos):
    """Uma estrada inventada ligando os pontos, com um ponto a cada ~400 m."""
    r = [pontos[0]]
    for a, b in zip(pontos, pontos[1:]):
        n = max(1, int(km(a, b) / 0.4)); r += [(a[0] + (b[0] - a[0]) * k / n, a[1] + (b[1] - a[1]) * k / n) for k in range(1, n + 1)]
    return r


def plano_curto(agora_ms, tipo):
    """Outros formatos de viagem: "jari" (rota deitada, dentro do estado) e "fora" (longe do mapa em pixel, nomes compridos)."""
    pl = plano(agora_ms); _, sedes = ler_mapa()
    if tipo == "porto":
        # O bate e volta de sábado, do desenho da revisão: 113 km de ida
        rota, _ = rota_oiapoque(); r = rota[:next(i for i, x in enumerate(acumulado(rota)) if x >= 103)]; de, ate, total, saindo = "Macapá", "Porto Grande", 113.0, "Posto da BR"
        t = time.localtime(agora_ms / 1000); d = (5 - t.tm_wday) % 7 or 7
        pl["cfg"]["saida"] = int(time.mktime((t.tm_year, t.tm_mon, t.tm_mday + d, 5, 30, 0, 0, 0, -1)) * 1000)
    elif tipo == "jari":
        r = reta([sedes["Macapá"], sedes["Mazagão"], sedes["Laranjal do Jari"]]); de, ate, total, saindo = "Onde você está", "Laranjal do Jari", 268.0, "Mazagão"
    else:
        r = reta([(-20.8113, -49.3758), (-21.3, -50.4), (-22.1207, -51.3882)]); de, ate, total, saindo = "São José do Rio Preto", "Presidente Prudente", 262.0, "Araçatuba"
    ac = acumulado(r, total); lug = lambda k, nome, tipo="": {"km": k, "nome": nome, "tipo": tipo, "p": p(no_km(r, ac, k))}
    pl.update(titulo=f"{de} → {ate}", km=total, dias=1, origemNome=de, destinoNome=ate, origem=p(r[0]), destino=p(r[-1]), terra=[[60.0, 150.0]] if tipo == "jari" else [],
              postos=[lug(1, "Posto da Saída"), lug(total * .4, "Auto Posto Beira Rio"), lug(total * .7, "Posto Boa Viagem"), lug(total - 1, "Posto Central")],
              cidades=[lug(total * .4, saindo, "town"), lug(total * .7, "Vila do Meio", "village"), lug(total - 1, ate, "town")], apoio=pl["apoio"][:3])
    pl["trajeto"] = {"kmTotal": total, "pontos": [[round(a, 5), round(b, 5)] for a, b in r]}
    pl["form"].update(origem="" if tipo == "jari" else de, destino=ate)
    return pl


def plano(agora_ms):
    r, sedes = rota_oiapoque(); ac = acumulado(r)
    # Domingo que vem, 05:30
    t = time.localtime(agora_ms / 1000); d = (6 - t.tm_wday) % 7 or 7
    saida = int(time.mktime((t.tm_year, t.tm_mon, t.tm_mday + d, 5, 30, 0, 0, 0, -1)) * 1000)
    lug = lambda k, nome, tipo="": {"km": k, "nome": nome, "tipo": tipo, "p": p(no_km(r, ac, k))}
    postos = [lug(2, "Posto Zerão"), lug(62, "Posto da BR"), lug(103, "Porto Grande"), lug(137, "Ferreira Gomes"), lug(230, "Tartarugalzinho"), lug(300, "Amapá"), lug(372, "Calçoene"), lug(588, "Oiapoque")]
    cidades = [lug(103, "Porto Grande", "town"), lug(137, "Ferreira Gomes", "town"), lug(230, "Tartarugalzinho", "town"), lug(300, "Amapá", "town"), lug(372, "Calçoene", "town"), lug(490, "Cassiporé", "village"), lug(589, "Oiapoque", "town")]
    ap = []
    for k, nome, cat in ((3, "Borracharia do Zé", "BORRACHARIA"), (104, "Borracharia Central", "BORRACHARIA"), (231, "Pneus Tartaruga", "BORRACHARIA"), (373, "Borracharia Calçoene", "BORRACHARIA"),
                         (4, "Oficina 2 Rodas", "OFICINA"), (138, "Moto Peças Ferreira", "OFICINA"), (589, "Moto Center", "OFICINA"), (6, "Hospital de Emergência", "SAUDE"), (373, "Unidade Mista de Calçoene", "SAUDE"),
                         (103, "Pousada Porto Grande", "POUSADA"), (371, "Hotel Calçoene", "POUSADA"), (588, "Pousada Oiapoque", "POUSADA"), (20, "PRF", "POLICIA")):
        ap.append({"nome": nome, "cat": cat, "p": p(no_km(r, ac, k)), "dist": 0.4, "km": k})
    for x in postos: ap.append({"nome": x["nome"], "cat": "POSTO", "p": x["p"], "dist": 0.1, "km": x["km"]})
    return {
        "id": "p1798000000001", "criado": agora_ms, "titulo": "Macapá → Oiapoque", "km": 590.0, "dias": 2,
        "form": {"origem": "Macapá, AP", "destino": "Oiapoque, AP", "paradas": [], "ritmo": 70, "pausaCada": 90, "maxHoras": 8},
        "origemNome": "Macapá", "destinoNome": "Oiapoque", "origem": p(r[0]), "destino": p(r[-1]), "meio": [],
        "cfg": {"saida": saida, "velAsfalto": 70.0, "velTerra": 35.0, "pausaCadaMin": 90, "pausaMin": 15, "paradaPostoMin": 10, "maxHorasDia": 8.0,
                "autonomiaKm": 168.0, "reserva": 0.2, "consumoKmL": 40.0, "precoLitro": 6.44},
        "trajeto": {"kmTotal": 590.0, "pontos": [[round(a, 5), round(b, 5)] for a, b in r]},
        "postos": postos, "cidades": cidades, "apoio": ap, "terra": [[380.0, 490.0]], "avisos": [],
    }


def prefs(agora_ms, tema="claro", grande=False, muitas=False):
    dia = 86_400_000
    d = {
        "moto": json.dumps({"modelo": "Pop 110i", "tanque": 4.2, "consumoPadrao": 40.0, "kmAtual": 7302, "intervaloOleo": 1000, "kmUltimaTroca": 0}),
        "abastecimentos": json.dumps([
            {"data": agora_ms - 9 * dia, "km": 0.0, "litros": 3.1, "preco": 6.44, "odometro": 7180.0, "cheio": True, "valorPago": 19.96},
            {"data": agora_ms - 2 * dia, "km": 0.0, "litros": 3.05, "preco": 6.44, "odometro": 7302.0, "cheio": True, "valorPago": 19.64}]),
        "itens": json.dumps([
            {"id": "oleo", "nome": "Óleo do motor", "intervalo": 1000, "ultima": 6902}, {"id": "corrente", "nome": "Lubrificar corrente", "intervalo": 500, "ultima": 6902},
            {"id": "relacao", "nome": "Kit relação", "intervalo": 15000, "ultima": 6902}, {"id": "freio", "nome": "Freios (lona/pastilha)", "intervalo": 8000, "ultima": 6902},
            {"id": "pneus", "nome": "Pneus", "intervalo": 12000, "ultima": 6902}, {"id": "vela", "nome": "Vela de ignição", "intervalo": 10000, "ultima": 6902},
            {"id": "filtro", "nome": "Filtro de ar", "intervalo": 10000, "ultima": 6902}]),
        "manutencoes": json.dumps([{"data": agora_ms - 20 * dia, "km": 6902, "itens": ["oleo", "corrente"], "valor": 45.0, "noPrazo": ["oleo"]}]),
        "conquistas": json.dumps({"primeira_gota": agora_ms - 9 * dia, "fregues": agora_ms - 3 * dia}),
        "carimbos": json.dumps({"Macapá/AP": agora_ms - 5 * dia}),
        "corMoto": "azul", "tipoMoto": "street", "kmInicial": "7180", "tema": tema, "grande": "1" if grande else "0",
    }
    if muitas:
        d["conquistas"] = json.dumps({k: agora_ms - 9 * dia for k in ("primeira_gota", "fregues", "medidor", "pe_leve", "mecanico", "oleo_em_dia", "primeira_viagem", "turista", "madrugador", "preparado")})
        d["carimbos"] = json.dumps({f"{m}/AP": agora_ms - 5 * dia for m in ("Macapá", "Santana", "Mazagão", "Porto Grande", "Ferreira Gomes", "Tartarugalzinho", "Amapá", "Calçoene", "Oiapoque", "Itaubal")})
        d["viagens"] = json.dumps([{"id": "1797000000000", "inicio": agora_ms - 5 * dia, "fim": agora_ms - 5 * dia + 7_200_000, "km": 96.4, "velMax": 82.0}])
    return d


# As peças de cada tipo de moto: (km da última vez ou None, dias atrás, intervalo em km, prazo em dias)
PERFIS = {
    "street": dict(transmissao="corrente", discoFrente=False, discoTras=False, radiador=False, manete=False),
    "scooter": dict(transmissao="correia", discoFrente=True, discoTras=False, radiador=True, manete=False),
    "trail": dict(transmissao="corrente", discoFrente=True, discoTras=True, radiador=False, manete=True),
    "bigtrail": dict(transmissao="corrente", discoFrente=True, discoTras=True, radiador=True, manete=True),
    "esportiva": dict(transmissao="corrente", discoFrente=True, discoTras=True, radiador=True, manete=True),
    "custom": dict(transmissao="carda", discoFrente=True, discoTras=True, radiador=True, manete=True),
}
NOMES = dict(oleo="Óleo do motor", corrente="Corrente", relacao="Kit relação", correia="Correia", oleo_trans="Óleo da transmissão", oleo_carda="Óleo do cardã", freio="Freios", fluido="Fluido de freio",
             radiador="Líquido do radiador", pneus="Pneus", calibragem="Calibragem", vela="Vela", filtro="Filtro de ar", filtro_oleo="Filtro de óleo")


def revisao(agora_ms, tipo="street"):
    """A revisão já montada, com as peças do desenho: uma vencida, uma perto e o resto em dia. Junta com [prefs]."""
    dia = 86_400_000
    k = 7302
    u = {"oleo": (6702, 21, 1000, 365), "corrente": (6750, 18, 500, 0), "relacao": (0, 0, 15000, 0), "correia": (0, 0, 8000, 0), "oleo_trans": (2100, 300, 12000, 730), "oleo_carda": (2100, 300, 20000, 730),
         "freio": (5800, 60, 6000, 0), "fluido": (0, 742 if tipo == "trail" else 200, 0, 730), "radiador": (0, 200, 0, 730), "pneus": (0, 0, 12000, 0), "calibragem": (k, 14, 0, 15), "vela": (0, 0, 12000, 0),
         "filtro": (0, 0, 8000 if tipo == "trail" else 18000, 0), "filtro_oleo": (2000, 200, 10000, 0)}
    manual = {"oleo": "10W-30, 0,8 L", "corrente": "", "vela": "CPR8EA-9"}
    itens = [{"id": i, "nome": NOMES[i], "intervalo": iv, "ultima": km_, "dias": d, "ultimaData": agora_ms - ha * dia if ha else 0, "saber": "certo", "origem": "manual" if i in manual else "sugestao", "nota": manual.get(i, "")}
             for i, (km_, ha, iv, d) in u.items()]
    m = lambda ha, km_, ids, valor=0, quem="", nome="", garantia=0, geral=0: {"data": agora_ms - ha * dia, "km": km_, "itens": ids, "valor": valor, "noPrazo": ids[:1], "quem": quem, "nome": nome, "garantia": (agora_ms // dia + garantia) if garantia else 0, "foto": "", "geral": geral}
    feitas = [m(90, 4710, ["oleo"], 42, "mecanico", "Zé"), m(60, 5800, ["oleo", "freio_ok", "valvula", "rodas"], 120, "mecanico", "Zé", 30, 6000), m(21, 6702, ["oleo"], 45, "mecanico", "Zé", 69), m(18, 6750, ["corrente"], 0, "eu")]
    return {
        "itens": json.dumps(itens), "manutencoes": json.dumps(feitas), "tipoMoto": tipo, "perfilMoto": json.dumps(PERFIS[tipo]), "ritmoPorDia": "30",
        "kmDosDias": ",".join(f"{(agora_ms - 10_800_000) // dia - ha}:{km_}" for ha, km_ in ((21, 6702), (10, 7060), (2, k))),
        "cuidador": json.dumps({"quem": "mecanico", "nome": "Zé da Oficina", "fone": "96 99999-0000", "lugar": "Oficina do Zé, Macapá"}), "calibragem": "25,29,36", "revisaoGeral": "6000,6000",
        "corMoto": {"street": "azul", "scooter": "vermelha", "trail": "verde", "bigtrail": "branca", "esportiva": "amarela", "custom": "preta"}[tipo],
        "abastecimentos": json.dumps([{"data": agora_ms - 2 * dia, "km": 0.0, "litros": 3.05, "preco": 6.44, "odometro": 7302.0, "cheio": True, "valorPago": 19.64}]),
    }


def abastecimentos(agora_ms, caso):
    """O quadro "Seu consumo": "estimativa" (um parcial quase cheio e um cheio), "media" (dois cheios) ou "falta" (um cheio)."""
    a = lambda ha, km_, l, v, cheio: {"data": agora_ms - ha * 86_400_000, "km": 0.0, "litros": l, "preco": round(v / l, 3), "odometro": km_, "cheio": cheio, "valorPago": v}
    l = [a(4, 7302.0, 3.883, 25.0, caso == "media"), a(0, 7512.0, 3.809, 27.0, True)]
    return {"abastecimentos": json.dumps(l[1:] if caso == "falta" else l)}


SEM_PREFEITURA_NO_APP = ("Porto Grande", "Mazagão", "Ferreira Gomes", "Oiapoque", "Pedra Branca do Amapari", "Serra do Navio", "Itaubal", "Pracuúba")


def provas_no_centro(agora_ms):
    """Uma prova no centro de cada cidade que o app não traz pronta: obriga a perguntar ao mapa onde fica a prefeitura."""
    _, sedes = ler_mapa()
    return {"provas": json.dumps({"amapa16": {c: {"arquivo": "x", "quando": agora_ms - k * 3_600_000, "lat": sedes[c][0], "lon": sedes[c][1], "detectada": c + "/AP", "precisao": 9} for k, c in enumerate(SEM_PREFEITURA_NO_APP)}})}


def desafio(agora_ms):
    """Provas da versão antiga, sem resultado: uma na prefeitura, uma longe dela (o caso do colega) e uma de outra cidade, que carimbou e deu medalha."""
    dia = 86_400_000; t = {"Santana": agora_ms - 5 * dia, "Macapá": agora_ms - 4 * dia, "Oiapoque": agora_ms - 3 * dia, "Porto Grande": agora_ms - 2 * dia}
    onde = {"Santana": (-0.03060, -51.17800), "Macapá": (0.0349, -51.0794), "Oiapoque": (0.0349, -51.0794), "Porto Grande": (0.7050, -51.4060)}
    prova = lambda c: {"arquivo": "/data/data/com.painkke.rodae/files/provas/x.jpg", "quando": t[c], "lat": onde[c][0], "lon": onde[c][1], "detectada": ("Macapá" if c == "Oiapoque" else c) + "/AP", "confere": c != "Oiapoque", "precisao": 9}
    return {"provas": json.dumps({"amapa16": {c: prova(c) for c in t}}),
            "carimbos": json.dumps({**{f"{c}/AP": q for c, q in t.items()}, "Mazagão/AP": agora_ms - 40 * dia}),
            "conquistas": json.dumps({"primeira_gota": agora_ms - 90 * dia, "turista": agora_ms - 2 * dia})}


def com_oleo(d, agora_ms, caso):
    """Troca o óleo da revisão pronta: "vencido" (prazo só de 1.000 km) ou "limite" (completou três vezes e passou dos 2.000)."""
    dia = 86_400_000
    itens = json.loads(d["itens"]); o = next(i for i in itens if i["id"] == "oleo")
    if caso == "vencido": o.update(ultima=6102, ultimaData=agora_ms - 32 * dia, intervalo=1000)
    else: o.update(ultima=5252, ultimaData=agora_ms - 70 * dia, intervalo=2000, olhar=1000, niveis=",".join(f"{agora_ms - ha * dia}:{km_}:1" for ha, km_ in ((34, 6280), (20, 6760), (6, 7150))))
    return {**d, "itens": json.dumps(itens)}


def km_errado(agora_ms):
    """Digitou 7700.0 no abastecimento de hoje e o app antigo entendeu 77.000: medalhas demais e moto adiantada."""
    a = lambda ha, km_, l: {"data": agora_ms - ha * 86_400_000 - 3_600_000, "km": 0.0, "litros": l, "preco": 7.0, "odometro": km_, "cheio": True, "valorPago": round(l * 7, 2)}
    hoje = (agora_ms - 10_800_000) // 86_400_000
    return {
        "moto": json.dumps({"modelo": "Pop 110i", "tanque": 4.2, "consumoPadrao": 40.0, "kmAtual": 77000, "intervaloOleo": 1000, "kmUltimaTroca": 0}),
        "abastecimentos": json.dumps([a(3, 7302.0, 3.8), a(1, 7450.0, 3.6), a(0, 77000.0, 3.7)]), "kmInicial": "7302", "kmDosDias": f"{hoje - 3}:7302,{hoje - 1}:7450,{hoje}:77000",
        "conquistas": json.dumps({k: agora_ms - 3_600_000 for k in ("primeira_gota", "medidor", "mil_grau", "estradeiro", "volta_brasil", "pe_leve", "madrugador")}),
    }


def xml(d):
    esc = lambda s: s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")
    return "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n" + "".join(f'    <string name="{k}">{esc(v)}</string>\n' for k, v in d.items()) + "</map>\n"


if __name__ == "__main__":
    pl = plano(int(time.time() * 1000)); print(len(json.dumps(pl)), "bytes,", len(pl["trajeto"]["pontos"]), "pontos, saída", time.ctime(pl["cfg"]["saida"] / 1000))

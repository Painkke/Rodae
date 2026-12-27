"""Abre o app num celular virtual, passa pelas telas e fotografa cada uma.

Uso: python3 fotografar.py <apk> <pasta> <parte>, com parte = claro, escuro, tamanhos, gravando, planejar, revisao, cadastro, ficha, pesquisa ou km.
"""
import json, re, subprocess, sys, threading, time, unicodedata
from pathlib import Path
import xml.etree.ElementTree as ET
import dados

APK, SAIDA, PARTE = sys.argv[1], Path(sys.argv[2]), sys.argv[3]
SAIDA.mkdir(parents=True, exist_ok=True)
PKG = "com.painkke.rodae"
falhas = []


def adb(*a, entrada=None, binario=False, t=60):
    try:
        r = subprocess.run(["adb", *a], input=entrada, capture_output=True, timeout=t)
    except subprocess.TimeoutExpired:  # o celular virtual às vezes engasga com página pesada
        print("!! o celular virtual não respondeu:", a[:4], flush=True); time.sleep(10); return b"" if binario else ""
    return r.stdout if binario else r.stdout.decode("utf-8", "replace")


def sh(c, t=60): return adb("shell", c, t=t)


def guardar(caminho, texto):
    """Escreve um arquivo dentro da pasta privada do app (a versão de teste deixa)."""
    pasta = caminho.rsplit("/", 1)[0]
    subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p {pasta} && cat > {caminho}'"], input=texto.encode(), check=True, timeout=60)


def preparar(tema="claro", grande=False, muitas=False, com_plano=True, tipo=None, moto=None, consumo=None, errado=False, oleo=None, desafio=False):
    sh(f"am force-stop {PKG}")
    agora = int(time.time() * 1000)
    guardar("shared_prefs/rodae.xml", dados.xml({**dados.prefs(agora, tema, grande, muitas), **((dados.com_oleo(dados.revisao(agora, moto), agora, oleo) if oleo else dados.revisao(agora, moto)) if moto else {}), **(dados.abastecimentos(agora, consumo) if consumo else {}), **(dados.km_errado(agora) if errado else {}), **(dados.provas_no_centro(agora) if desafio == "centro" else dados.desafio(agora) if desafio else {})}))
    sh(f"run-as {PKG} rm -f files/gravacao.json")
    sh(f"run-as {PKG} rm -rf files/planos")
    if com_plano:
        pl = dados.plano_curto(agora, tipo) if tipo else dados.plano(agora); guardar(f"files/planos/{pl['id']}.json", json.dumps(pl))


def abrir(espera=5):
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(espera)


def foto(nome):
    nome = unicodedata.normalize("NFD", nome).encode("ascii", "ignore").decode()
    (SAIDA / f"{nome}.png").write_bytes(adb("exec-out", "screencap", "-p", binario=True)); print("foto", nome, flush=True)


def tela():
    for _ in range(5):
        sh("rm -f /sdcard/ui.xml"); sh("uiautomator dump /sdcard/ui.xml"); x = sh("cat /sdcard/ui.xml")
        # O celular virtual às vezes reclama de um app dele mesmo, por estar lento: manda esperar
        m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
        if m and "responding" in x:
            a = list(map(int, m.groups())); sh(f"input tap {(a[0] + a[2]) // 2} {(a[1] + a[3]) // 2}"); time.sleep(2); continue
        if "<node" in x: return x
        time.sleep(1.5)
    return ""


def nos():
    """Os pedaços da tela que o Android descreve: texto, lugar e se dá para tocar."""
    x = tela()
    try: return list(ET.fromstring(x[x.index("<hierarchy"):x.rindex(">") + 1]).iter("node"))
    except (ValueError, ET.ParseError): return []


def achar(texto, exato=False):
    for n in nos():
        if any((x == texto) if exato else (texto in x) for x in (n.get("text"), n.get("content-desc")) if x):
            b = list(map(int, re.findall(r"\d+", n.get("bounds"))))
            if b[2] > b[0] and b[3] > b[1]: return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def tocar(texto, espera=2.5, exato=False, rolar=0):
    for i in range(rolar + 1):
        p = achar(texto, exato)
        if p: sh(f"input tap {p[0]} {p[1]}"); time.sleep(espera); return True
        if i < rolar: sh("input swipe 540 1700 540 900 300"); time.sleep(1)
    falhas.append(f"não achei '{texto}'"); print("!! não achei", texto, flush=True); foto(f"falha_{len(falhas):02d}"); return False


def voltar(espera=1.5): sh("input keyevent 4"); time.sleep(espera)


def descer(): sh("input swipe 540 1700 540 600 300"); time.sleep(1.2)


def caiu(onde):
    log = adb("logcat", "-d", "-s", "AndroidRuntime:E")
    if "FATAL EXCEPTION" in log and PKG in log:
        falhas.append(f"o app fechou em: {onde}"); print("!! CAIU em", onde, flush=True)
        (SAIDA / f"queda_{len(falhas):02d}.txt").write_text(log)
        adb("logcat", "-c")


time.sleep(20)  # deixa o celular virtual terminar de ligar
adb("install", "-r", "-g", APK, t=180)
sh(f"pm revoke {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm revoke {PKG} android.permission.ACCESS_COARSE_LOCATION")
sh("settings put global hide_error_dialogs 1"); sh("settings put secure location_mode 3"); sh("settings put global sysui_demo_allowed 1"); adb("logcat", "-c")


def janelas(k):
    """As janelas da garagem: hodômetro e troca de óleo."""
    if tocar("Pop 110i", 2): foto(f"{k}33_hodometro"); voltar(); voltar() if achar("Cancelar") else None
    if tocar("Óleo", 2, exato=True): foto(f"{k}34_oleo"); voltar()
    # A luminária apaga e acende; o mapa da parede e a prateleira abrem as telas deles e o voltar traz de volta
    if tocar("Luz", 3, exato=True): foto(f"{k}35_luz"); tocar("Luz", 2, exato=True)
    sh("input tap 540 620"); time.sleep(3); foto(f"{k}36_mapa_pela_parede"); voltar()
    if tocar("Medalhas", 3, exato=True): foto(f"{k}37_medalhas_pela_prateleira"); voltar(); foto(f"{k}38_de_volta")


def telas(tema):
    """Cada tela do app, com a viagem de Macapá a Oiapoque marcada."""
    k = tema[0]
    preparar(tema); abrir(6); foto(f"{k}01_garagem"); caiu("garagem")
    janelas(k); descer(); foto(f"{k}01b_garagem_rolada")
    if tocar("Ver plano", 4): foto(f"{k}02_plano"); tocar("sem posto", 1); foto(f"{k}02b_plano_alerta"); descer(); foto(f"{k}03_plano_rolado"); descer(); foto(f"{k}04_plano_fim"); caiu("plano")
    for _ in range(3): sh("input swipe 540 700 540 2000 150")
    time.sleep(1)
    if tocar("Clima, gasolina", 3, rolar=2): foto(f"{k}05_plano_detalhes"); descer(); foto(f"{k}06_plano_detalhes2"); descer(); foto(f"{k}07_plano_detalhes3"); caiu("detalhes do plano")
    voltar(3); foto(f"{k}08_voltou_garagem")
    tocar("Mapa", 5, exato=True); foto(f"{k}09_mapa"); caiu("mapa")
    sh("input tap 420 1000"); time.sleep(1.5); foto(f"{k}10_mapa_municipio"); tocar("Fechar", 1)
    if tema == "claro":
        if tocar("Para onde vamos", 2): sh("input text 'Itaubal'"); time.sleep(1.5); foto(f"{k}11_mapa_teclado"); tocar("Planejar", 3, exato=True); foto(f"{k}12_form"); descer(); foto(f"{k}13_form2"); descer(); foto(f"{k}14_form3"); voltar()
        tocar("Mapa", 3, exato=True); tocar("Postos", 4, exato=True); foto(f"{k}15_perto_sem_permissao"); voltar()
    tocar("Revisão", 4, exato=True); foto(f"{k}16_revisao"); caiu("revisão")
    if tocar("Estrada", 3, exato=True): foto(f"{k}17_estrada"); caiu("estrada")
    tocar("Abastecer", 3, exato=True); foto(f"{k}19_abastecer"); descer(); foto(f"{k}20_abastecer2")
    tocar("Mais", 3, exato=True); foto(f"{k}21_mais"); caiu("mais"); descer(); foto(f"{k}22_mais2")
    for i, n in enumerate(("Medalhas", "Passaporte de cidades", "Desafios", "Minha moto", "Checklist", "Diário de viagem", "Retrospectiva", "Minhas viagens", "Ajustes", "Emergência")):
        tocar("Mais", 1.5, exato=True)
        if tocar(n, 3, rolar=2): foto(f"{k}{23 + i}_{n.split()[0].lower()}"); caiu(n)
        voltar()


def tamanhos():
    """Primeira vez, garagem cheia, letras grandes, letra grande do celular e tela pequena."""
    abrir(8); foto("a00_primeira_vez"); caiu("primeira vez")
    preparar("claro", muitas=True); abrir(6); foto("d01_garagem_cheia"); caiu("garagem cheia"); tocar("Mapa", 5, exato=True); foto("d02_mapa_cheio")
    preparar("claro", grande=True); abrir(6); foto("g01_garagem"); caiu("letras grandes")
    if tocar("Ver plano", 4): foto("g02_plano"); descer(); foto("g02b_plano"); voltar()
    for a, n in (("Mapa", "g03_mapa"), ("Revisão", "g04_revisao"), ("Mais", "g05_mais"), ("Abastecer", "g06_abastecer")): tocar(a, 4, exato=True); foto(n)
    caiu("letras grandes, resto"); sh("settings put system font_scale 1.3"); time.sleep(2); preparar("claro"); abrir(6); foto("h01_garagem"); caiu("letra grande do celular")
    if tocar("Ver plano", 4): foto("h02_plano"); voltar()
    for a, n in (("Mapa", "h03_mapa"), ("Revisão", "h04_revisao"), ("Mais", "h05_mais")): tocar(a, 4, exato=True); foto(n)
    sh("settings put system font_scale 1.0"); sh("wm size 720x1600"); sh("wm density 320"); time.sleep(3); preparar("claro", com_plano=False); abrir(7); foto("p01_garagem")
    for a, n in (("Mapa", "p02_mapa"), ("Revisão", "p03_revisao"), ("Mais", "p04_mais"), ("Abastecer", "p05_abastecer")): tocar(a, 4, exato=True); foto(n)
    caiu("tela pequena"); sh("wm size reset"); sh("wm density reset"); time.sleep(3)
    # Outros formatos de viagem: rota deitada e rota fora do estado desenhado
    for tipo in ("jari", "fora"):
        preparar("claro", tipo=tipo); abrir(6); foto(f"v_{tipo}1_garagem"); caiu(f"garagem, viagem {tipo}"); tocar("Ver plano", 7, rolar=1); foto(f"v_{tipo}2_plano"); caiu(f"plano {tipo}"); descer(); foto(f"v_{tipo}3_plano"); voltar()
        tocar("Mapa", 4, exato=True); foto(f"v_{tipo}4_mapa"); caiu(f"mapa, viagem {tipo}")
    preparar("claro", muitas=True); abrir(5)
    print(sh(f"monkey -p {PKG} --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --throttle 60 -s 7 3000", t=500)[-600:]); time.sleep(2); foto("z_monkey"); caiu("toques ao acaso")


def gravando():
    """A moto andando na BR-156, perto de Porto Grande, com a viagem começada."""
    sh(f"pm grant {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION")
    r, _ = dados.rota_oiapoque(); ac = dados.acumulado(r)
    i0 = next(i for i, x in enumerate(ac) if x >= 94)
    andando = [True]

    def andar():
        k = 0
        while andando[0]:
            ant, alvo, f = r[i0 + k // 8], r[i0 + 1 + k // 8], (k % 8) / 8
            la, lo = ant[0] + (alvo[0] - ant[0]) * f, ant[1] + (alvo[1] - ant[1]) * f
            subprocess.run(["adb", "emu", "geo", "fix", f"{lo:.6f}", f"{la:.6f}"], capture_output=True); k += 1; time.sleep(2)

    threading.Thread(target=andar, daemon=True).start(); time.sleep(6)
    for tema in ("claro", "escuro"):
        k = tema[0]; preparar(tema); abrir(6)
        tocar("Ver plano", 4); tocar("Começar a viagem", 30); foto(f"{k}40_gravando"); caiu("gravando"); descer(); foto(f"{k}40b_gravando_rolado")
        sh("input swipe 540 1500 540 2000 200"); time.sleep(1)
        if tocar("Ver as ruas", 12): foto(f"{k}41_gravando_ruas")
        tocar("Garagem", 5, exato=True); foto(f"{k}42_garagem_gravando"); tocar("Gravando", 5, rolar=2); foto(f"{k}43_voltou")
        if tocar("Parar e salvar", 3, rolar=2) and tocar("Salvar viagem", 6, exato=True): foto(f"{k}44_salva"); caiu("salvar")
    preparar("claro", com_plano=False); abrir(6); tocar("Gravar viagem", 6, rolar=2); foto("c46_gravar"); tocar("Começar a gravar", 15, rolar=1); foto("c47_gravando_sem_plano"); caiu("gravando sem plano"); tocar("Parar e salvar", 3, rolar=2); tocar("Salvar viagem", 5, exato=True)
    tocar("Mapa", 3, exato=True); tocar("Postos", 30, exato=True); foto("c45_perto"); caiu("perto"); andando[0] = False


def planejar():
    """Monta um plano de verdade, pela internet: da posição atual (Macapá) até Porto Grande."""
    sh(f"pm grant {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION")
    for _ in range(3): adb("emu", "geo", "fix", "-51.0694", "0.0349"); time.sleep(1)
    preparar("claro", com_plano=False); abrir(7); tocar("Planejar", 6, exato=True, rolar=1); foto("n01_form")
    if tocar("Indo para", 2): sh("input text 'Porto%sGrande,%sAP'"); time.sleep(2); foto("n02_digitado"); voltar()
    for _ in range(3): descer()
    # A motinho: cancelar volta para o formulário preenchido, e montar de novo vai até o fim
    if not tocar("Montar o plano", 3): return
    foto("n03_montando_a"); caiu("tela da motinho")
    if tocar("Cancelar", 3, exato=True):
        foto("n03_montando_b_cancelou")
        if not achar("Porto Grande"): falhas.append("cancelar perdeu o que estava escrito")
        time.sleep(15); foto("n03_montando_c_depois_de_cancelar")
        if achar("Começar a viagem"): falhas.append("o plano cancelado apareceu")
    for _ in range(3): descer()
    if not tocar("Montar o plano", 2): return
    inicio = time.time()
    for i in range(80):
        foto(f"n03_montando_d{i:02d}") if i < 12 or i % 5 == 0 else time.sleep(2)
        if time.time() - inicio > 240 or achar("Começar a viagem"): break
        time.sleep(1.5)
    print("levou", int(time.time() - inicio), "s"); foto("n04_plano"); caiu("montar o plano"); descer(); foto("n05_plano2"); descer(); foto("n06_plano3")
    for _ in range(3): sh("input swipe 540 700 540 2000 150")
    time.sleep(1)
    if tocar("Clima, gasolina", 3, rolar=2): foto("n07_detalhes"); descer(); foto("n08_detalhes2"); descer(); foto("n09_detalhes3")
    for _ in range(3): sh("input swipe 540 700 540 2000 150")
    time.sleep(1); tocar("Paradas", 2, exato=True)
    if tocar("Enviar à família", 8, exato=True, rolar=3):
        foto("n09_familia"); caiu("imagem da família"); sh("input swipe 540 1200 540 700 300"); time.sleep(1); foto("n09_familia2")
        arq = adb("exec-out", f"run-as {PKG} cat cache/cards/plano-para-a-familia.png", binario=True)
        if len(arq) > 1000: (SAIDA / "n09_familia_imagem.png").write_bytes(arq)
        else: falhas.append("a imagem da família não foi guardada")
        if tocar("Outro app", 4, exato=True): foto("n09_familia_enviar"); caiu("mandar para a família"); voltar(2)
    voltar(3); foto("n10_garagem"); caiu("voltar do plano"); tocar("Mapa", 5, exato=True); foto("n11_mapa")
    # Apagar a viagem pelo próprio plano: cancelar mantém, confirmar tira do mapa
    if tocar("Próxima viagem", 5):
        if tocar("Apagar viagem", 2, exato=True, rolar=5):
            foto("n12_apagar"); tocar("Cancelar", 2, exato=True); foto("n13_cancelou")
            if not achar("Apagar viagem"): falhas.append("cancelar não voltou para o plano")
            tocar("Apagar viagem", 2, exato=True, rolar=2); tocar("Apagar", 4, exato=True); foto("n14_apagada"); caiu("apagar a viagem")
            if achar("Próxima viagem"): falhas.append("a viagem apagada continua no mapa")


def revisao():
    """A aba Revisão: quem já usava o app monta a dela, e depois como ela fica em cada tipo de moto."""
    def aba(): tocar("Revisão", 4, exato=True)

    def topo():
        for _ in range(3): sh("input swipe 540 900 540 2000 120")
        time.sleep(1)

    # Dados do jeito da v0.11.1: a barra de quem nunca foi registrado não pode aparecer cheia
    preparar("claro", tipo="porto"); abrir(6); aba(); foto("r01_quem_ja_usava"); caiu("revisão, dados antigos"); descer(); foto("r01b_rolada"); topo()
    if tocar("Começar", 3, exato=True):
        tocar("Tambor", 1, exato=True); tocar("Automática", 1, exato=True, rolar=1); foto("r02_sua_moto"); tocar("Continuar", 3, exato=True); foto("r03_quem_cuida")
        if tocar("Nome", 1, exato=True): sh("input text 'Ze'"); time.sleep(1); voltar(1)
        if tocar("WhatsApp com DDD", 1): sh("input text '96999990000'"); time.sleep(1); voltar(1)
        foto("r04_quem_preenchido"); tocar("Continuar", 3, exato=True)
        for i in range(12):
            if not achar("Acertar a revisão"): break
            foto(f"r05_acertar_{i:02d}")
            if i == 1 and tocar("Sei o km", 1): sh("input text '6900'"); time.sleep(1); foto("r05_digitando"); voltar(1); tocar("Pronto", 2, exato=True); continue
            for r in ("Uns 30 km", "Nunca", "Faz umas semanas", "Faz uns meses", "Não lembro"):
                if achar(r): tocar(r, 2); break
        caiu("montar a revisão"); foto("r06_montada"); tocar("Estrada", 3, exato=True); foto("r07_estrada_montada")
    for tema in ("claro", "escuro"):
        k = "s" if tema == "claro" else "t"
        preparar(tema, tipo="porto", moto="street"); abrir(6); aba(); foto(f"{k}01_pecas"); caiu("peças"); descer(); foto(f"{k}02_pecas_roladas"); topo()
        # A foto do painel: o km digitado, a lista de todas as peças e o caminho do óleo na ficha
        if tocar("Digitar o km", 2, exato=True, rolar=1):
            foto(f"{k}26_digitar")
            if tocar("Km no painel", 1, exato=True): sh("input text '7010'"); time.sleep(1); voltar(1); foto(f"{k}27_km_menor"); voltar(2)
        topo()
        if tocar("Todas as peças", 3, exato=True, rolar=2): foto(f"{k}28_quanto_rodou"); descer(); foto(f"{k}29_quanto_rodou2"); caiu("quanto já rodou"); topo(); voltar(2)
        topo()
        if tocar("Óleo do motor", 2): foto(f"{k}03_oleo_escolhido")
        if tocar("Como fazer", 4, exato=True): foto(f"{k}04_ficha_oleo"); descer(); foto(f"{k}05_ficha_oleo2"); caiu("ficha do óleo"); voltar(2)
        tocar("Corrente,", 2)
        if tocar("Lubrifiquei", 2, exato=True): foto(f"{k}06_lubrifiquei"); voltar(1)
        if tocar("Como fazer", 4, exato=True): foto(f"{k}07_ficha_corrente"); descer(); foto(f"{k}08_ficha_corrente2"); caiu("ficha da corrente"); voltar(2)
        if tocar("Freios,", 2) and tocar("Olhei", 2, exato=True): foto(f"{k}09_olhei_freio"); voltar(1)
        tocar("Estrada", 4, exato=True); foto(f"{k}10_estrada"); caiu("estrada"); descer(); foto(f"{k}11_estrada2"); topo()
        if tocar("Revisão dos", 4, rolar=2): foto(f"{k}12_revisao_geral"); descer(); foto(f"{k}13_revisao_geral2"); caiu("revisão geral")
        if tocar("Mandar a lista", 3): foto(f"{k}14_lista_pronta"); voltar(2)
        if tocar("Já fiz, registrar", 3): foto(f"{k}15_registrar"); descer(); foto(f"{k}16_registrar2"); caiu("registrar a revisão"); voltar(2)
        voltar(2); tocar("Peças", 3, exato=True)
        if tocar("Prazos", 3, exato=True, rolar=2):
            foto(f"{k}17_prazos"); descer(); foto(f"{k}18_prazos2"); topo()
            if tocar("Vela", 2, exato=True): foto(f"{k}19_prazo_da_vela"); voltar(1)
            if tocar("Calibragem", 2, exato=True, rolar=1): foto(f"{k}20_calibragem"); voltar(1)
            if tocar("Escolher outras", 2): foto(f"{k}21_outras_pecas"); voltar(1)
            voltar(2); caiu("prazos")
        if tocar("Histórico", 3, exato=True, rolar=4): foto(f"{k}22_historico"); caiu("histórico"); voltar(2)
        topo()
        if tocar("Conferir a moto", 4, rolar=2):
            for i in range(9):
                foto(f"{k}23_conferir_{i}")
                if not tocar("Tudo certo", 2, exato=True) or not achar("Tudo certo", exato=True): break
            foto(f"{k}24_pronta"); caiu("conferir"); voltar(2)
        topo(); tocar("Moto conferida", 4, rolar=2)
        for i in range(8):
            if not achar("Tudo certo", exato=True): break
            tocar("Precisa de cuidado" if i in (1, 3) else "Tudo certo", 2, exato=True)
        foto(f"{k}25_falta_cuidar"); caiu("falta cuidar")
    # Ler o painel de uma foto da galeria (um painel desenhado), confirmar e ver todas as peças andarem
    adb("push", str(Path(__file__).with_name("painel.jpg")), "/sdcard/Pictures/painel.jpg"); sh("content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(3)
    preparar("claro", tipo="porto", moto="street"); abrir(6); aba()
    if tocar("Escolher da galeria", 5, exato=True, rolar=1):
        foto("p01_galeria")
        for alvo in ("Photo taken", "painel.jpg", "painel"):
            if achar(alvo): tocar(alvo, 3); break
        if achar("Add") and not achar("Foto do painel"): tocar("Add", 3)
        for _ in range(10):
            if not achar("Lendo o painel"): break
            time.sleep(2)
        foto("p02_lida"); descer(); foto("p03_lida2"); caiu("ler o painel")
        if not achar("7.544 km"): falhas.append("a foto do painel não deu 7.544 km")
        if tocar("Está certo", 3, exato=True): foto("p04_todas_andaram"); caiu("confirmar o km")
        voltar(2); topo(); foto("p05_pecas_depois")
        # Abrir a câmera e desistir não pode derrubar o app
        if tocar("Foto do painel", 6, exato=True): foto("p06_camera"); voltar(3); voltar(1) if not achar("Garagem") else None; caiu("abrir a câmera")
    # O quadro "Seu consumo" com o que já foi salvo: estimativa, média e o que falta
    for caso in ("estimativa", "media", "falta"):
        preparar("escuro" if caso == "media" else "claro", tipo="porto", moto="street", consumo=caso); abrir(6); tocar("Abastecer", 3, exato=True); descer(); foto(f"q_{caso}"); caiu(f"consumo, {caso}")
    # Registrar de verdade: a corrente vencida passa a em dia, e a revisão geral anda para a próxima
    preparar("claro", tipo="porto", moto="street"); abrir(6); aba(); tocar("Lubrifiquei", 2, exato=True); tocar("Registrar", 2, exato=True); foto("u01_registrada"); caiu("registrar")
    tocar("Estrada", 3, exato=True); foto("u02_estrada_depois")
    if tocar("Revisão dos", 3, rolar=2) and tocar("Já fiz, registrar", 3) and tocar("Salvar", 3, exato=True): foto("u03_depois_da_revisao"); caiu("salvar a revisão")
    for m in ("scooter", "trail", "bigtrail", "esportiva", "custom"):
        preparar("claro", tipo="porto", moto=m); abrir(6); aba(); foto(f"m_{m}1_pecas"); caiu(f"peças, {m}"); tocar("Estrada", 3, exato=True); foto(f"m_{m}2_estrada")
        if m in ("scooter", "custom"): voltar(2); aba(); tocar("Peças", 2, exato=True); tocar("Como fazer", 3, exato=True); foto(f"m_{m}3_ficha"); caiu(f"ficha, {m}")
    # Letras grandes, letra grande do celular e tela pequena
    preparar("claro", grande=True, tipo="porto", moto="scooter"); abrir(6); aba(); foto("x01_letras_grandes"); tocar("Estrada", 3, exato=True); foto("x02_letras_grandes_estrada"); caiu("letras grandes")
    sh("settings put system font_scale 1.3"); time.sleep(2); preparar("claro", tipo="porto", moto="street"); abrir(6); aba(); foto("x03_letra_do_celular"); tocar("Lubrifiquei", 2, exato=True); foto("x04_janela"); voltar(1); tocar("Estrada", 3, exato=True); foto("x05_estrada")
    sh("settings put system font_scale 1.0"); sh("wm size 720x1600"); sh("wm density 320"); time.sleep(3); preparar("claro", tipo="porto", moto="scooter"); abrir(7); aba(); foto("x06_tela_pequena"); tocar("Estrada", 3, exato=True); foto("x07_tela_pequena_estrada"); caiu("tela pequena")
    sh("wm size reset"); sh("wm density reset"); time.sleep(3)
    preparar("claro", tipo="porto", moto="trail"); abrir(5); aba()
    print(sh(f"monkey -p {PKG} --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --throttle 60 -s 11 2500", t=500)[-600:]); time.sleep(2); foto("z_monkey_revisao"); caiu("toques ao acaso na revisão")


def cadastro():
    """Quem abre o app pela primeira vez: escreve a moto, o app preenche. Depois, uma moto que não está na lista."""
    def escrever(t): tocar("Marca ou modelo", 1, exato=True); sh(f"input text '{t}'"); time.sleep(2)

    sh(f"pm clear {PKG}"); sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS"); abrir(8); foto("k01_primeira_vez"); caiu("primeira vez")
    escrever("pop"); foto("k02_escreveu"); time.sleep(12); foto("k03_com_internet"); voltar(1); caiu("procurar a moto")
    if not tocar("Honda Pop 110i ES", 3, exato=True): falhas.append("a Pop não apareceu"); return
    foto("k04_ficha"); caiu("ficha da Pop"); descer(); foto("k05_ficha2")
    if tocar("Salvar", 2, exato=True): foto("k06_falta_km")
    if not achar("Falta dizer"): falhas.append("salvou sem o km")
    if tocar("Km que está no painel", 1, rolar=1): sh("input text '7302'"); time.sleep(1); voltar(1); descer(); foto("k07_pronta")
    tocar("Salvar", 5, exato=True); foto("k08_garagem"); caiu("salvar a moto")
    if not achar("Garagem"): falhas.append("não foi para a garagem depois de salvar")
    tocar("Revisão", 4, exato=True); foto("k09_revisao"); caiu("revisão depois do cadastro")
    # Quem já tem moto: a ficha dela, corrigir uma linha e trocar por uma que só existe na internet
    tocar("Mais", 2, exato=True); tocar("Minha moto", 3, rolar=2); foto("k10_minha_moto")
    if tocar("Freios", 2, exato=True): foto("k11_freios"); tocar("Cancelar", 1.5, exato=True)
    if tocar("Sua moto", 2, exato=True): foto("k12_tipos"); tocar("Cancelar", 1.5, exato=True)
    if tocar("Trocar", 2, exato=True):
        escrever("shadow"); time.sleep(25); foto("k13_shadow"); voltar(1); caiu("procurar na internet")
        if tocar("Honda Shadow", 8, rolar=1): foto("k14_anos"); tocar("20", 4); foto("k15_escolher_jeito"); caiu("moto da internet"); descer(); foto("k16_escolher_jeito2")
        else: falhas.append("a internet não achou a Shadow")
    preparar("escuro", tipo="porto", moto="trail"); abrir(6); tocar("Mais", 2, exato=True); tocar("Minha moto", 3, rolar=2); foto("k17_noite"); tocar("Trocar", 2, exato=True); escrever("yamaha"); time.sleep(4); foto("k18_noite_lista"); caiu("cadastro, noite")
    preparar("claro", grande=True, tipo="porto", moto="scooter"); abrir(6); tocar("Mais", 2, exato=True); tocar("Minha moto", 3, rolar=2); foto("k19_letras_grandes"); descer(); foto("k20_letras_grandes2"); caiu("cadastro, letras grandes")


def _escrever(t): tocar("Marca ou modelo", 1, exato=True); sh(f"input text '{t}'"); time.sleep(2)
def _minha_moto(): abrir(6); tocar("Mais", 2, exato=True); tocar("Minha moto", 3, rolar=2); tocar("Trocar", 2, exato=True)
def _a_mao(nome): _escrever(nome); time.sleep(3); voltar(1); tocar("Não achei a minha", 3, rolar=2)


def ficha():
    """A ficha sem chave de IA, na parte que não usa internet: à mão, "não sei" e a foto do manual."""
    adb("push", str(Path(__file__).with_name("ficha.jpg")), "/sdcard/Pictures/ficha.jpg"); sh("content call --uri content://media --method scan_volume --arg external_primary")
    # À mão: tudo em aberto, "não sei" e o que falta
    preparar("claro", tipo="porto", moto="street"); _minha_moto(); _a_mao("minha custom 600"); foto("f06_jeito_a_mao")
    if tocar("Preencher à mão", 3, exato=True):
        foto("f07_em_branco")
        if tocar("Freios", 2, exato=True): foto("f08_janela_freios"); tocar("Não sei", 2, exato=True); foto("f09_nao_sei")
        descer(); foto("f10_em_branco2"); caiu("preencher à mão"); tocar("Não sei o resto", 2, rolar=1); sh("input swipe 540 700 540 2000 150"); time.sleep(1); foto("f11_mais_comum")
        voltar(2); foto("f12_voltou_ao_jeito")
    # A foto do manual, vinda da galeria
    if tocar("Foto ou print da ficha", 3, exato=True):
        foto("f13_foto_vazia"); tocar("Da galeria", 5, exato=True); foto("f14_galeria")
        for alvo in ("Photo taken", "ficha.jpg", "ficha"):
            if achar(alvo): tocar(alvo, 3); break
        if achar("Add") and not achar("Foto da ficha"): tocar("Add", 3)
        for _ in range(10):
            if not achar("Lendo a foto"): break
            time.sleep(2)
        foto("f15_foto_lida"); caiu("ler a foto da ficha")
        if not achar("Li 5 dos 6"): falhas.append("a foto da ficha não deu 5 dos 6 dados")
        descer(); foto("f16_foto_lida2")
        if tocar("Usar estes dados", 3, exato=True): foto("f17_da_foto"); caiu("usar a foto")
    preparar("escuro", tipo="porto", moto="custom"); _minha_moto(); _a_mao("shadow 600"); foto("f18_noite_jeito"); tocar("Preencher à mão", 3, exato=True); foto("f18b_noite_em_branco")
    preparar("claro", grande=True, tipo="porto", moto="custom"); _minha_moto(); _a_mao("shadow 750"); foto("f21_grande_jeito"); tocar("Preencher à mão", 3, exato=True); foto("f21b_grande_em_branco"); caiu("ficha, letras grandes")


def pesquisa():
    """A pesquisa dentro do app: abrir a busca, entrar numa página, ler e usar. Depois, sem internet e com letras grandes."""
    def resultados():
        """Os resultados da busca que falam da moto, de cima para baixo."""
        r = []
        for n in nos():
            t = f"{n.get('text')} {n.get('content-desc')}"; b = list(map(int, re.findall(r"\d+", n.get("bounds")))); y = (b[1] + b[3]) // 2
            if "shadow" in t.lower() and "abril" not in t.lower() and (".com" in t or "http" in t or len(t) > 45) and not t.strip().lower().startswith("ficha técnica honda shadow 750 2") and n.get('clickable') == 'true' and 420 < y < 1850 and b[2] - b[0] > 300: r.append(((b[0] + b[2]) // 2, y, t[:70]))
        return r

    preparar("claro", tipo="porto", moto="street"); _minha_moto()
    _escrever("shadow%s750"); time.sleep(25); voltar(1)
    if tocar("Honda S", 8, rolar=1): foto("f00_anos"); tocar("20", 4)
    else: falhas.append("a internet não achou a Shadow"); _a_mao("")
    foto("f01_jeito"); caiu("escolher o jeito")
    if tocar("Pesquisar na internet", 15, exato=True):
        foto("f02_busca"); caiu("abrir a pesquisa"); melhor = 0
        for i in range(6):
            r = resultados(); print("resultados:", r, flush=True)
            if i >= 2: sh("input swipe 540 1500 540 900 300"); time.sleep(2); r = resultados()
            if len(r) <= i % 2: foto(f"f03_sem_resultado{i}"); continue
            x, y, t = r[i % 2]; sh(f"input tap {x} {y}"); time.sleep(16); foto(f"f03_pagina{i}"); caiu(f"página {t}")
            m = re.search(r"Achei (\d) dos 6", tela()); achou = int(m.group(1)) if m else 0; print("página", i, t, "->", achou, flush=True); melhor = max(melhor, achou)
            if achou:
                for v in range(3): tocar("Ver onde", 2, exato=True); foto(f"f03_onde{i}{v}")
            if achou >= 4 or (i == 5 and achou): break
            voltar(6)
        (SAIDA / "ficha_lida.txt").write_text(f"melhor página: {melhor} dos 6")
        if tocar("Usar esta página", 3, exato=True): foto("f04_lida"); caiu("usar a página"); descer(); foto("f05_lida2")
        else: falhas.append("não deu para usar nenhuma página")
        sh("input swipe 540 700 540 2000 150"); time.sleep(1)
    # Sem internet, à noite e com letras grandes
    sh("cmd connectivity airplane-mode enable"); time.sleep(4)
    preparar("escuro", tipo="porto", moto="custom"); _minha_moto(); _a_mao("shadow 600"); foto("f18_noite_jeito")
    if tocar("Pesquisar na internet", 8, exato=True): foto("f19_noite_sem_internet"); tocar("Tentar de novo", 5, exato=True); foto("f19b_tentou_de_novo"); caiu("pesquisa sem internet"); voltar(3); foto("f20_noite_voltou")
    sh("cmd connectivity airplane-mode disable"); time.sleep(10)
    preparar("claro", grande=True, tipo="porto", moto="custom"); _minha_moto(); _a_mao("shadow 750"); foto("f21_grande_jeito")
    if tocar("Pesquisar na internet", 15, exato=True): foto("f22_grande_busca"); voltar(3); caiu("pesquisa, letras grandes")


def km():
    """O km com a casa decimal colada: conserta o que já entrou errado e pergunta antes de salvar outro."""
    preparar("claro", tipo="porto", moto="street", errado=True); abrir(8); foto("q01_garagem"); caiu("garagem com km errado")
    tocar("Mais", 2, exato=True); tocar("Medalhas", 3, rolar=1); foto("q02_medalhas_antes")
    if achar("Volta ao Brasil, desbloqueada"): falhas.append("a medalha do km errado continuou")
    tocar("Abastecer", 3, exato=True); foto("q03_abastecer")
    if tocar("Outro km", 2, exato=True): foto("q04_corrigir"); tocar("Cancelar", 2, exato=True)
    if tocar("Era 7.700 km", 3, exato=True): foto("q05_arrumado"); caiu("arrumar o km")
    if achar("parece errado"): falhas.append("o aviso do km ficou depois de arrumar")
    if tocar("Km no painel", 1): sh("input text '7801.0'"); time.sleep(1); foto("q06_com_ponto")
    if not achar("7.801 km. Rodou 101 km"): falhas.append("7801.0 não virou 7.801")
    abrir(2); sh(f"am force-stop {PKG}"); abrir(6); tocar("Abastecer", 3, exato=True)
    if tocar("Km no painel", 1): sh("input text '78010'"); time.sleep(1)
    if tocar("Litros", 1): sh("input text '3.1'"); time.sleep(1)
    voltar(1); foto("q07_pulou")
    if tocar("Salvar abastecimento", 2, exato=True, rolar=2): foto("q08_pergunta"); caiu("pergunta do km")
    if tocar("São 7.801 km", 3, exato=True): foto("q09_salvo")
    else: falhas.append("não perguntou sobre o km")
    abrir(2); sh(f"am force-stop {PKG}"); abrir(6); foto("q10_garagem_certa")
    if not achar("7.801"): falhas.append("a garagem não ficou com 7.801 km")
    tocar("Mais", 2, exato=True); tocar("Medalhas", 3, rolar=1); foto("q11_medalhas_depois")
    preparar("escuro", grande=True, tipo="porto", moto="street", errado=True); abrir(8); foto("q12_noite_grande"); caiu("km errado, letras grandes")


def oleo():
    """O óleo com dois prazos: muda o limite, olha o nível, completa, e o aviso de quem completa demais."""
    def ficha(): tocar("Revisão", 4, exato=True); tocar("Peças", 2, exato=True); tocar("Óleo do motor", 2); tocar("Como fazer", 3, exato=True, rolar=2)

    def topo():
        for _ in range(3): sh("input swipe 540 900 540 2000 120")
        time.sleep(1)

    preparar("claro", tipo="porto", moto="street", oleo="vencido"); abrir(8); foto("o01_garagem_vencida"); ficha(); foto("o02_ficha_vencida"); caiu("ficha do óleo")
    if tocar("Mudar", 3, exato=True, rolar=3):
        foto("o03_prazo"); caiu("prazo do óleo")
        tocar("Aumentar: trocar no máximo com", 1); tocar("Aumentar: trocar no máximo com", 1); tocar("Diminuir: ou depois de", 1); foto("o04_prazo_mudado")
        if not (achar("2.000 km", True) and achar("11 meses", True)): falhas.append("os botões do prazo não mudaram os números")
        descer(); foto("o05_prazo_fim"); tocar("Salvar", 3, exato=True)
    topo(); foto("o06_hora_de_olhar"); caiu("hora de olhar")
    if not achar("Hora de olhar o nível"): falhas.append("não ficou na hora de olhar o nível")
    descer(); foto("o07_hora_de_olhar2"); topo(); voltar(3); foto("o08_pecas"); tocar("Estrada", 3, exato=True); foto("o09_estrada")
    tocar("Garagem", 4, exato=True); foto("o10_garagem_olhar"); tocar("nível do óleo", 2, exato=True, rolar=2); foto("o11_janela_garagem"); tocar("Cancelar", 2, exato=True)
    ficha()
    if tocar("Completei", 3, exato=True): foto("o12_conferido"); caiu("completar")
    if not (achar("Nível conferido") and achar("Olhar de novo em 500 km")): falhas.append("completar não deixou em dia")
    descer(); foto("o13_linha_do_tempo"); topo()
    sh(f"am force-stop {PKG}"); abrir(6); foto("o14_garagem_em_dia"); ficha(); foto("o15_guardado")
    if not achar("Completou hoje"): falhas.append("a olhada não ficou guardada")
    if tocar("Anotei errado, apagar", 2, exato=True): foto("o16_apagado")
    if not achar("Hora de olhar o nível"): falhas.append("apagar não voltou para a hora de olhar")
    preparar("claro", tipo="porto", moto="street", oleo="limite"); abrir(8); ficha(); foto("o17_limite"); caiu("limite"); descer(); foto("o18_limite2")
    if not achar("Completou o óleo"): falhas.append("as olhadas não estão na linha do tempo")
    preparar("escuro", tipo="porto", moto="bigtrail", oleo="limite"); abrir(8); ficha(); foto("o19_noite_limite"); tocar("Mudar", 3, exato=True, rolar=4); foto("o20_noite_prazo"); caiu("prazo, noite")
    preparar("escuro", grande=True, tipo="porto", moto="scooter", oleo="limite"); abrir(8); ficha(); foto("o21_grande"); descer(); foto("o22_grande2"); tocar("Mudar", 3, exato=True, rolar=5); foto("o23_grande_prazo"); descer(); foto("o24_grande_prazo2"); caiu("óleo, letras grandes")


def lugar(la, lo, vezes=4):
    for _ in range(vezes): adb("emu", "geo", "fix", f"{lo:.6f}", f"{la:.6f}"); time.sleep(1.5)


def desafio():
    """A selfie só na frente da prefeitura, as provas antigas conferidas de novo e o aviso de problema."""
    sh(f"pm grant {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION")
    ir = lambda: (tocar("Mais", 3, exato=True), tocar("Desafios", 3, exato=True), tocar("Desafio Amapá 16", 3))
    # Tudo isto sem internet: uma cidade demorada no mapa não pode segurar o que o app já sabe
    sh("svc wifi disable"); sh("svc data disable"); time.sleep(4)
    lugar(0.0349, -51.0794); preparar("claro", desafio=True); abrir(12); foto("y01_aviso"); caiu("aviso das selfies")
    for t in ("Conferi suas selfies", "Saiu do passaporte: Oiapoque", "Turista"):
        if not achar(t): falhas.append(f"o aviso não falou de: {t}")
    tocar("Entendi", 3, exato=True); foto("y02_garagem"); ir(); foto("y03_lista"); caiu("lista do desafio")
    # Só Santana vale: em Porto Grande a foto foi no centro, a 387 m da prefeitura que o mapa mostra
    if not achar("1 de 16 cidades"): falhas.append("a contagem do desafio não ficou em 1 de 16")
    if not achar("não valeu"): falhas.append("a selfie longe da prefeitura continuou valendo")
    lugar(0.0349, -51.0794); tocar("Refazer lá", 8, exato=True, rolar=3); foto("y04_longe"); caiu("longe da prefeitura")
    if not achar("Você está longe"): falhas.append("não disse que está longe")
    if tocar("Problema com a prefeitura?", 3, exato=True, rolar=1):
        foto("y05_problema"); tocar("Em reforma ou interditada", 2, exato=True); foto("y06_reforma"); tocar("Usar este aviso", 3, exato=True); foto("y07_reforma_longe")
        if not achar("Você está longe"): falhas.append("em reforma liberou longe do prédio")
        tocar("Mudar", 3, exato=True); tocar("Mudou de endereço", 2, exato=True); tocar("Usar este aviso", 2, exato=True); foto("y08_falta_explicar")
        if tocar("Onde ela fica agora?", 2): sh("input text 'Agora%sfica%sna%spraca'"); time.sleep(2); foto("y09_explicou"); voltar()
        tocar("Usar este aviso", 5, exato=True); foto("y10_com_aviso"); caiu("aviso de problema")
        if not achar("com aviso"): falhas.append("mudou de endereço não liberou com aviso")
        tocar("Tirar o aviso", 2, exato=True, rolar=1)
    lugar(0.0408, -51.0576, 8); time.sleep(4); foto("y11_chegou"); caiu("na prefeitura")
    if not achar("Você chegou"): falhas.append("na frente da prefeitura não liberou")
    if tocar("Tirar selfie", 8, exato=True, rolar=1):
        foto("y12_camera")
        for alvo in ("Shutter", "Take photo", "Shutter button"):
            if tocar(alvo, 6): break
        for alvo in ("Done", "OK"):
            if tocar(alvo, 4, exato=True): break
        lugar(0.0408, -51.0576, 6); time.sleep(12); foto("y13_depois_da_foto"); caiu("tirar a selfie")
        if not achar("2 de 16 cidades"): falhas.append("a selfie na frente não contou")
        # As que valem ficam no fim da lista
        for _ in range(9): descer()
        foto("y13b_fim_da_lista")
        if tocar("Ver foto", 4, exato=True): foto("y14_foto"); voltar()
    preparar("escuro", desafio=True, grande=True); abrir(12); foto("y15_noite_aviso"); tocar("Entendi", 3, exato=True, rolar=2); ir(); foto("y16_noite_lista"); caiu("desafio, noite e letras grandes")
    # O que o mapa sabe das cidades do Amapá que o app não traz prontas
    sh("svc wifi enable"); sh("svc data enable"); time.sleep(15)
    preparar("claro", desafio="centro"); abrir(150); foto("y17_outras_cidades"); tocar("Entendi", 3, exato=True) if achar("Entendi") else None; ir(); foto("y18_outras_lista"); caiu("cidades sem prefeitura no app")
    x = sh(f"run-as {PKG} cat shared_prefs/rodae.xml"); m = re.search(r'name="prefeituras">(.*?)</string>', x, re.S)
    (SAIDA / "prefeituras.txt").write_text(m[1].replace("&quot;", '"') if m else "nada"); print("PREFEITURAS", m[1].replace("&quot;", '"') if m else "nada")


def pausa():
    """Pausar, continuar, fechar o app no meio, terminar e descartar."""
    sh(f"pm grant {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION")
    r, _ = dados.rota_oiapoque(); ac = dados.acumulado(r); i0 = next(i for i, x in enumerate(ac) if x >= 94); passo = [0]; andando = [True]

    def andar():
        while andando[0]:
            k = passo[0]; a, b, f = r[i0 + k // 8], r[i0 + 1 + k // 8], (k % 8) / 8
            subprocess.run(["adb", "emu", "geo", "fix", f"{a[1] + (b[1] - a[1]) * f:.6f}", f"{a[0] + (b[0] - a[0]) * f:.6f}"], capture_output=True); passo[0] += 1; time.sleep(2)

    def km():
        m = [x for x in (re.match(r"([0-9]+),([0-9]) km$", n.get("text") or "") for n in nos()) if x]
        return float(f"{m[0][1]}.{m[0][2]}") if m else None

    threading.Thread(target=andar, daemon=True).start(); time.sleep(4)
    preparar("claro"); abrir(6); tocar("Ver plano", 4); tocar("Começar a viagem", 40); foto("w01_gravando"); caiu("gravando")
    tocar("Pausar", 4, exato=True, rolar=2); topo_prancheta(); foto("w02_pausada"); caiu("pausar"); antes = km()
    if not achar("Viagem pausada"): falhas.append("não pausou")
    time.sleep(15); depois = km(); print("km na pausa", antes, depois)
    if antes != depois: falhas.append(f"andou durante a pausa: {antes} para {depois}")
    tocar("Garagem", 4, exato=True); foto("w03_garagem_pausada"); sh("cmd statusbar expand-notifications"); time.sleep(2); foto("w04_notificacao"); sh("cmd statusbar collapse"); time.sleep(1)
    sh(f"am force-stop {PKG}"); time.sleep(2); abrir(7); tocar("Viagem pausada", 5, rolar=2); foto("w05_abriu_de_novo"); caiu("abrir de novo pausada")
    if not achar("Viagem pausada"): falhas.append("a pausa se perdeu quando o app fechou")
    tocar("Continuar viagem", 30, exato=True); topo_prancheta(); foto("w06_continuou"); caiu("continuar")
    if not achar("Gravando"): falhas.append("não continuou")
    time.sleep(70); sh(f"am force-stop {PKG}"); time.sleep(2); abrir(7); tocar("Viagem pausada", 5, rolar=2); foto("w07_caiu"); caiu("app fechado gravando")
    if not achar("A gravação parou"): falhas.append("o app fechado no meio da gravação perdeu a viagem")
    if tocar("Terminar", 3, exato=True, rolar=2): foto("w08_terminar"); caiu("terminar")
    if tocar("Descartar sem salvar", 2, exato=True): foto("w09_descartar"); tocar("Voltar", 2, exato=True)
    if tocar("Salvar viagem", 6, exato=True): foto("w10_salva"); caiu("salvar depois da pausa")
    if tocar("Ver minhas viagens", 4, exato=True, rolar=2): foto("w11_minhas_viagens"); tocar("Ver no mapa", 12, rolar=1); foto("w12_no_mapa")
    preparar("escuro"); abrir(6); tocar("Ver plano", 4); tocar("Começar a viagem", 25); tocar("Pausar", 4, exato=True, rolar=2); topo_prancheta(); foto("w13_noite_pausada"); caiu("pausada, noite")
    if tocar("Terminar", 3, exato=True, rolar=2): foto("w14_noite_terminar"); tocar("Descartar sem salvar", 2, exato=True); tocar("Descartar", 4, exato=True); foto("w15_descartada"); caiu("descartar")
    andando[0] = False


def topo_prancheta():
    sh("input swipe 540 1500 540 2050 200"); time.sleep(1)


{"cadastro": cadastro, "ficha": ficha, "pesquisa": pesquisa, "km": km, "oleo": oleo, "desafio": desafio, "pausa": pausa, "revisao": revisao, "planejar": planejar, "claro": lambda: telas("claro"), "escuro": lambda: telas("escuro"), "tamanhos": tamanhos, "gravando": gravando}[PARTE]()
(SAIDA / f"falhas_{PARTE}.txt").write_text("\n".join(falhas) or "nenhuma"); print("\nFALHAS:", falhas or "nenhuma")

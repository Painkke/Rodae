"""Abre o app num celular virtual, passa pelas telas e fotografa cada uma. Uso: python3 fotografar.py <apk> <pasta>"""
import json, re, subprocess, sys, threading, time
from pathlib import Path
import dados

APK, SAIDA = sys.argv[1], Path(sys.argv[2])
SAIDA.mkdir(parents=True, exist_ok=True)
PKG = "com.painkke.rodae"
falhas = []


def adb(*a, entrada=None, binario=False, t=60):
    r = subprocess.run(["adb", *a], input=entrada, capture_output=True, timeout=t)
    return r.stdout if binario else r.stdout.decode("utf-8", "replace")


def sh(c, t=60): return adb("shell", c, t=t)


def guardar(caminho, texto):
    """Escreve um arquivo dentro da pasta privada do app (a versão de teste deixa)."""
    pasta = caminho.rsplit("/", 1)[0]
    subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p {pasta} && cat > {caminho}'"], input=texto.encode(), check=True, timeout=60)


def preparar(tema="claro", grande=False, muitas=False, com_plano=True):
    sh(f"am force-stop {PKG}")
    agora = int(time.time() * 1000)
    guardar("shared_prefs/rodae.xml", dados.xml(dados.prefs(agora, tema, grande, muitas)))
    sh(f"run-as {PKG} rm -rf files/planos")
    if com_plano:
        pl = dados.plano(agora); guardar(f"files/planos/{pl['id']}.json", json.dumps(pl))


def abrir(espera=5):
    sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(espera)


def foto(nome):
    (SAIDA / f"{nome}.png").write_bytes(adb("exec-out", "screencap", "-p", binario=True)); print("foto", nome, flush=True)


def tela():
    for _ in range(5):
        sh("rm -f /sdcard/ui.xml"); sh("uiautomator dump /sdcard/ui.xml"); x = sh("cat /sdcard/ui.xml")
        if "<node" in x: return x
        time.sleep(1.5)
    return ""


def achar(texto, exato=False):
    for m in re.finditer(r"<node [^>]*>", tela()):
        n = m.group(0)
        t = [re.search(rf' {k}="([^"]*)"', n).group(1) for k in ("text", "content-desc")]
        if any((x == texto) if exato else (texto in x) for x in t if x):
            b = list(map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups()))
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


adb("install", "-r", "-g", APK, t=180)
sh(f"pm revoke {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm revoke {PKG} android.permission.ACCESS_COARSE_LOCATION")
sh("settings put secure location_mode 3"); sh("settings put global sysui_demo_allowed 1"); adb("logcat", "-c")

# 1. Primeira vez, sem nada
abrir(8); foto("00_primeira_vez"); caiu("primeira vez")

# 2. Cada tela no claro e no noturno
for tema in ("claro", "escuro"):
    preparar(tema); abrir(6); k = tema[0]
    foto(f"{k}01_garagem")
    if tocar("Ver plano", 4): foto(f"{k}02_plano"); descer(); foto(f"{k}03_plano_rolado"); descer(); foto(f"{k}04_plano_fim"); caiu("plano")
    sh("input swipe 540 700 540 2000 200"); sh("input swipe 540 700 540 2000 200"); time.sleep(1)
    if tocar("Clima, gasolina", 3, rolar=2): foto(f"{k}05_plano_detalhes"); descer(); foto(f"{k}06_plano_detalhes2"); descer(); foto(f"{k}07_plano_detalhes3")
    voltar(3); foto(f"{k}08_voltou_garagem")
    tocar("Mapa", 5, exato=True); foto(f"{k}09_mapa"); caiu("mapa")
    sh("input tap 420 700"); time.sleep(1.5); foto(f"{k}10_mapa_municipio")
    if tocar("Fechar", 1): pass
    if tema == "claro":
        if tocar("Para onde vamos", 2): sh("input text 'Itaubal'"); time.sleep(1.5); foto(f"{k}11_mapa_teclado"); tocar("Planejar", 3, exato=True); foto(f"{k}12_form"); descer(); foto(f"{k}13_form2"); descer(); foto(f"{k}14_form3"); voltar()
        tocar("Mapa", 3, exato=True); tocar("Postos", 4, exato=True); foto(f"{k}15_perto_sem_permissao"); voltar()
    tocar("Revisão", 4, exato=True); foto(f"{k}16_revisao"); caiu("revisão")
    if tocar("Histórico", 2): foto(f"{k}17_historico")
    if tocar("Registrar manuten", 2): foto(f"{k}18_registrar"); voltar()
    tocar("Abastecer", 3, exato=True); foto(f"{k}19_abastecer"); descer(); foto(f"{k}20_abastecer2")
    tocar("Mais", 3, exato=True); foto(f"{k}21_mais"); caiu("mais"); descer(); foto(f"{k}22_mais2")
    for i, n in enumerate(("Medalhas", "Passaporte de cidades", "Desafios", "Minha moto", "Checklist", "Diário de viagem", "Retrospectiva", "Minhas viagens", "Ajustes", "Emergência")):
        tocar("Mais", 1.5, exato=True)
        if tocar(n, 3, rolar=2): foto(f"{k}{23 + i}_{n.split()[0].lower()}"); caiu(n)
        voltar()

# 3. Garagem cheia, letras grandes e letra grande do próprio celular
preparar("claro", muitas=True); abrir(6); foto("d01_garagem_cheia"); caiu("garagem cheia")
tocar("Mapa", 5, exato=True); foto("d02_mapa_cheio")
preparar("claro", grande=True); abrir(6); foto("g01_garagem"); tocar("Ver plano", 4); foto("g02_plano"); voltar(); tocar("Mapa", 4, exato=True); foto("g03_mapa"); tocar("Revisão", 3, exato=True); foto("g04_revisao"); tocar("Mais", 2, exato=True); foto("g05_mais")
sh("settings put system font_scale 1.3"); preparar("claro"); abrir(6); foto("h01_garagem"); tocar("Ver plano", 4); foto("h02_plano"); voltar(); tocar("Mapa", 4, exato=True); foto("h03_mapa"); tocar("Revisão", 3, exato=True); foto("h04_revisao"); sh("settings put system font_scale 1.0")

# 4. Tela pequena (720 x 1600), sem viagem marcada
sh("wm size 720x1600"); sh("wm density 320"); preparar("claro", com_plano=False); abrir(7); foto("p01_garagem")
for a, n in (("Mapa", "p02_mapa"), ("Revisão", "p03_revisao"), ("Mais", "p04_mais"), ("Abastecer", "p05_abastecer")): tocar(a, 4, exato=True); foto(n)
caiu("tela pequena"); sh("wm size reset"); sh("wm density reset"); time.sleep(2)

# 5. Gravando, com a moto andando na BR-156 perto de Porto Grande
sh(f"pm grant {PKG} android.permission.ACCESS_FINE_LOCATION"); sh(f"pm grant {PKG} android.permission.ACCESS_COARSE_LOCATION")
r, _ = dados.rota_oiapoque(); ac = dados.acumulado(r)
i0 = next(i for i, x in enumerate(ac) if x >= 94)
seguir = True


def andar():
    a = r[i0]; k = 0
    while seguir:
        alvo = r[i0 + 1 + k // 8]; ant = r[i0 + k // 8]; f = (k % 8) / 8
        la, lo = ant[0] + (alvo[0] - ant[0]) * f, ant[1] + (alvo[1] - ant[1]) * f
        subprocess.run(["adb", "emu", "geo", "fix", f"{lo:.6f}", f"{la:.6f}"], capture_output=True); k += 1; time.sleep(2)


th = threading.Thread(target=andar, daemon=True); th.start(); time.sleep(6)
for tema in ("claro", "escuro"):
    preparar(tema); abrir(6)
    tocar("Ver plano", 4); tocar("Começar a viagem", 30); foto(f"{tema[0]}40_gravando"); caiu("gravando")
    if tocar("Ver as ruas", 12): foto(f"{tema[0]}41_gravando_ruas")
    if tocar("Garagem", 5, exato=True): foto(f"{tema[0]}42_garagem_gravando")
    if tocar("Gravando", 5): foto(f"{tema[0]}43_voltou")
    if tocar("Parar e salvar", 6, rolar=1): foto(f"{tema[0]}44_salva"); caiu("salvar")
    if tema == "claro": tocar("Mapa", 3, exato=True); tocar("Postos", 25, exato=True); foto("c45_perto")
seguir = False

# 6. Toques ao acaso, para ver se alguma tela fecha o app
preparar("claro", muitas=True); abrir(5)
print(sh(f"monkey -p {PKG} --pct-syskeys 0 --pct-appswitch 0 --pct-anyevent 0 --throttle 60 -s 7 2500", t=400)[-600:]); time.sleep(2); foto("z_monkey"); caiu("toques ao acaso")

(SAIDA / "falhas.txt").write_text("\n".join(falhas) or "nenhuma"); print("\nFALHAS:", falhas or "nenhuma")

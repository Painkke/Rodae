package com.painkke.rodae

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray

/*
 * A pesquisa dentro do app: a pessoa navega como no navegador, e o app lê a página que está aberta. Não usa
 * chave de ninguém. O que é lido fica no celular; só vai para a ficha se a pessoa tocar em "Usar esta página".
 */

/** A página aberta, já lida. [linhas] são as que responderam, para marcar na página. */
class PaginaLida(val titulo: String, val url: String, val dados: DadosDaFicha, val daMoto: Boolean, val linhas: List<String>)

/**
 * Pega o texto da página do jeito que aparece. Linha que é só link (propaganda, "veja também") fica de fora,
 * e as tabelas escondidas em "ver mais" entram.
 */
private const val PEGAR_TEXTO = """(function(){try{
var b=document.body;if(!b)return null;var links=new Set();
document.querySelectorAll('a').forEach(function(a){(a.innerText||'').split('\n').forEach(function(x){x=x.trim();if(x.length>25)links.add(x)})});
var t=(b.innerText||'').split('\n').filter(function(l){return !links.has(l.trim())}).join('\n');
document.querySelectorAll('tr').forEach(function(r){if(r.offsetParent===null)t+='\n'+Array.from(r.cells).map(function(c){return c.textContent.replace(/\s+/g,' ').trim()}).join('\t')});
return [document.title||'',t.slice(0,150000)]}catch(e){return null}})()"""

/**
 * Marca de laranja, só na tela, as linhas que o app leu. Junta o texto da página inteira, sem espaço e sem
 * maiúscula, e acha cada linha nele. Se ela é um pedaço inteiro da página (uma linha de tabela), pinta o
 * pedaço; se está no meio de um texto corrido, pinta só as palavras, sem mexer na página.
 */
private const val MARCAR = """(function(ls){try{
var f=function(s){return s.replace(/\s+/g,'').toLowerCase()},w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),n,t='',ns=[],is=[];
while(n=w.nextNode()){if(/^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE)$/.test(n.parentElement.tagName))continue;var d=f(n.data);if(d){ns.push(n);is.push(t.length);t+=d}}
var qual=function(p){var a=0,b=is.length-1;while(a<b){var m=(a+b+1)>>1;if(is[m]<=p)a=m;else b=m-1}return a};
var achar=function(q,de){for(var p=t.indexOf(q,de);p>=0;p=t.indexOf(q,p+1)){var i=qual(p),j=qual(p+q.length-1);
if(q.length>14||is[i]===p&&is[j]+f(ns[j].data).length===p+q.length)return[i,j,p+q.length]}return null};
var de=0,ms=[],rs=[];ls.map(f).forEach(function(q){if(!q)return;var r=achar(q,de)||achar(q,0);if(!r)return;de=r[2];
var g=document.createRange();g.setStart(ns[r[0]],0);g.setEnd(ns[r[1]],ns[r[1]].data.length);if(!g.getClientRects().length)return;
var e=g.commonAncestorContainer;if(e.nodeType===3)e=e.parentElement;
if(e!==document.body&&f(e.textContent)===q){e.style.backgroundColor='rgba(244,115,43,0.18)';e.style.boxShadow='inset 4px 0 0 #F4732B'}else rs.push(g);ms.push(g)});
window.rodaeMarcas=ms;window.rodaeVez=window.rodaeVez||0;
if(rs.length&&window.CSS&&CSS.highlights){if(!document.getElementById('rodae-cor')){var c=document.createElement('style');c.id='rodae-cor';c.textContent='::highlight(rodae){background-color:#FFD2B0;color:#222}';document.head.appendChild(c)}
CSS.highlights.set('rodae',new Highlight(...rs))}}catch(e){}})"""

/** Leva até a próxima linha marcada que ainda não está na tela; depois da última, volta para a primeira. */
private const val MOSTRAR = """(function(){try{var m=(window.rodaeMarcas||[]).filter(function(r){return r.getClientRects().length});if(!m.length)return;
var y=function(r){return r.getBoundingClientRect().top};m.sort(function(a,b){return y(a)-y(b)});
var i=window.rodaeVez||0,h=window.innerHeight;if(i>=m.length)i=0;
m[i].startContainer.parentElement.scrollIntoView({block:'start'});window.scrollBy(0,y(m[i])-h/4);
var k=i+1;while(k<m.length&&m[k].getBoundingClientRect().bottom<h)k++;window.rodaeVez=k}catch(e){}})()"""

private const val SEM_PAGINA = "A página não abriu. Veja a internet e tente de novo."

@Composable
fun TelaPesquisa(nome: String, ano: Int?, voltar: () -> Unit, usar: (PaginaLida) -> Unit) {
    var tela by remember { mutableStateOf<WebView?>(null) }
    var url by remember { mutableStateOf("") }
    var abrindo by remember { mutableStateOf(true) }
    var recado by remember { mutableStateOf<String?>(null) }
    var lida by remember { mutableStateOf<PaginaLida?>(null) }
    /** Muda quando o navegador precisa nascer de novo. */
    var vez by remember { mutableStateOf(0) }
    val host = Uri.parse(url).host.orEmpty().removePrefix("www.")
    val buscando = url.isEmpty() || ehBuscador(host)

    fun atras() { val t = tela; if (t != null && t.canGoBack()) { recado = null; t.goBack() } else voltar() }
    BackHandler { atras() }

    // Muita página carrega a tabela depois de abrir: o app olha de novo de tempo em tempo
    LaunchedEffect(tela, url) {
        lida = null
        if (buscando) return@LaunchedEffect
        var chegou = ""
        var feita = ""
        var olhou = 0
        while (true) {
            delay(if (olhou++ < 8) 1200L else 4000L) // depois de um tempo a página já não muda: poupa bateria
            tela?.evaluateJavascript(PEGAR_TEXTO) { r -> if (r != null && r != "null") chegou = r }
            delay(300)
            if (chegou == feita) continue
            feita = chegou
            lida = withContext(Dispatchers.Default) { lerPagina(feita, url, nome) } ?: lida
            lida?.linhas?.takeIf { it.isNotEmpty() }?.let { l -> tela?.evaluateJavascript("$MARCAR(${JSONArray(l)})", null) }
        }
    }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        Row(Modifier.fillMaxWidth().background(Topo).padding(end = 12.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoVoltar(::atras, Cream)
            Text(
                if (buscando) "ficha técnica ${nomeParaPesquisar(nome)}" + (ano?.let { " $it" } ?: "") else host,
                style = body(15, Color(0xFFC9D4E2)), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).background(CartaoEscuro).padding(horizontal = 12.dp, vertical = 11.dp),
            )
        }
        Box(Modifier.fillMaxWidth().weight(1f).background(Color.White).clipToBounds()) {
            key(vez) {
                AndroidView(
                    factory = { c ->
                        navegador(
                            c, abriu = { u, pronta -> url = u; abrindo = !pronta; if (!pronta) recado = null }, falhou = { recado = it; abrindo = false },
                            morreu = { tela = null; vez++ }, outro = { enderecoDaPesquisa(nome, ano, Buscador.OUTRO) },
                        ).also { it.loadUrl(enderecoDaPesquisa(nome, ano, Buscador.GOOGLE)); tela = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                    onRelease = { if (tela === it) tela = null; it.stopLoading(); it.destroy() },
                )
            }
            if (recado == SEM_PAGINA) Column(Modifier.fillMaxSize().background(Fundo).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Recado(SEM_PAGINA)
                PixelButton("Tentar de novo", { recado = null; abrindo = true; tela?.reload() })
            }
        }
        // Com letra grande o painel rola, para a página não sumir
        if (recado != SEM_PAGINA) Column(
            Modifier.fillMaxWidth().background(Topo).heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val p = lida
            when {
                recado != null -> Guia(recado!!)
                buscando -> Guia("Entre numa página que tenha a ficha técnica. Eu leio para você.")
                p == null -> Guia(if (abrindo) "Abrindo a página…" else "Lendo a página…")
                p.dados.achados.isEmpty() -> Guia("Não achei a ficha nesta página. Volte e tente outra.")
                else -> {
                    val n = p.dados.achados.size
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (n == 1) "Achei 1 dos 6 dados aqui" else "Achei $n dos 6 dados aqui", style = pixel(22, Cream), modifier = Modifier.weight(1f))
                        Text(
                            "Ver onde", style = body(15, Yellow, FontWeight.Bold),
                            modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Mostrar na página o que foi lido") { tela?.evaluateJavascript(MOSTRAR, null) }.padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                        )
                    }
                    EtiquetasDoQueAchei(p.dados.achados)
                    if (!p.daMoto) Text("Esta página não parece ser da ${nomeParaPesquisar(nome)}. Veja antes de usar.", style = body(15, Yellow, FontWeight.SemiBold))
                    PixelButton("Usar esta página", { usar(p) })
                }
            }
        }
    }
}

@Composable
private fun Guia(texto: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icone(IC_MAPA, Yellow, 32.dp)
        Text(texto, style = body(16, Cream, FontWeight.SemiBold), modifier = Modifier.weight(1f))
    }
}

/** Verde: achado. Apagado: não tem. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EtiquetasDoQueAchei(achados: Set<CampoFicha>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CampoFicha.values().sortedBy { it !in achados }.forEach { c ->
            val tem = c in achados
            Row(
                Modifier.background(if (tem) Color(0xFF1F5E45) else Color(0xFF26344C)).padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (tem) Icone(CERTO, Color.White, 15.dp)
                Text(if (tem) c.nome else "${c.nome}: não tem", style = body(14, if (tem) Color.White else Color(0xFFC9D4E2), FontWeight.SemiBold))
            }
        }
    }
}

private fun lerPagina(resposta: String, url: String, nome: String): PaginaLida? = try {
    val a = JSONArray(resposta)
    val titulo = a.getString(0).trim().take(90)
    val texto = a.getString(1)
    val dados = lerFicha(texto)
    val todas = texto.lines()
    val linhas = dados.linhas.sorted().mapNotNull { todas.getOrNull(it)?.trim() }.filter { it.length in 2..1500 }
    PaginaLida(titulo.ifEmpty { Uri.parse(url).host.orEmpty() }, url, dados, falaDaMoto("$titulo\n$texto", marcaDoNome(nome), nomeParaPesquisar(nome)), linhas)
} catch (e: Exception) {
    null
}

/**
 * O navegador da pesquisa. Ele só mostra páginas: não abre arquivo do celular, não vê a localização, não baixa
 * nada e não abre outros aplicativos. A página não tem como chamar o app.
 */
@SuppressLint("SetJavaScriptEnabled") // Sem isso, quase nenhum site mostra a ficha
private fun navegador(context: Context, abriu: (url: String, pronta: Boolean) -> Unit, falhou: (String) -> Unit, morreu: () -> Unit, outro: () -> String) = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) // sem isso, alguns sites saem em branco
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        setSupportMultipleWindows(false)
    }
    setDownloadListener { _, _, _, _, _ -> falhou("Isso é um arquivo, e aqui eu só leio páginas. Se for o manual, tire um print da ficha e use a foto.") }
    webViewClient = object : WebViewClient() {
        private var trocou = false

        /** O primeiro buscador não respondeu ou pediu para provar que não é robô: vai o outro, uma vez só. */
        private fun trocar(v: WebView): Boolean {
            if (trocou) return false
            trocou = true
            v.post { v.loadUrl(outro()) }
            return true
        }

        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean = when (r.url.scheme) {
            "https" -> false
            "http" -> { if (r.isForMainFrame) v.loadUrl(r.url.buildUpon().scheme("https").build().toString()); true }
            else -> true
        }

        override fun onPageStarted(v: WebView, url: String, icone: android.graphics.Bitmap?) {
            if ("google." in Uri.parse(url).host.orEmpty() && "/sorry" in url && trocar(v)) return
            abriu(url, false)
        }

        override fun onPageFinished(v: WebView, url: String) = abriu(url, true)

        // Páginas que trocam de endereço sem recarregar. Vem também depois de um erro, e aí não pode apagar o aviso
        override fun doUpdateVisitedHistory(v: WebView, url: String, recarregou: Boolean) = abriu(url, true)

        override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
            if (r.isForMainFrame && !(ehBuscador(r.url.host.orEmpty()) && trocar(v))) falhou(SEM_PAGINA)
        }

        override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: WebResourceResponse) {
            if (r.isForMainFrame && ehBuscador(r.url.host.orEmpty())) trocar(v)
        }

        // Página pesada pode derrubar o navegador: ele nasce de novo, e o app continua aberto
        override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean { morreu(); return true }
    }
}

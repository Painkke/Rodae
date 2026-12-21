package com.painkke.rodae

import android.content.Context
import android.graphics.drawable.GradientDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.draw.clipToBounds
import org.osmdroid.config.Configuration
import org.osmdroid.events.DelayedMapListener
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File

/** Um marcador no mapa. */
data class Marcador(val ponto: Ponto, val titulo: String, val detalhe: String = "", val cor: Int, val tamanhoDp: Int = 16)

/** Uma linha no mapa (rota planejada, trajeto gravado). */
data class Linha(val pontos: List<Ponto>, val cor: Int, val larguraDp: Float = 5f)

fun Ponto.geo() = GeoPoint(lat, lon)

private fun configurarOsm(context: Context) {
    val c = Configuration.getInstance()
    c.userAgentValue = context.packageName
    c.osmdroidBasePath = File(context.cacheDir, "osmdroid")
    c.osmdroidTileCache = File(context.cacheDir, "osmdroid/tiles")
    // Guarda bastante mapa no celular: o que você já viu continua aparecendo sem sinal.
    c.tileFileSystemCacheMaxBytes = 300L * 1024 * 1024
    c.tileDownloadThreads = 4
}

private fun bolinha(context: Context, cor: Int, dp: Int): GradientDrawable {
    val d = context.resources.displayMetrics.density
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(cor)
        setStroke((2 * d).toInt(), 0xFFFFFFFF.toInt())
        setSize((dp * d).toInt(), (dp * d).toInt())
    }
}

/**
 * Mapa do OpenStreetMap. [enquadrar] muda quando a tela quer reposicionar o mapa
 * (ex.: rota nova); aí ele mostra tudo que estiver em [marcadores] e [linhas].
 */
@Composable
fun MapaOsm(
    modifier: Modifier,
    centro: Ponto?,
    marcadores: List<Marcador>,
    linhas: List<Linha> = emptyList(),
    minhaPosicao: Ponto? = null,
    enquadrar: Any? = null,
    aoMover: ((Ponto) -> Unit)? = null,
    /** Mude este número para pedir de novo "vá para o centro" (mesmo que o ponto seja o mesmo). */
    pedidoCentro: Int = 0,
    /** Se passar, tocar num marcador chama isto (em vez do balãozinho padrão). */
    aoTocar: ((Marcador) -> Unit)? = null,
) {
    val context = LocalContext.current
    val mapa = remember {
        configurarOsm(context)
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.SHOW_AND_FADEOUT)
            controller.setZoom(13.0)
            controller.setCenter(GeoPoint(0.0349, -51.0694)) // Macapá, até achar a localização
            minZoomLevel = 3.0
            isHorizontalMapRepetitionEnabled = false
            isVerticalMapRepetitionEnabled = false
            setScrollableAreaLimitLatitude(MapView.getTileSystem().maxLatitude, MapView.getTileSystem().minLatitude, 0)
        }
    }
    // Avisa a tela onde o centro do mapa parou (para o "Buscar aqui").
    DisposableEffect(aoMover) {
        val ouvinte = DelayedMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                aoMover?.invoke(Ponto(mapa.mapCenter.latitude, mapa.mapCenter.longitude)); return false
            }
            override fun onZoom(event: ZoomEvent?): Boolean {
                aoMover?.invoke(Ponto(mapa.mapCenter.latitude, mapa.mapCenter.longitude)); return false
            }
        }, 400)
        mapa.addMapListener(ouvinte)
        onDispose { mapa.removeMapListener(ouvinte) }
    }
    DisposableEffect(Unit) {
        mapa.onResume()
        onDispose { mapa.onPause(); mapa.onDetach() }
    }
    LaunchedEffect(centro, pedidoCentro) {
        centro?.let { mapa.controller.animateTo(it.geo(), maxOf(mapa.zoomLevelDouble, 15.0), 600L) }
    }
    LaunchedEffect(enquadrar) {
        if (enquadrar == null) return@LaunchedEffect
        val todos = marcadores.map { it.ponto } + linhas.flatMap { it.pontos }
        if (todos.size >= 2) {
            val caixa = BoundingBox.fromGeoPoints(todos.map { it.geo() })
            mapa.post { mapa.zoomToBoundingBox(caixa.increaseByScale(1.15f), true, 60) }
        }
    }
    val escuro = Tema.escuro
    AndroidView(
        factory = { mapa },
        // Sem isso o mapa desenha por cima dos botões em volta dele.
        modifier = modifier.clipToBounds(),
        update = { m ->
            val d = m.context.resources.displayMetrics.density
            // No modo noturno o mapa fica escuro (cores invertidas) para não ofuscar na estrada.
            m.overlayManager.tilesOverlay.setColorFilter(if (escuro) TilesOverlay.INVERT_COLORS else null)
            m.overlays.clear()
            linhas.forEach { l ->
                m.overlays.add(Polyline(m).apply {
                    setPoints(l.pontos.map { it.geo() })
                    outlinePaint.color = l.cor
                    outlinePaint.strokeWidth = l.larguraDp * d
                    infoWindow = null
                })
            }
            marcadores.forEach { mk ->
                m.overlays.add(Marker(m).apply {
                    position = mk.ponto.geo()
                    title = mk.titulo
                    snippet = mk.detalhe
                    icon = bolinha(m.context, mk.cor, mk.tamanhoDp)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    if (aoTocar != null) setOnMarkerClickListener { _, _ -> aoTocar(mk); true }
                })
            }
            minhaPosicao?.let { p ->
                m.overlays.add(Marker(m).apply {
                    position = p.geo()
                    title = "Você está aqui"
                    icon = bolinha(m.context, 0xFF2B6CB0.toInt(), 20)
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                })
            }
            m.invalidate()
        },
    )
}

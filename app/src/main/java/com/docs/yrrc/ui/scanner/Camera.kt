// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.ui.scanner

import android.content.Context
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.docs.yrrc.scan.Disparo
import com.docs.yrrc.scan.Folha
import com.docs.yrrc.scan.Imagem
import com.docs.yrrc.scan.Quadro
import kotlinx.coroutines.awaitCancellation
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import android.view.Surface

enum class Flash(val nome: String) { DESLIGADO("Flash desligado"), AUTO("Flash automático"), LUZ("Luz acesa") }

/** Liga a câmera, procura a folha em cada quadro do vídeo e tira a foto em resolução cheia. */
class CameraScanner(private val ctx: Context, private val disparo: Disparo) {
    var superficie by mutableStateOf<SurfaceRequest?>(null); private set
    /** Contorno da folha no vídeo, de 0 a 1, ou nulo se não há folha à vista. */
    var quadro by mutableStateOf<Quadro?>(null); private set
    var fase by mutableStateOf(Disparo.Fase.PROCURANDO); private set
    var avanco by mutableFloatStateOf(0f); private set
    var temFlash by mutableStateOf(false); private set
    var tirando by mutableStateOf(false); private set
    var erro by mutableStateOf<String?>(null); private set
    var flash by mutableStateOf(Flash.DESLIGADO); private set
    @Volatile var automatico = true

    /** Chamado na hora da foto automática. */
    var aoDisparar: () -> Unit = {}

    private val principal = ContextCompat.getMainExecutor(ctx)
    @Volatile private var assinatura: FloatArray? = null
    @Volatile private var ocupada = false
    private var perdidoEm = 0L
    private var camera: Camera? = null
    private var captura: ImageCapture? = null
    private var video: Preview? = null
    private var analise: ImageAnalysis? = null
    /** Se o vídeo aparece deitado. Acontece em tablets e dobráveis, onde o Android não deixa travar a tela em pé. */
    var deitada by mutableStateOf(false); private set
    private var giro = Surface.ROTATION_0

    /** Avisa como a tela está. Sem isto, num tablet deitado a foto e o contorno sairiam de lado. */
    fun girar(rotacao: Int) {
        giro = rotacao
        video?.targetRotation = rotacao; captura?.targetRotation = rotacao; analise?.targetRotation = rotacao
        camera?.let { deitada = it.cameraInfo.getSensorRotationDegrees(rotacao) % 180 == 0 }
        quadro = null; assinatura = null
    }

    /** Mantém a câmera ligada enquanto a tela estiver aberta. */
    suspend fun ligar(dono: LifecycleOwner) {
        val fio = Executors.newSingleThreadExecutor()
        var cp: ProcessCameraProvider? = null
        try {
            cp = ProcessCameraProvider.awaitInstance(ctx)
            // Tudo em 4:3, o formato do sensor: vídeo, análise e foto enxergam exatamente a mesma área
            val formato = AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)
            val video = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(formato).build()).build()
            video.setSurfaceProvider { superficie = it }
            val foto = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).setJpegQuality(96)
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(formato)
                    .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY).build())
                .build()
            val analise = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageRotationEnabled(true)
                .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(formato)
                    .setResolutionStrategy(ResolutionStrategy(android.util.Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                .build()
            analise.setAnalyzer(fio) { i -> i.use(::analisar) }
            cp.unbindAll()
            val c = cp.bindToLifecycle(dono, CameraSelector.DEFAULT_BACK_CAMERA, video, foto, analise)
            camera = c; captura = foto; this.video = video; this.analise = analise; girar(giro); temFlash = c.cameraInfo.hasFlashUnit(); erro = null
            usarFlash(flash)
            awaitCancellation()
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) {
            erro = "Não foi possível abrir a câmera. Feche outros apps que estejam usando e tente de novo."
        } finally {
            cp?.unbindAll(); camera = null; captura = null; video = null; analise = null; superficie = null; fio.shutdown()
        }
    }

    private fun analisar(i: ImageProxy) {
        if (ocupada) return
        val m = pixels(i)
        val a = Folha.achar(m)
        val agora = System.currentTimeMillis()
        val ass = a?.takeIf { it.nota >= Disparo.NOTA }?.let { Disparo.assinatura(m, it.quadro) }
        val f = disparo.ver(a, ass, agora)
        val pode = f == Disparo.Fase.DISPARAR && automatico
        if (a != null) perdidoEm = agora
        principal.execute {
            if (ass != null) assinatura = ass
            if (a != null) quadro = a.quadro else if (agora - perdidoEm > 300) { quadro = null; assinatura = null }
            fase = f; avanco = if (automatico) disparo.avanco else 0f
            if (pode && !tirando && captura != null) aoDisparar()
        }
    }

    private fun pixels(i: ImageProxy): Imagem {
        val p = i.planes[0]; val b = p.buffer; val w = i.width; val h = i.height
        val px = IntArray(w * h); val linha = ByteArray(w * 4)
        for (y in 0 until h) {
            b.position(y * p.rowStride); b.get(linha)
            for (x in 0 until w) {
                val k = x * 4
                px[y * w + x] = (255 shl 24) or ((linha[k].toInt() and 255) shl 16) or ((linha[k + 1].toInt() and 255) shl 8) or (linha[k + 2].toInt() and 255)
            }
        }
        return Imagem(w, h, px)
    }

    /** Foca em [p], medido na superfície do vídeo. */
    fun focar(p: Offset) {
        val c = camera ?: return; val s = superficie?.resolution ?: return
        val alvo = SurfaceOrientedMeteringPointFactory(s.width.toFloat(), s.height.toFloat()).createPoint(p.x, p.y)
        c.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(alvo).setAutoCancelDuration(4, TimeUnit.SECONDS).build())
    }

    /** Foca na folha antes da foto e só então chama [depois]. Sem resposta do foco, segue em 1 segundo. */
    private fun focarNaFolha(q: Quadro?, depois: () -> Unit) {
        val c = camera; val s = superficie?.resolution
        if (c == null || s == null || q == null) return depois()
        // Centro da folha no vídeo como aparece na tela, levado para a superfície, que vem deitada do sensor
        val x = q.cantos.map { it.x }.average().toFloat(); val y = q.cantos.map { it.y }.average().toFloat()
        val (sx, sy) = when (c.cameraInfo.getSensorRotationDegrees(giro)) { 90 -> y to 1 - x; 270 -> 1 - y to x; 180 -> 1 - x to 1 - y; else -> x to y }
        val alvo = SurfaceOrientedMeteringPointFactory(1f, 1f).createPoint(sx, sy, 0.3f)
        var foi = false
        val seguir = { if (!foi) { foi = true; depois() } }
        // Só o foco: medir a luz pela folha branca deixaria a foto escura
        val r = c.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(alvo, FocusMeteringAction.FLAG_AF).setAutoCancelDuration(3, TimeUnit.SECONDS).build())
        r.addListener({ seguir() }, principal)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ seguir() }, 1000)
    }

    fun usarFlash(f: Flash) {
        flash = f
        captura?.flashMode = if (f == Flash.AUTO) ImageCapture.FLASH_MODE_AUTO else ImageCapture.FLASH_MODE_OFF
        if (temFlash) camera?.cameraControl?.enableTorch(f == Flash.LUZ)
    }

    /** Tira a foto em [destino]. [pronto] recebe o contorno que estava na tela, ou [falhou] é chamado. */
    fun fotografar(destino: File, naFoto: () -> Unit, pronto: (Quadro?) -> Unit, falhou: () -> Unit) {
        val foto = captura ?: return
        if (tirando) return
        tirando = true
        focarNaFolha(quadro) {
            val q = quadro; val ass = assinatura
            // O disparo é usado no fio da análise; com ela parada dá para mexer nele daqui
            ocupada = true
            foto.takePicture(ImageCapture.OutputFileOptions.Builder(destino).build(), principal, object : ImageCapture.OnImageSavedCallback {
                override fun onCaptureStarted() = naFoto()
                override fun onImageSaved(r: ImageCapture.OutputFileResults) { disparo.fotografou(ass); fim(); pronto(q) }
                override fun onError(e: ImageCaptureException) { disparo.rearmar(); fim(); destino.delete(); falhou() }
                private fun fim() { ocupada = false; tirando = false }
            })
        }
    }
}

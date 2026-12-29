// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Yago Roberto Reis Costa
package com.docs.yrrc.scan

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.docs.yrrc.doc.Conversor
import com.docs.yrrc.doc.Ferramentas
import com.docs.yrrc.doc.Mu
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Uma página digitalizada. A foto original fica guardada inteira em [foto]; recorte, giro e filtro são
 * só anotações, então dá para mudar de ideia sem perder qualidade.
 */
data class Pagina(
    val id: Long, val foto: String, val w: Int, val h: Int,
    val quadro: Quadro, val achado: Quadro?, val giro: Int = 0, val ajuste: Ajuste = Ajuste(),
)

enum class Saida { PDF, JPEG }

/** Digitalização em andamento. Fica em disco, para não se perder se o app fechar no meio. */
class EstadoScanner(private val app: Application, private val escopo: CoroutineScope) {
    val paginas = mutableStateListOf<Pagina>()
    var carregado by mutableStateOf(false); private set
    /** Havia páginas de outra vez: a câmera pergunta se é para continuar. */
    var deAntes by mutableStateOf(false)
    /** Fotos ainda sendo recortadas. */
    var tratando by mutableIntStateOf(0); private set
    /** Filtro das próximas fotos: o último que a pessoa aplicou a todas. */
    var padrao by mutableStateOf(Ajuste()); private set

    /** Lembra a última folha fotografada mesmo saindo e voltando à câmera, para não repetir a que ficou na mesa. */
    val disparo = Disparo()

    private val pasta = File(app.filesDir, "scanner")
    private val lista = File(pasta, "paginas.json")
    private val fila = Mutex()
    private val disco = Mutex()
    private val recortes = object : LruCache<String, Bitmap>(48 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount / 1024 }
    private val prontas = object : LruCache<String, Bitmap>(64 * 1024) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount / 1024 }

    init {
        escopo.launch {
            val l = withContext(Dispatchers.IO) { runCatching { ler() }.getOrDefault(emptyList()) }
            paginas.addAll(0, l); deAntes = l.isNotEmpty(); carregado = true
            // Sobras de fotos apagadas ou que não chegaram a virar página
            val usadas = l.map { it.foto }.toSet()
            withContext(Dispatchers.IO) { pasta.listFiles()?.filter { it.extension == "jpg" && it.name !in usadas && System.currentTimeMillis() - it.lastModified() > 60_000 }?.forEach { it.delete() } }
        }
    }

    // ---------------- Páginas ----------------

    fun novaFoto(): File { pasta.mkdirs(); return File(pasta, "${System.currentTimeMillis()}_${System.nanoTime() % 100000}.jpg") }

    /** Recorta a foto e põe no fim, ou no lugar da página [refazer]. [aoVivo] é o contorno que estava na câmera. */
    fun adicionar(foto: File, aoVivo: Quadro?, refazer: Long? = null, falhou: () -> Unit = {}) {
        tratando++
        escopo.launch {
            try {
                fila.withLock {
                    val p = withContext(Dispatchers.Default) { runCatching { preparar(foto, aoVivo) }.getOrNull() }
                    if (p == null) { foto.delete(); falhou(); return@withLock }
                    val i = paginas.indexOfFirst { it.id == refazer }
                    if (i >= 0) {
                        val velha = paginas[i]
                        paginas[i] = p.copy(id = velha.id, ajuste = velha.ajuste)
                        withContext(Dispatchers.IO) { File(pasta, velha.foto).delete() }
                    } else paginas += p
                    gravar()
                }
            } finally { tratando-- }
        }
    }

    fun importar(uris: List<Uri>, refazer: Long? = null, falhou: () -> Unit = {}) {
        uris.forEachIndexed { i, u ->
            tratando++
            escopo.launch {
                val f = novaFoto()
                val ok = withContext(Dispatchers.IO) { runCatching { app.contentResolver.openInputStream(u)!!.use { e -> f.outputStream().use { e.copyTo(it) } } }.isSuccess }
                if (ok) adicionar(f, null, refazer.takeIf { i == 0 }, falhou) else { f.delete(); falhou() }
                tratando--
            }
        }
    }

    private fun preparar(f: File, aoVivo: Quadro?): Pagina {
        val (b, w, h) = decodificar(f, 640)
        val a = Folha.achar(imagem(b))
        // A foto tem mais detalhe que o vídeo, mas se nela a folha ficou duvidosa vale o que a câmera mostrava
        val q = when {
            a != null && (a.nota >= 0.7f || aoVivo == null) -> a.quadro
            aoVivo != null -> aoVivo
            else -> null
        }
        return Pagina(System.nanoTime(), f.name, w, h, q ?: Quadro.INTEIRO, q, ajuste = padrao)
    }

    fun mudar(id: Long, f: (Pagina) -> Pagina) {
        val i = paginas.indexOfFirst { it.id == id }
        if (i >= 0) { paginas[i] = f(paginas[i]); gravar() }
    }

    fun ajustarTodas(a: Ajuste) {
        padrao = a
        for (i in paginas.indices) paginas[i] = paginas[i].copy(ajuste = a)
        gravar()
    }

    fun mover(de: Int, para: Int) { if (de in paginas.indices && para in paginas.indices && de != para) paginas.add(para, paginas.removeAt(de)) }

    /** Tira a página da lista. A foto só sai do disco depois, para dar tempo de desfazer. */
    fun apagar(id: Long): () -> Unit {
        val i = paginas.indexOfFirst { it.id == id }
        if (i < 0) return {}
        val p = paginas.removeAt(i); gravar(); disparo.rearmar()
        return { if (File(pasta, p.foto).exists()) { paginas.add(min(i, paginas.size), p); gravar() } }
    }

    fun limpar() {
        disparo.rearmar(); paginas.clear(); deAntes = false; padrao = Ajuste(); recortes.evictAll(); prontas.evictAll()
        escopo.launch(Dispatchers.IO) { disco.withLock { pasta.listFiles()?.forEach { it.delete() } } }
    }

    // ---------------- Disco ----------------

    private var gravacao: Job? = null

    fun gravar() {
        val copia = paginas.toList(); val pad = padrao
        val antes = gravacao
        gravacao = escopo.launch(Dispatchers.IO) {
            antes?.join()
            disco.withLock {
                pasta.mkdirs()
                val o = JSONObject().put("padrao", json(pad)).put("paginas", JSONArray(copia.map { p ->
                    JSONObject().put("id", p.id).put("foto", p.foto).put("w", p.w).put("h", p.h).put("giro", p.giro)
                        .put("quadro", json(p.quadro)).put("ajuste", json(p.ajuste)).apply { p.achado?.let { put("achado", json(it)) } }
                }))
                // Grava ao lado e troca, para nunca ficar um arquivo pela metade
                val t = File(pasta, "paginas.tmp"); t.writeText(o.toString()); t.renameTo(lista)
            }
        }
    }

    private fun ler(): List<Pagina> {
        if (!lista.exists()) return emptyList()
        val o = JSONObject(lista.readText())
        padrao = ajuste(o.getJSONObject("padrao"))
        val a = o.getJSONArray("paginas")
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { File(pasta, it.getString("foto")).exists() }.map {
            Pagina(it.getLong("id"), it.getString("foto"), it.getInt("w"), it.getInt("h"), quadro(it.getJSONArray("quadro")),
                it.optJSONArray("achado")?.let(::quadro), it.getInt("giro"), ajuste(it.getJSONObject("ajuste")))
        }
    }

    private fun json(q: Quadro) = JSONArray(q.cantos.flatMap { listOf(it.x.toDouble(), it.y.toDouble()) })
    private fun quadro(a: JSONArray) = (0..3).map { Pt(a.getDouble(it * 2).toFloat(), a.getDouble(it * 2 + 1).toFloat()) }.let { Quadro(it[0], it[1], it[2], it[3]) }
    private fun json(a: Ajuste) = JSONObject().put("filtro", a.filtro.name).put("brilho", a.brilho.toDouble()).put("contraste", a.contraste.toDouble())
    private fun ajuste(o: JSONObject) = Ajuste(Filtro.valueOf(o.getString("filtro")), o.getDouble("brilho").toFloat(), o.getDouble("contraste").toFloat())

    // ---------------- Imagem ----------------

    /** Lê a foto já em pé, com o lado maior perto de [lado]. Devolve também o tamanho original. */
    private fun decodificar(f: File, lado: Int): Triple<Bitmap, Int, Int> {
        var w = 0; var h = 0
        val b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { d, i, _ ->
            w = i.size.width; h = i.size.height
            val k = min(1f, lado.toFloat() / max(w, h))
            if (k < 1f) d.setTargetSize(max(1, (w * k).roundToInt()), max(1, (h * k).roundToInt()))
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return Triple(b, w, h)
    }

    private fun imagem(b: Bitmap) = Imagem(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) })

    /** A foto inteira, sem recorte, para a tela de ajustar os cantos. */
    suspend fun original(p: Pagina, lado: Int): Bitmap? = withContext(Dispatchers.Default) { runCatching { decodificar(File(pasta, p.foto), lado).first }.getOrNull() }

    /** A folha recortada, reta e girada, sem filtro, com o lado maior de no máximo [lado]. */
    private fun recortar(p: Pagina, lado: Int): Bitmap {
        val q = p.quadro
        fun d(a: Pt, b: Pt) = hypot((a.x - b.x) * p.w, (a.y - b.y) * p.h)
        val lw = max(d(q.a, q.b), d(q.d, q.c)); val lh = max(d(q.b, q.c), d(q.a, q.d))
        // Mesma quantidade de pontos da foto, na proporção de verdade da folha
        val prop = Folha.proporcao(q, p.w, p.h)
        var h = sqrt(lw * lh / prop); var w = h * prop
        val k = min(1f, lado / max(w, h)); w *= k; h *= k
        val iw = max(1, w.roundToInt()); val ih = max(1, h.roundToInt())
        val (src, _, _) = decodificar(File(pasta, p.foto), if (k < 1f) (max(p.w, p.h) * k).roundToInt().coerceAtLeast(64) else 6000)
        val deitar = p.giro % 2 == 1
        val saida = Bitmap.createBitmap(if (deitar) ih else iw, if (deitar) iw else ih, Bitmap.Config.ARGB_8888)
        val de = q.cantos.flatMap { listOf(it.x * src.width, it.y * src.height) }.toFloatArray()
        val sw = saida.width.toFloat(); val sh = saida.height.toFloat()
        val cantos = listOf(0f to 0f, sw to 0f, sw to sh, 0f to sh)
        // Girar é só mudar em que canto da página nova cada canto da folha cai
        val para = (0..3).flatMap { cantos[(it + p.giro) % 4].toList() }.toFloatArray()
        val m = Matrix().apply { setPolyToPoly(de, 0, para, 0, 4) }
        Canvas(saida).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(src, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG or Paint.ANTI_ALIAS_FLAG)) }
        src.recycle()
        return saida
    }

    private fun filtrar(b: Bitmap, a: Ajuste): Bitmap {
        val m = imagem(b)
        Filtros.aplicar(m.px, m.w, m.h, a)
        return Bitmap.createBitmap(m.w, m.h, Bitmap.Config.ARGB_8888).also { it.setPixels(m.px, 0, m.w, 0, 0, m.w, m.h) }
    }

    /** Página pronta para mostrar. O recorte fica guardado, então mexer no filtro é rápido. */
    suspend fun desenhar(p: Pagina, lado: Int): Bitmap? = withContext(Dispatchers.Default) {
        val corte = "${p.foto} ${p.quadro} ${p.giro} $lado"; val chave = "$corte ${p.ajuste}"
        prontas.get(chave) ?: runCatching {
            val b = recortes.get(corte) ?: recortar(p, lado).also { recortes.put(corte, it) }
            coroutineContext.ensureActive()
            (if (p.ajuste == Ajuste(Filtro.ORIGINAL)) b else filtrar(b, p.ajuste)).also { prontas.put(chave, it) }
        }.onFailure { coroutineContext.ensureActive() }.getOrNull()
    }

    // ---------------- Saída ----------------

    /** Gera o PDF, ou um JPEG por página, em resolução cheia. */
    suspend fun gerar(saida: Saida, nome: String, pesquisavel: Boolean, a4: Boolean, andar: (String) -> Unit): List<File> {
        val raiz = File(app.cacheDir, "compartilhar/scanner")
        val dir = File(raiz, "${System.nanoTime()}")
        val temp = File(app.cacheDir, "ferramentas/scan_${System.nanoTime()}")
        val l = paginas.toList()
        try {
            val imgs = withContext(Dispatchers.Default) {
                raiz.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.deleteRecursively() }
                dir.mkdirs(); temp.mkdirs()
                l.mapIndexed { i, p ->
                    ensureActive()
                    withContext(Dispatchers.Main) { andar(if (l.size == 1) "Preparando a página" else "Preparando a página ${i + 1} de ${l.size}") }
                    // No PDF, 300 pontos por polegada numa folha A4 já é qualidade de impressão
                    val cru = recortar(p, if (saida == Saida.PDF) 3508 else 6000)
                    val b = if (p.ajuste == Ajuste(Filtro.ORIGINAL)) cru else filtrar(cru, p.ajuste).also { cru.recycle() }
                    val pb = saida == Saida.PDF && p.ajuste.filtro == Filtro.PRETO
                    val sufixo = if (l.size == 1) "" else " " + "${i + 1}".padStart(l.size.toString().length, '0')
                    val f = if (saida == Saida.PDF) File(temp, "$i.${if (pb) "png" else "jpg"}") else File(dir, "$nome$sufixo.jpg")
                    f.outputStream().use { b.compress(if (pb) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (saida == Saida.PDF) 88 else 94, it) }
                    b.recycle(); f
                }
            }
            if (saida == Saida.JPEG) return imgs
            val pdf = File(dir, "$nome.pdf")
            andar("Montando o PDF")
            Mu.run { Ferramentas.imagensParaPdf(imgs, pdf, a4, 0f) }
            if (pesquisavel) {
                val com = File(temp, "texto.pdf")
                val r = Conversor(app).pdfComTexto(pdf, com) { i, n -> escopo.launch { andar(if (n == 1) "Reconhecendo o texto" else "Reconhecendo o texto, página $i de $n") } }
                if (r.lidas.isNotEmpty()) withContext(Dispatchers.IO) { com.copyTo(pdf, overwrite = true) }
            }
            return listOf(pdf)
        } finally { temp.deleteRecursively() }
    }
}

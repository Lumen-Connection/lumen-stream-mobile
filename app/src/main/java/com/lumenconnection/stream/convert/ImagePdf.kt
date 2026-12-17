package com.lumenconnection.stream.convert

import java.io.OutputStream

/**
 * Um PDF em que cada página é um JPEG. O `PdfDocument` do Android guardaria os
 * pixels sem perda, e vinte fotos dariam centenas de megabytes.
 */
internal class ImagePdf(private val out: OutputStream) {

    private var written = 0L
    private val offsets = sortedMapOf<Int, Long>()
    private var pages = 0

    init {
        // O comentário com bytes altos diz aos programas que o arquivo é binário.
        text("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
    }

    /** Página na proporção da imagem, com o lado maior de um A4. */
    fun page(jpeg: ByteArray, width: Int, height: Int) {
        val scale = A4_POINTS / maxOf(width, height)
        val w = (width * scale).toInt().coerceAtLeast(1)
        val h = (height * scale).toInt().coerceAtLeast(1)
        // 1 e 2 são o catálogo e a lista de páginas, gravados no fim.
        val id = FIRST + pages++ * 3
        obj(id, "<</Type/Page/Parent 2 0 R/MediaBox[0 0 $w $h]/Contents ${id + 1} 0 R/Resources<</XObject<</I ${id + 2} 0 R>>>>>>")
        val draw = "q $w 0 0 $h 0 0 cm /I Do Q"
        obj(id + 1, "<</Length ${draw.length}>>\nstream\n$draw\nendstream")
        start(id + 2)
        text(
            "<</Type/XObject/Subtype/Image/Width $width/Height $height/ColorSpace/DeviceRGB" +
                "/BitsPerComponent 8/Filter/DCTDecode/Length ${jpeg.size}>>\nstream\n"
        )
        bytes(jpeg)
        text("\nendstream\nendobj\n")
    }

    fun finish() {
        obj(1, "<</Type/Catalog/Pages 2 0 R>>")
        val kids = (0 until pages).joinToString(" ") { "${FIRST + it * 3} 0 R" }
        obj(2, "<</Type/Pages/Count $pages/Kids[$kids]>>")
        val table = written
        val size = offsets.size + 1
        text("xref\n0 $size\n0000000000 65535 f \n")
        offsets.values.forEach { text(it.toString().padStart(10, '0') + " 00000 n \n") }
        text("trailer\n<</Size $size/Root 1 0 R>>\nstartxref\n$table\n%%EOF\n")
        out.flush()
    }

    private fun start(id: Int) {
        offsets[id] = written
        text("$id 0 obj\n")
    }

    private fun obj(id: Int, body: String) {
        start(id)
        text("$body\nendobj\n")
    }

    private fun text(s: String) = bytes(s.toByteArray(Charsets.ISO_8859_1))

    private fun bytes(b: ByteArray) {
        out.write(b)
        written += b.size
    }

    private companion object {
        const val A4_POINTS = 842f
        const val FIRST = 3
    }
}

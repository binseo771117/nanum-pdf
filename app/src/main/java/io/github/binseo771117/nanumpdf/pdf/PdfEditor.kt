// 열린 PDF 한 개에 대한 렌더링·검색·페이지 편집(회전/삭제/이동/붙이기/추출)·잉크 주석·비밀번호·압축·새 파일 저장을 제공하는 MuPDF 래퍼
package io.github.binseo771117.nanumpdf.pdf

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import android.util.SizeF
import com.artifex.mupdf.fitz.Document
import com.artifex.mupdf.fitz.PDFAnnotation
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFPage
import com.artifex.mupdf.fitz.Matrix
import com.artifex.mupdf.fitz.PDFObject
import com.artifex.mupdf.fitz.Point
import io.github.binseo771117.nanumpdf.ocr.OcrPage
import io.github.binseo771117.nanumpdf.pdf.OcrTextLayer.append
import io.github.binseo771117.nanumpdf.pdf.OcrTextLayer.indirect
import com.artifex.mupdf.fitz.android.AndroidDrawDevice
import kotlinx.coroutines.withContext
import java.io.File

class PdfEditor private constructor(
    private val doc: PDFDocument,
    /** 열 때 암호화돼 있던 문서인지. 열기 비밀번호 없이 권한만 걸린 문서도 포함한다. */
    val isEncrypted: Boolean,
    /** 열 때 쓴 비밀번호. 작업용 사본을 다시 열 때만 쓰고 메모리에만 둔다. */
    private val password: String?,
) {

    // close() 뒤에 큐에 남아 있던 렌더 요청이 해제된 네이티브 객체를 건드리지 않게 막는다
    private var closed = false

    /** 글자 층에 쓰는 무형 글꼴. 문서마다 한 번만 넣고 여러 쪽이 함께 쓴다(열린 문서를 저장하면 비운다). */
    private var layerFont: PDFObject? = null

    /**
     * 열린 문서를 저장한다. garbage 옵션이 있으면 열린 문서의 객체 번호가 다시 매겨져, 들고 있던 글꼴 참조가
     * 옛 번호를 가리키게 된다(저장 뒤 다른 쪽에 넣은 글자 층이 검색되지 않던 것을 테스트로 재현). 그래서 비운다.
     */
    private fun saveLive(target: File, options: String) {
        doc.save(target.absolutePath, options)
        layerFont = null
    }

    suspend fun pageCount(): Int = onMuPdf { doc.countPages() }

    suspend fun renderPage(index: Int, widthPx: Int): Bitmap = onMuPdf {
        val page = doc.loadPage(index)
        try {
            AndroidDrawDevice.drawPageFitWidth(page, widthPx)
        } finally {
            page.destroy()
        }
    }

    /** 페이지 크기(pt, 회전 반영 전 MediaBox 기준이 아니라 화면에 보이는 크기). */
    suspend fun pageSize(index: Int): SizeF = onMuPdf {
        val page = doc.loadPage(index)
        try {
            val b = page.bounds
            SizeF(b.x1 - b.x0, b.y1 - b.y0)
        } finally {
            page.destroy()
        }
    }

    /** 페이지에서 추출한 텍스트(보이지 않는 OCR 글자 층 포함). */
    suspend fun pageText(index: Int): String = onMuPdf {
        val page = doc.loadPage(index)
        try {
            page.toStructuredText().asText()
        } finally {
            page.destroy()
        }
    }

    /** [query]가 나타나는 위치들(pt, 페이지 왼쪽 위 기준 사각형). */
    suspend fun search(index: Int, query: String): List<RectF> = onMuPdf {
        val page = doc.loadPage(index)
        try {
            page.search(query).map { hit ->
                val quads = hit.toList()
                RectF(
                    quads.minOf { minOf(it.ul_x, it.ll_x) }, quads.minOf { minOf(it.ul_y, it.ur_y) },
                    quads.maxOf { maxOf(it.ur_x, it.lr_x) }, quads.maxOf { maxOf(it.ll_y, it.lr_y) },
                )
            }
        } finally {
            page.destroy()
        }
    }

    /**
     * [query]가 나타나는 곳마다 줄(쿼드)별 상자 목록. 줄을 넘는 결과는 상자가 여러 개다.
     * 좌표는 화면 렌더와 같은 공간(회전 반영)의 쪽 경계 기준 0..1이라 비트맵 크기만 곱하면 된다.
     */
    suspend fun searchBoxes(index: Int, query: String): List<List<RectF>> = onMuPdf {
        val page = doc.loadPage(index)
        try {
            val b = page.bounds
            val w = b.x1 - b.x0
            val h = b.y1 - b.y0
            page.search(query).map { hit ->
                hit.map { q ->
                    RectF(
                        (minOf(q.ul_x, q.ll_x, q.ur_x, q.lr_x) - b.x0) / w, (minOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y) - b.y0) / h,
                        (maxOf(q.ul_x, q.ll_x, q.ur_x, q.lr_x) - b.x0) / w, (maxOf(q.ul_y, q.ur_y, q.ll_y, q.lr_y) - b.y0) / h,
                    )
                }
            }
        } finally {
            page.destroy()
        }
    }

    /**
     * 잉크(펜) 주석 하나를 넣고 그 고유 이름(/NM)을 돌려준다(나중에 이 주석만 지울 때 쓴다). 객체 번호는
     * 저장(garbage=compact)할 때 다시 매겨져서 쓰지 않는다(쪽 삭제 뒤 저장하면 번호가 바뀌는 것을 테스트로 확인).
     * [strokes]는 렌더와 같은 공간(회전 반영)의 쪽 기준 0..1 좌표다. MuPDF가 쪽 회전을 거꾸로 적용해 PDF 좌표로 바꾼다.
     * [widthFraction]은 쪽 폭 대비 선 굵기라 화면 미리보기와 같은 비율로 저장된다.
     */
    suspend fun addInk(index: Int, strokes: List<List<PointF>>, color: Int, widthFraction: Float): String = onMuPdf {
        val page = doc.loadPage(index) as PDFPage
        try {
            val b = page.bounds
            val w = b.x1 - b.x0
            val h = b.y1 - b.y0
            val annot = page.createAnnotation(PDFAnnotation.TYPE_INK)
            annot.setColor(floatArrayOf(((color shr 16) and 0xFF) / 255f, ((color shr 8) and 0xFF) / 255f, (color and 0xFF) / 255f))
            annot.setBorderWidth(widthFraction * w)
            annot.setInkList(
                strokes.map { stroke ->
                    // 점 하나(톡 찍기)는 길이 0 선이라 보이지 않을 수 있어 같은 점을 두 번 넣는다
                    val pts = if (stroke.size == 1) stroke + stroke else stroke
                    pts.map { Point(b.x0 + it.x * w, b.y0 + it.y * h) }.toTypedArray()
                }.toTypedArray(),
            )
            annot.setFlags(PDFAnnotation.IS_PRINT)
            val id = "pdftoolkit-" + java.util.UUID.randomUUID()
            annot.getObject().put("NM", doc.newString(id))
            annot.update()
            page.update()
            id
        } finally {
            page.destroy()
        }
    }

    /** 쪽에 있는 주석들의 고유 이름(/NM). 이름이 없는 주석은 빈 문자열. */
    suspend fun annotationIds(index: Int): List<String> = onMuPdf {
        val page = doc.loadPage(index) as PDFPage
        try {
            page.annotations.orEmpty().map { it.nameOrEmpty() }
        } finally {
            page.destroy()
        }
    }

    /** 고유 이름이 [ids]에 든 주석만 쪽에서 지운다. 지운 개수를 돌려준다. */
    suspend fun removeAnnotations(index: Int, ids: Set<String>): Int = onMuPdf {
        val page = doc.loadPage(index) as PDFPage
        try {
            val targets = page.annotations.orEmpty().filter { val n = it.nameOrEmpty(); n.isNotEmpty() && n in ids }
            targets.forEach { page.deleteAnnotation(it) }
            if (targets.isNotEmpty()) page.update()
            targets.size
        } finally {
            page.destroy()
        }
    }

    /**
     * 되돌리기용 스냅샷. 열린 문서를 암호 옵션 없이 쓰므로 암호 문서는 암호화된 채로 저장되고, 열린 문서의
     * 암호화 상태도 바뀌지 않는다(저장 옵션의 암호 설정은 열린 문서에도 반영되기 때문).
     */
    suspend fun snapshotTo(target: File) = onMuPdf { saveLive(target, "compress") }

    /** [file]을 이 문서와 같은 비밀번호로 연 새 편집기(되돌리기에서 스냅샷을 열 때) */
    suspend fun reopen(file: File): PdfEditor = open(file, password)

    /** 추출할 글자가 하나도 없는 쪽(스캔 이미지만 있는 쪽 등) */
    suspend fun pagesWithoutText(): List<Int> = onMuPdf {
        (0 until doc.countPages()).filter { i ->
            val page = doc.loadPage(i)
            try {
                page.toStructuredText().asText().isBlank()
            } finally {
                page.destroy()
            }
        }
    }

    /**
     * 기존 쪽에 보이지 않는 글자 층을 덧붙인다. [ocr]는 이 쪽을 렌더한 그림(화면과 같은 회전 공간)에서 인식한 결과다.
     * 원래 내용은 q…Q로 감싸 남긴 그래픽 상태(스캔 PDF에 흔한 cm)가 글자 층에 번지지 않게 하고, 그림 좌표 →
     * 화면 쪽 좌표 → PDF 좌표(쪽 변환 행렬의 역)를 한 행렬로 묶어 회전·원점 이동을 함께 처리한다.
     */
    suspend fun addTextLayer(index: Int, ocr: OcrPage, glyphlessFont: ByteArray): Boolean = onMuPdf {
        // 인식한 글자가 없으면(빈 쪽, 사진만 있는 쪽) 쪽을 건드리지 않는다. 다시 돌릴 때마다 q/Q와 빈 스트림이 쌓이지 않게.
        if (ocr.lines.isEmpty()) return@onMuPdf false
        val page = doc.loadPage(index) as PDFPage
        try {
            val b = page.bounds
            val w = b.x1 - b.x0
            val h = b.y1 - b.y0
            // 글자 연산자는 y가 위로 커지고 원점이 쪽 왼쪽 아래인 공간(U)을 쓴다. U → 화면 쪽 → PDF.
            val toPdf = Matrix.Inverted(page.transform)
            val m = concat(Matrix(1f, 0f, 0f, -1f, b.x0, b.y1), toPdf)
            val font = layerFont ?: OcrTextLayer.addGlyphlessFont(doc, glyphlessFont).also { layerFont = it }
            val pageObj = page.getObject()
            val fontName = attachFont(pageObj, font)
            val layer = "Q\nq\n" +
                OcrTextLayer.fmt("%.6f %.6f %.6f %.6f %.4f %.4f cm\n", m.a, m.b, m.c, m.d, m.e, m.f) +
                OcrTextLayer.textOperators(ocr, w / ocr.widthPx, h, fontName) + "Q\n"
            val contents = doc.newArray()
            contents.append(doc.addStream("q\n", doc.newDictionary()))
            val old = pageObj.get("Contents")
            if (old.isArray) {
                for (i in 0 until old.size()) contents.append(old.get(i))
            } else if (!old.isNull) {
                contents.append(old)
            }
            contents.append(doc.addStream(layer, doc.newDictionary()))
            pageObj.put("Contents", contents)
            page.update()
            true
        } finally {
            page.destroy()
        }
    }

    /** a를 먼저, b를 나중에 적용하는 행렬(PDF 행벡터 규약) */
    private fun concat(a: Matrix, b: Matrix) = Matrix(
        a.a * b.a + a.b * b.c, a.a * b.b + a.b * b.d,
        a.c * b.a + a.d * b.c, a.c * b.b + a.d * b.d,
        a.e * b.a + a.f * b.c + b.e, a.e * b.b + a.f * b.d + b.f,
    )

    /**
     * 쪽 리소스의 /Font에 글꼴을 겹치지 않는 이름으로 넣고 그 이름을 돌려준다. 쪽에 /Resources가 없으면 부모에서
     * 상속받은 것을 같이 쓴다(새 빈 사전을 두면 상속받은 이미지가 가려져 쪽이 하얘진다). 상속 리소스가 직접 객체면
     * 간접 객체로 바꿔 부모와 쪽이 같은 사전을 가리키게 한다(내용은 그대로).
     */
    private fun attachFont(pageObj: PDFObject, font: PDFObject): String {
        var res = pageObj.get("Resources")
        if (res.isNull) {
            res = inheritResources(pageObj) ?: doc.newDictionary()
            pageObj.put("Resources", res)
        }
        var fonts = res.get("Font")
        if (fonts.isNull) {
            fonts = doc.newDictionary()
            res.put("Font", fonts)
        }
        var name = "TkOcr"
        var n = 0
        while (true) {
            val existing = fonts.get(name)
            if (existing.isNull) break
            if (existing.equals(font)) return name
            name = "TkOcr${++n}"
        }
        fonts.put(name, font)
        return name
    }

    private fun inheritResources(pageObj: PDFObject): PDFObject? {
        var parent = pageObj.get("Parent")
        while (!parent.isNull) {
            val res = parent.get("Resources")
            if (!res.isNull) {
                if (res.isIndirect) return res
                return doc.indirect(res).also { parent.put("Resources", it) }
            }
            parent = parent.get("Parent")
        }
        return null
    }

    private fun PDFAnnotation.nameOrEmpty(): String =
        getObject().get("NM").let { if (it.isString) it.asString() else "" }

    /** 페이지의 현재 회전값(0, 90, 180, 270). 상위 Pages 노드에서 상속된 값도 반영한다. */
    suspend fun rotation(index: Int): Int = onMuPdf { currentRotation(index) }

    suspend fun rotatePage(index: Int, degrees: Int) = onMuPdf {
        val next = ((currentRotation(index) + degrees) % 360 + 360) % 360
        doc.findPage(index).put("Rotate", next)
    }

    suspend fun deletePage(index: Int) = onMuPdf { doc.deletePage(index) }

    suspend fun movePage(from: Int, to: Int) = onMuPdf {
        val order = (0 until doc.countPages()).toMutableList()
        order.add(to, order.removeAt(from))
        doc.rearrangePages(order.toIntArray())
    }

    /** 다른 PDF의 모든 페이지를 현재 문서 끝에 붙인다. */
    suspend fun appendFrom(file: File) = onMuPdf {
        val source = openPdf(file)
        try {
            val map = doc.newPDFGraftMap()
            for (i in 0 until source.countPages()) map.graftPage(-1, source, i)
        } finally {
            source.destroy()
        }
    }

    /**
     * [pages]만 담은 새 PDF를 [target]에 쓴다. 페이지는 문서 순서대로 담기고 현재 문서는 바뀌지 않는다.
     * 원본의 암호화도 [security] 규칙대로 그대로 따라간다.
     */
    suspend fun extractPagesTo(pages: Collection<Int>, target: File, security: SaveSecurity = SaveSecurity.Keep) =
        onMuPdf {
            writeCopy(target, security, SAVE_OPTIONS, forceSnapshot = true) { it.rearrangePages(pages.sorted().toIntArray()) }
        }

    /** 편집 결과를 [target]에 새 파일로 쓴다. 원본 파일은 건드리지 않는다. */
    suspend fun saveTo(target: File, security: SaveSecurity = SaveSecurity.Keep) =
        onMuPdf { writeCopy(target, security, SAVE_OPTIONS) {} }

    /** 이미지를 줄이고 다시 압축한 사본을 [target]에 쓴다. 열린 문서는 바뀌지 않는다. */
    suspend fun saveCompressedTo(target: File, security: SaveSecurity): PdfCompressor.Result = onMuPdf {
        var result = PdfCompressor.Result(0, 0)
        writeCopy(target, security, COMPRESS_OPTIONS, forceSnapshot = true) { result = PdfCompressor.recompressImages(it) }
        result
    }

    /**
     * MuPDF는 저장할 때 준 암호 옵션을 열린 문서에도 반영한다. 그래서 열린 문서는 항상 원래 암호화
     * 그대로(옵션 없음)만 저장하고, 비밀번호 변경·추출·압축은 그렇게 만든 작업용 사본을 다시 열어 적용한다.
     * 이렇게 하면 몇 번을 저장해도 "유지"는 언제나 원본의 암호화를 뜻한다.
     */
    private fun writeCopy(
        target: File,
        security: SaveSecurity,
        options: String,
        forceSnapshot: Boolean = false,
        transform: (PDFDocument) -> Unit,
    ) {
        // "유지"로 그대로 저장할 때는 사본이 필요 없다
        if (security == SaveSecurity.Keep && !forceSnapshot) {
            saveLive(target, options)
            return
        }
        val snapshot = File(target.path + ".snapshot")
        try {
            saveLive(snapshot, SAVE_OPTIONS)
            val work = openPdf(snapshot, password)
            try {
                transform(work)
                work.save(target.absolutePath, security.toWriteOptions(options))
            } finally {
                work.destroy()
            }
        } finally {
            snapshot.delete()
        }
    }

    suspend fun close() = withContext(MuPdf.dispatcher) {
        if (!closed) {
            closed = true
            doc.destroy()
        }
    }

    private suspend fun <T> onMuPdf(block: () -> T): T = withContext(MuPdf.dispatcher) {
        check(!closed) { "이미 닫힌 문서입니다" }
        block()
    }

    private fun currentRotation(index: Int): Int {
        val obj = doc.findPage(index).getInheritable("Rotate")
        return if (obj.isInteger) obj.asInteger() else 0
    }

    companion object {
        // garbage=compact: 참조되지 않는 객체 제거, compress: 스트림 deflate 압축
        private const val SAVE_OPTIONS = "garbage=compact,compress"

        // deduplicate: 같은 객체 합치기, compress-fonts/images: 압축 안 된 폰트·이미지 스트림도 deflate
        private const val COMPRESS_OPTIONS = "garbage=deduplicate,compress,compress-fonts,compress-images"

        /** 암호가 걸린 문서는 [password]가 없으면 [PasswordRequiredException], 틀리면 [WrongPasswordException]. */
        suspend fun open(file: File, password: String? = null): PdfEditor = withContext(MuPdf.dispatcher) {
            val pdf = openPdf(file, password)
            PdfEditor(pdf, isEncrypted = !pdf.isUnencryptedPDF, password = password)
        }

        /** MuPDF 스레드에서만 호출한다. */
        private fun openPdf(file: File, password: String? = null): PDFDocument {
            val document = Document.openDocument(file.absolutePath)
            if (document.needsPassword()) {
                val ok = password != null && document.authenticatePassword(password)
                if (!ok) {
                    document.destroy()
                    throw if (password == null) PasswordRequiredException() else WrongPasswordException()
                }
            }
            val pdf = document.asPDF()
            if (pdf == null) {
                document.destroy()
                throw NotPdfException()
            }
            return pdf
        }
    }
}

// OCR 결과를 보이지 않는 글자(렌더링 모드 3)로 쓰는 공용 부품: 무형 CID 글꼴 만들기와 어절별 글자 연산자 만들기
package io.github.binseo771117.nanumpdf.pdf

import com.artifex.mupdf.fitz.Buffer
import com.artifex.mupdf.fitz.PDFDocument
import com.artifex.mupdf.fitz.PDFObject
import io.github.binseo771117.nanumpdf.ocr.OcrPage
import java.util.Locale

internal object OcrTextLayer {

    /**
     * `BT … ET` 글자 연산자. 좌표계는 y가 위로 커지는 pt 공간이고 원점은 쪽 왼쪽 아래다.
     * 이미지 px 좌표에 [ptPerPx]를 곱하고, 세로는 [pageH]에서 뺀다.
     */
    fun textOperators(ocr: OcrPage, ptPerPx: Float, pageH: Float, fontName: String): String {
        val content = StringBuilder("BT\n3 Tr\n")
        for (line in ocr.lines) {
            // 한 줄의 어절은 같은 글자 크기·기준선을 써야 텍스트 추출이 한 줄로 묶는다
            val size = (line.box.height() * ptPerPx).coerceAtLeast(1f)
            val baseline = pageH - line.box.bottom * ptPerPx
            for ((i, word) in line.words.withIndex()) {
                // 어절 사이에는 실제 공백 문자를 넣고 다음 어절 시작까지 늘인다. 공백이 없으면 뷰어마다 간격으로
                // 띄어쓰기를 추측해서 "수수료는50,000원입니다"처럼 붙어 나왔다(pdftotext).
                val next = line.words.getOrNull(i + 1)
                val text = if (next != null) word.text + " " else word.text
                val units = text.toCharArray()
                if (units.isEmpty()) continue
                val rightPx = if (next != null && next.box.left > word.box.left) next.box.left else word.box.right
                val width = (rightPx - word.box.left) * ptPerPx
                // 무형 글꼴의 글자 폭은 0.5em. 단어 폭에 맞게 가로로 늘인다.
                val scale = 100f * width / (units.size * 0.5f * size)
                if (!(scale > 0f && scale.isFinite())) continue
                val x = word.box.left * ptPerPx
                content.append(fmt("/%s %.3f Tf %.3f Tz 1 0 0 1 %.3f %.3f Tm <", fontName, size, scale, x, baseline))
                for (u in units) content.append(String.format(Locale.US, "%04X", u.code))
                content.append("> Tj\n")
            }
        }
        return content.append("ET\n").toString()
    }

    /**
     * [ttf]는 Tesseract의 무형 글꼴(pdf.ttf, 모든 글자가 같은 빈 글리프)이다. Tesseract PDF 렌더러와 같은
     * 구조로 CID 글꼴을 만든다: 글자 코드는 UTF-16 값 그대로 쓰고, ToUnicode가 그 값을 그대로 돌려준다.
     * 그래서 한글 글꼴을 넣지 않아도 한국어가 검색·복사된다.
     */
    fun addGlyphlessFont(doc: PDFDocument, ttf: ByteArray): PDFObject {
        val fontFile = doc.addStream(Buffer().apply { writeBytes(ttf) }, doc.newDictionary().apply { put("Length1", ttf.size) })
        val descriptor = doc.indirect(doc.newDictionary().apply {
            put("Type", doc.newName("FontDescriptor"))
            put("FontName", doc.newName("GlyphLessFont"))
            put("Flags", 5)
            put("FontBBox", doc.newArray().apply { push(0); push(0); push(500); push(1000) })
            put("ItalicAngle", 0)
            put("Ascent", 1000)
            put("Descent", 0)
            put("CapHeight", 1000)
            put("StemV", 80)
            put("FontFile2", fontFile)
        })
        // 모든 CID(UTF-16 값)를 무형 글꼴의 1번 글리프로 보낸다
        val gidMap = ByteArray(65536 * 2) { if (it % 2 == 1) 1 else 0 }
        val cidToGid = doc.addStream(Buffer().apply { writeBytes(gidMap) }, doc.newDictionary())
        val cidFont = doc.indirect(doc.newDictionary().apply {
            put("Type", doc.newName("Font"))
            put("Subtype", doc.newName("CIDFontType2"))
            put("BaseFont", doc.newName("GlyphLessFont"))
            put("CIDSystemInfo", doc.newDictionary().apply {
                put("Registry", doc.newString("Adobe"))
                put("Ordering", doc.newString("Identity"))
                put("Supplement", 0)
            })
            put("FontDescriptor", descriptor)
            put("CIDToGIDMap", cidToGid)
            put("DW", 500)
        })
        val toUnicode = doc.addStream(TO_UNICODE, doc.newDictionary())
        return doc.indirect(doc.newDictionary().apply {
            put("Type", doc.newName("Font"))
            put("Subtype", doc.newName("Type0"))
            put("BaseFont", doc.newName("GlyphLessFont"))
            put("Encoding", doc.newName("Identity-H"))
            put("DescendantFonts", doc.newArray().apply { append(cidFont) })
            put("ToUnicode", toUnicode)
        })
    }

    /** 2바이트 코드를 같은 값의 유니코드(UTF-16)로 그대로 돌려주는 CMap */
    private val TO_UNICODE = """
        /CIDInit /ProcSet findresource begin
        12 dict begin
        begincmap
        /CIDSystemInfo << /Registry (Adobe) /Ordering (UCS) /Supplement 0 >> def
        /CMapName /Adobe-Identity-UCS def
        /CMapType 2 def
        1 begincodespacerange
        <0000> <FFFF>
        endcodespacerange
        1 beginbfrange
        <0000> <FFFF> <0000>
        endbfrange
        endcmap
        CMapName currentdict /CMap defineresource pop
        end
        end
    """.trimIndent()

    /**
     * 사전을 간접 객체로 등록하고 그 참조를 돌려준다. MuPDF Java의 addObject는 넘긴 사전을 그대로 돌려줘
     * 참조가 아니라 사전이 인라인으로 박히고, 그 안에서 가리키던 객체가 깨졌다("unknown object").
     * 그래서 C API와 같은 순서(createObject → writeObject)로 만든다.
     */
    fun PDFDocument.indirect(value: PDFObject): PDFObject =
        createObject().also {
            it.writeObject(value)
            check(it.isIndirect) { "간접 객체를 만들지 못했습니다" }
        }

    /**
     * 배열 끝에 객체를 넣는다. MuPDF 1.28.5 Java의 `push(PDFObject)`는 배열이 참조를 따로 잡지 않고 Java 객체의
     * 참조를 빌려 써서, 그 Java 객체가 가비지 컬렉션되면 배열 항목이 깨진다(저장하면 `<unknown object>`나 엉뚱한
     * 참조가 된다, 테스트로 재현). `put(index, obj)`는 참조를 제대로 잡으므로 이것으로 덧붙인다.
     */
    fun PDFObject.append(value: PDFObject) = put(size(), value)

    fun fmt(pattern: String, vararg args: Any) = String.format(Locale.US, pattern, *args)
}

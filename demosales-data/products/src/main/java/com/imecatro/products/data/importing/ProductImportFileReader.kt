package com.imecatro.products.data.importing

import com.imecatro.demosales.domain.products.model.*
import jxl.NumberCell
import jxl.Workbook
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.ext.DefaultHandler2
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.math.BigDecimal
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory

/** Bounded, Android-compatible readers. XLSX uses SAX, without desktop-only XML APIs. */
class ProductImportFileReader {
    fun read(fileName: String, input: InputStream, mimeType: String? = null): ProductImportTable {
        try {
            val format = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT).ifBlank {
                when (mimeType) {
                    "text/csv" -> "csv"
                    "application/vnd.ms-excel" -> "xls"
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
                    else -> ""
                }
            }
            if (format !in setOf("csv", "xls", "xlsx")) fail(ProductImportError.UNSUPPORTED_FILE)
            val bytes = input.readLimited(MAX_FILE_BYTES)
            return when (format) {
                "csv" -> readCsv(fileName, bytes)
                "xlsx" -> readXlsx(fileName, bytes)
                else -> readXls(fileName, bytes)
            }
        } catch (error: ProductImportException) { throw error }
        catch (_: Exception) { fail(ProductImportError.INVALID_FILE) }
    }

    private fun readCsv(name: String, bytes: ByteArray): ProductImportTable {
        val text = when {
            bytes.take(2) == listOf(0xFF.toByte(), 0xFE.toByte()) -> String(bytes, Charsets.UTF_16LE).removePrefix("\uFEFF")
            bytes.take(2) == listOf(0xFE.toByte(), 0xFF.toByte()) -> String(bytes, Charsets.UTF_16BE).removePrefix("\uFEFF")
            else -> try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
            } catch (_: java.nio.charset.CharacterCodingException) { String(bytes, charset("windows-1252")) }
        }
        if (text.any { it.code < 32 && it !in "\t\r\n" }) fail(ProductImportError.INVALID_FILE)
        val directive = Regex("^sep=([,;\\t])\\r?\\n", RegexOption.IGNORE_CASE).find(text)
        val body = if (directive == null) text else text.substring(directive.value.length)
        var inQuotes = false
        val counts = mutableMapOf(',' to 0, ';' to 0, '\t' to 0)
        for (character in body) {
            if (character == '"') inQuotes = !inQuotes
            if (!inQuotes && character in "\r\n") break
            if (!inQuotes && character in counts) counts[character] = counts.getValue(character) + 1
        }
        val delimiter = directive?.groupValues?.get(1)?.single() ?: counts.maxBy { it.value }.key
        val rows = mutableListOf<ProductImportRow>()
        val cells = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var closedQuote = false
        var index = 0
        var rowNumber = if (directive == null) 1 else 2
        fun finishCell() {
            cells += cell.toString()
            if (cells.size > MAX_COLUMNS) fail(ProductImportError.FILE_TOO_LARGE)
            cell.setLength(0)
            closedQuote = false
        }
        fun finishRow() {
            finishCell()
            rows += ProductImportRow(rowNumber++, cells.toList())
            cells.clear()
            if (rows.size > MAX_ROWS + 1) fail(ProductImportError.FILE_TOO_LARGE)
        }
        while (index < body.length) {
            val character = body[index++]
            when {
                quoted && character == '"' -> {
                    if (body.getOrNull(index) == '"') { cell.append('"'); index++ }
                    else { quoted = false; closedQuote = true }
                }
                quoted -> cell.append(character)
                character == '"' -> {
                    if (cell.isNotEmpty() || closedQuote) fail(ProductImportError.INVALID_FILE)
                    quoted = true
                }
                character == delimiter -> finishCell()
                character == '\r' || character == '\n' -> {
                    if (character == '\r' && body.getOrNull(index) == '\n') index++
                    finishRow()
                }
                closedQuote && !character.isWhitespace() -> fail(ProductImportError.INVALID_FILE)
                !closedQuote -> cell.append(character)
            }
        }
        if (quoted) fail(ProductImportError.INVALID_FILE)
        if (cell.isNotEmpty() || cells.isNotEmpty() || closedQuote) finishRow()
        return table(name, rows)
    }

    private fun readXls(name: String, bytes: ByteArray): ProductImportTable {
        val signature = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A, 0xE1.toByte())
        if (!bytes.take(8).toByteArray().contentEquals(signature)) fail(ProductImportError.INVALID_FILE)
        val workbook = Workbook.getWorkbook(ByteArrayInputStream(bytes))
        try {
            if (workbook.numberOfSheets == 0) fail(ProductImportError.EMPTY_FILE)
            val sheet = workbook.getSheet(0)
            if (sheet.rows > MAX_ROWS + 1 || sheet.columns > MAX_COLUMNS) fail(ProductImportError.FILE_TOO_LARGE)
            val rows = (0 until sheet.rows).map { row ->
                ProductImportRow(row + 1, (0 until sheet.columns).map { column ->
                    val cell = sheet.getCell(column, row)
                    if (cell is NumberCell && !cell.contents.matches(Regex("0[0-9]+")))
                        BigDecimal.valueOf(cell.value).stripTrailingZeros().toPlainString()
                    else cell.contents
                })
            }
            return table(name, rows, sheet.name)
        } finally { workbook.close() }
    }

    private fun readXlsx(name: String, bytes: ByteArray): ProductImportTable {
        if (bytes.size < 4 || bytes[0] != 0x50.toByte() || bytes[1] != 0x4B.toByte()) fail(ProductImportError.INVALID_FILE)
        val parts = mutableMapOf<String, ByteArray>()
        var total = 0
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entries = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++entries > 2_000) fail(ProductImportError.FILE_TOO_LARGE)
                val contents = zip.readLimited(MAX_XML_BYTES - total)
                total += contents.size
                if (entry.name.startsWith("xl/") && entry.name.endsWith(".xml") || entry.name == "xl/_rels/workbook.xml.rels") {
                    parts[entry.name] = contents
                }
            }
        }
        var sheetId: String? = null
        var sheetName: String? = null
        parse(parts["xl/workbook.xml"] ?: fail(ProductImportError.INVALID_FILE), object : XmlHandler() {
            override fun startElement(uri: String?, local: String, qName: String?, attributes: Attributes) {
                if (local == "sheet" && sheetId == null) {
                    sheetId = (0 until attributes.length).firstOrNull { attributes.getLocalName(it) == "id" }?.let(attributes::getValue)
                    sheetName = attributes.getValue("name")
                }
            }
        })
        var sheetPath: String? = null
        parse(parts["xl/_rels/workbook.xml.rels"] ?: fail(ProductImportError.INVALID_FILE), object : XmlHandler() {
            override fun startElement(uri: String?, local: String, qName: String?, attributes: Attributes) {
                if (local == "Relationship" && attributes.getValue("Id") == sheetId) {
                    val target = attributes.getValue("Target") ?: fail(ProductImportError.INVALID_FILE)
                    sheetPath = URI("xl/").resolve(target).normalize().path.removePrefix("/")
                }
            }
        })
        val sharedStrings = mutableListOf<String>()
        parts["xl/sharedStrings.xml"]?.let { xml ->
            parse(xml, object : XmlHandler() {
                var item = StringBuilder()
                var text = false
                override fun startElement(uri: String?, local: String, qName: String?, attributes: Attributes) {
                    if (local == "si") item = StringBuilder()
                    if (local == "t") text = true
                }
                override fun characters(ch: CharArray, start: Int, length: Int) { if (text) item.append(ch, start, length) }
                override fun endElement(uri: String?, local: String, qName: String?) {
                    if (local == "t") text = false
                    if (local == "si") sharedStrings += item.toString()
                }
            })
        }
        // Preserve numeric codes formatted as 000000 without applying currency/date presentation.
        val formats = mutableMapOf<Int, Int>()
        val styles = mutableListOf<Int>()
        parts["xl/styles.xml"]?.let { xml ->
            parse(xml, object : XmlHandler() {
                var cellFormats = false
                override fun startElement(uri: String?, local: String, qName: String?, attributes: Attributes) {
                    if (local == "numFmt") {
                        val code = attributes.getValue("formatCode").orEmpty()
                        val id = attributes.getValue("numFmtId")?.toIntOrNull()
                        if (id != null && code.matches(Regex("0{2,100}"))) formats[id] = code.length
                    }
                    if (local == "cellXfs") cellFormats = true
                    if (local == "xf" && cellFormats) styles += attributes.getValue("numFmtId")?.toIntOrNull() ?: 0
                }
                override fun endElement(uri: String?, local: String, qName: String?) { if (local == "cellXfs") cellFormats = false }
            })
        }
        val rows = mutableListOf<ProductImportRow>()
        parse(parts[sheetPath] ?: fail(ProductImportError.INVALID_FILE), object : XmlHandler() {
            var rowNumber = 0
            var cells = mutableListOf<String>()
            var column = 0
            var type = ""
            var style = 0
            var value = StringBuilder()
            var capturing = false
            override fun startElement(uri: String?, local: String, qName: String?, attributes: Attributes) {
                when (local) {
                    "row" -> {
                        rowNumber = attributes.getValue("r")?.toIntOrNull() ?: (rowNumber + 1)
                        cells = mutableListOf()
                        if (rows.size >= MAX_ROWS + 1) fail(ProductImportError.FILE_TOO_LARGE)
                    }
                    "c" -> {
                        val address = attributes.getValue("r").orEmpty().takeWhile(Char::isLetter)
                        if (address.length > 3) fail(ProductImportError.FILE_TOO_LARGE)
                        column = if (address.isEmpty()) cells.size else address.fold(0) { acc, c -> acc * 26 + c.uppercaseChar().code - 'A'.code + 1 } - 1
                        if (column !in 0 until MAX_COLUMNS) fail(ProductImportError.FILE_TOO_LARGE)
                        type = attributes.getValue("t").orEmpty()
                        style = attributes.getValue("s")?.toIntOrNull() ?: 0
                        value = StringBuilder()
                    }
                    "v", "t" -> capturing = true
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) { if (capturing) value.append(ch, start, length) }
            override fun endElement(uri: String?, local: String, qName: String?) {
                when (local) {
                    "v", "t" -> capturing = false
                    "c" -> {
                        val raw = value.toString()
                        val contents = when (type) {
                            "s" -> sharedStrings.getOrNull(raw.toIntOrNull() ?: -1) ?: fail(ProductImportError.INVALID_FILE)
                            "e" -> fail(ProductImportError.INVALID_FILE)
                            "", "n" -> if (raw.isBlank()) "" else {
                                val number = raw.toBigDecimalOrNull()
                                if (number != null && (number.scale() !in -350..350 || number.precision() > 350)) fail(ProductImportError.INVALID_FILE)
                                val plain = number?.stripTrailingZeros()?.toPlainString() ?: raw
                                val width = styles.getOrNull(style)?.let(formats::get) ?: 0
                                if (plain.all(Char::isDigit)) plain.padStart(width, '0') else plain
                            }
                            else -> raw
                        }
                        while (cells.size <= column) cells += ""
                        cells[column] = contents
                    }
                    "row" -> rows += ProductImportRow(rowNumber, cells.toList())
                }
            }
        })
        return table(name, rows, sheetName)
    }

    private fun table(name: String, source: List<ProductImportRow>, sheet: String? = null): ProductImportTable {
        val rows = source.filter { it.cells.any(String::isNotBlank) }
        if (rows.size < 2) fail(ProductImportError.EMPTY_FILE)
        val width = rows.maxOf { row -> row.cells.indexOfLast(String::isNotBlank) + 1 }
        if (width > MAX_COLUMNS || rows.size - 1 > MAX_ROWS) fail(ProductImportError.FILE_TOO_LARGE)
        val headers = List(width) { rows.first().cells.getOrNull(it)?.trim().orEmpty().ifBlank { "[${it + 1}]" } }
        return ProductImportTable(name, headers, rows.drop(1).map { row -> row.copy(cells = List(width) { row.cells.getOrNull(it).orEmpty() }) }, sheet)
    }

    private fun parse(bytes: ByteArray, handler: XmlHandler) {
        val reader = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser().xmlReader
        reader.setFeature("http://xml.org/sax/features/external-general-entities", false)
        reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        reader.setProperty("http://xml.org/sax/properties/lexical-handler", handler)
        reader.entityResolver = handler
        reader.contentHandler = handler
        reader.errorHandler = handler
        reader.parse(InputSource(ByteArrayInputStream(bytes)))
    }

    private open class XmlHandler : DefaultHandler2() {
        override fun startDTD(name: String?, publicId: String?, systemId: String?) { throw SAXException("DTD is not supported") }
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource { throw SAXException("External entities are not supported") }
        override fun fatalError(exception: org.xml.sax.SAXParseException) { throw exception }
    }

    private fun InputStream.readLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = read(buffer)
            if (count < 0) break
            if (output.size().toLong() + count > limit) fail(ProductImportError.FILE_TOO_LARGE)
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun fail(error: ProductImportError): Nothing = throw ProductImportException(error)

    companion object {
        const val MAX_ROWS = 20_000
        const val MAX_COLUMNS = 100
        const val MAX_FILE_BYTES = 10 * 1024 * 1024
        private const val MAX_XML_BYTES = 40 * 1024 * 1024
    }
}

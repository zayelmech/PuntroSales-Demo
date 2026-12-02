package com.imecatro.products.data.importing

import com.imecatro.demosales.domain.products.model.ProductImportError
import com.imecatro.demosales.domain.products.model.ProductImportException
import jxl.Workbook
import jxl.write.Label
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ProductImportFileReaderTest {
    private val reader = ProductImportFileReader()

    @Test fun `CSV accepts BOM quotes escaped quotes and multiline cells`() {
        val csv = "\uFEFFId,Product,Price,Details\r\n1,\"Coffee, dark\",12.50,\"First\nSecond \"\"line\"\"\"\r\n"
        val table = reader.read("inventory.CSV", csv.byteInputStream())
        assertEquals(listOf("Id", "Product", "Price", "Details"), table.headers)
        assertEquals(listOf("1", "Coffee, dark", "12.50", "First\nSecond \"line\""), table.rows.single().cells)
        assertEquals(2, table.rows.single().number)
    }

    @Test fun `CSV accepts Excel separator directives UTF16 and decimal commas`() {
        val csv = "\uFEFFsep=;\r\nNombre;Precio\r\nCafé;12,50\r\n"
        val table = reader.read("products.csv", csv.toByteArray(Charsets.UTF_16LE).inputStream())
        assertEquals(listOf("Café", "12,50"), table.rows.single().cells)
        assertEquals(3, table.rows.single().number)
        val tab = reader.read("products.csv", "Nombre\tPrecio\nCafé\t10".toByteArray(charset("windows-1252")).inputStream())
        assertEquals(listOf("Café", "10"), tab.rows.single().cells)
    }

    @Test fun `blank rows are skipped and sparse columns stay aligned`() {
        val table = reader.read("p.csv", "\nName,,Price\n\nCoffee,,9\n\n".byteInputStream())
        assertEquals(listOf("Name", "[2]", "Price"), table.headers)
        assertEquals(listOf("Coffee", "", "9"), table.rows.single().cells)
        assertEquals(4, table.rows.single().number)
    }

    @Test fun `corrupt CSV empty files renamed binaries and unsupported extensions are rejected`() {
        for (csv in listOf("Name,Price\n\"Coffee,10", "Name\nCo\"ffee", "Name\n\"Coffee\"oops", "Name\n\u0000")) {
            expect(ProductImportError.INVALID_FILE) { reader.read("p.csv", csv.byteInputStream()) }
        }
        expect(ProductImportError.EMPTY_FILE) { reader.read("p.csv", "Name,Price\n".byteInputStream()) }
        expect(ProductImportError.UNSUPPORTED_FILE) { reader.read("p.pdf", byteArrayOf().inputStream()) }
        expect(ProductImportError.INVALID_FILE) { reader.read("p.xls", "Name\nCoffee".byteInputStream()) }
        expect(ProductImportError.INVALID_FILE) { reader.read("p.xlsx", "Name\nCoffee".byteInputStream()) }
    }

    @Test fun `oversized files and excessive rows are rejected`() {
        expect(ProductImportError.FILE_TOO_LARGE) {
            reader.read("p.csv", ByteArray(ProductImportFileReader.MAX_FILE_BYTES + 1) { 65 }.inputStream())
        }
        expect(ProductImportError.FILE_TOO_LARGE) {
            reader.read("p.csv", ("Name\n" + "Coffee\n".repeat(ProductImportFileReader.MAX_ROWS + 1)).byteInputStream())
        }
    }

    @Test fun `XLS reads real binary workbook and preserves integer IDs`() {
        val bytes = ByteArrayOutputStream()
        val workbook = Workbook.createWorkbook(bytes)
        val sheet = workbook.createSheet("Products", 0)
        sheet.addCell(Label(0, 0, "Id")); sheet.addCell(Label(1, 0, "Product")); sheet.addCell(Label(2, 0, "Price"))
        sheet.addCell(jxl.write.Number(0, 1, 123.0)); sheet.addCell(Label(1, 1, "Café")); sheet.addCell(jxl.write.Number(2, 1, 12.5))
        workbook.write(); workbook.close()
        val table = reader.read("p.xls", bytes.toByteArray().inputStream())
        assertEquals("Products", table.sheetName)
        assertEquals(listOf("123", "Café", "12.5"), table.rows.single().cells)
    }

    @Test fun `XLSX resolves first worksheet shared and inline rich strings sparse cells and cached formulas`() {
        val sheet = """<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="inlineStr"><is><t>Price</t></is></c><c r="C1" t="inlineStr"><is><t>Barcode</t></is></c></row>
            <row r="3"><c r="A3" t="s"><v>1</v></c><c r="B3"><f>10+2.5</f><v>1.25E1</v></c><c r="C3" s="1"><v>123</v></c></row>
            <row r="4"><c r="A4" t="inlineStr"><is><r><t>Tea</t></r><r><t> green</t></r></is></c><c r="C4" t="inlineStr"><is><t>0012</t></is></c></row>
            </sheetData></worksheet>""".trimIndent()
        val table = reader.read("p.xlsx", xlsx(sheet).inputStream())
        assertEquals("Inventory", table.sheetName)
        assertEquals(listOf("Name", "Price", "Barcode"), table.headers)
        assertEquals(listOf("Coffee dark", "12.5", "000123"), table.rows[0].cells)
        assertEquals(listOf("Tea green", "", "0012"), table.rows[1].cells)
        assertEquals(3, table.rows[0].number)
    }

    @Test fun `XLSX rejects DTD and invalid shared string references`() {
        expect(ProductImportError.INVALID_FILE) {
            reader.read("p.xlsx", xlsx("<!DOCTYPE worksheet [<!ENTITY x 'boom'>]><worksheet>&x;</worksheet>").inputStream())
        }
        expect(ProductImportError.INVALID_FILE) {
            reader.read("p.xlsx", xlsx("<worksheet><sheetData><row><c t='s'><v>99</v></c></row></sheetData></worksheet>").inputStream())
        }
    }

    private fun xlsx(sheet: String): ByteArray {
        val parts = mapOf(
            "xl/workbook.xml" to """<workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Inventory" sheetId="9" r:id="rId9"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId9" Target="worksheets/sheet9.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst><si><t>Name</t></si><si><r><t>Coffee</t></r><r><t> dark</t></r></si></sst>""",
            "xl/styles.xml" to """<styleSheet><numFmts><numFmt numFmtId="164" formatCode="000000"/></numFmts><cellXfs><xf numFmtId="0"/><xf numFmtId="164"/></cellXfs></styleSheet>""",
            "xl/worksheets/sheet9.xml" to sheet)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            parts.forEach { (path, contents) -> zip.putNextEntry(ZipEntry(path)); zip.write(contents.toByteArray()); zip.closeEntry() }
        }
        return output.toByteArray()
    }

    private fun expect(reason: ProductImportError, block: () -> Unit) {
        try { block(); fail("Expected $reason") }
        catch (error: ProductImportException) { assertEquals(reason, error.reason) }
    }
}

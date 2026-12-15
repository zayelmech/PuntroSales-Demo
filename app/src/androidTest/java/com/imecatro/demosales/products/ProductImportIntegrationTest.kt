package com.imecatro.demosales.products

import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.imecatro.demosales.datasource.AppRoomDatabase
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.usecases.ImportProductsUseCase
import com.imecatro.demosales.domain.products.usecases.SuggestProductImportMappingUseCase
import com.imecatro.products.data.importing.ProductImportFileReader
import com.imecatro.products.data.importing.ProductImportRepositoryImpl
import com.imecatro.products.data.model.ProductRoomEntity
import com.imecatro.products.data.repository.ProductsRepositoryImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ProductImportIntegrationTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var database: AppRoomDatabase
    private lateinit var repository: ProductImportRepositoryImpl
    private val coroutines = object : CoroutineProvider { override val io = Dispatchers.IO; override val main = Dispatchers.Main }

    private val onboarding = testOnboardingStore(coroutines)
    private lateinit var importProducts: ImportProductsUseCase

    @Before fun open() {
        database = Room.inMemoryDatabaseBuilder(context, AppRoomDatabase::class.java).build()
        val productsDao = database.productsRoomDao()
        val categoriesDao = database.categoriesRoomDao()
        repository = ProductImportRepositoryImpl(context.contentResolver, database, productsDao, categoriesDao)
        val products = ProductsRepositoryImpl(productsDao, categoriesDao)
        importProducts = ImportProductsUseCase(repository, products, onboarding, coroutines)
    }
    @After fun close() { database.close() }

    private suspend fun csv(text: String): ProductImportResult {
        val table = ProductImportFileReader().read("p.csv", text.byteInputStream())
        return importProducts.execute(
            ProductImportInput(table, SuggestProductImportMappingUseCase()(table.headers), "MXN")).getOrThrow()
    }

    @Test fun sameFileUpdatesWithoutDuplicatingProductsOrStockMovements() = runBlocking(Dispatchers.IO) {
        val text = "Id,Product,Price,Unit,Stock,Barcode,Currency,Details,Category\ninvalid,Coffee,10,pz,5,00123,MXN,Dark,Drinks\n9876543210,Tea,12,kg,3,,MXN,Green,Drinks"
        assertEquals(ProductImportResult(2, 0), csv(text))
        val dao = database.productsRoomDao()
        assertEquals(2, onboarding.progress.value.productCount)
        val identities = dao.getImportIdentities()
        val coffeeId = identities.single { it.name == "Coffee" }.id
        val originalHistory = dao.getProductStockHistory(coffeeId)
        assertEquals(ProductImportResult(0, 2), csv(text))
        assertEquals(2, dao.countProducts())
        assertEquals(originalHistory, dao.getProductStockHistory(coffeeId))
        assertEquals(5.0, dao.findImportProduct(coffeeId)!!.stock, 0.0)
        assertEquals(5.0, dao.getImportStockTotal(coffeeId), 0.0)
        assertEquals(9876543210L, dao.getImportIdentities().single { it.name == "Tea" }.id)

        assertEquals(ProductImportResult(0, 2), csv(text.replace("Coffee,10,pz,5", "Coffee renamed,14,pz,8")))
        assertEquals("Coffee renamed", dao.findImportProduct(coffeeId)!!.name)
        assertEquals(14.0, dao.findImportProduct(coffeeId)!!.price, 0.0)
        assertEquals(8.0, dao.getImportStockTotal(coffeeId), 0.0)
        assertEquals(2, dao.getProductStockHistory(coffeeId).size)
        assertNotNull(database.categoriesRoomDao().getCategoryByName("Drinks"))
    }

    @Test fun normalizedNameFallbackPreservesUnmappedFieldsAndImages() = runBlocking(Dispatchers.IO) {
        csv("Id,Product,Price,Unit,Stock\n42,Coffee Dark,15,kg,9")
        val dao = database.productsRoomDao()
        val original = dao.findImportProduct(42)!!
        dao.updateProduct(original.copy(imageUri = "content://photo/1", details = "Keep this"))
        assertEquals(ProductImportResult(0, 1), csv("Name\n coffee   DARK "))
        val updated = dao.findImportProduct(42)!!
        assertEquals(1, dao.countProducts())
        assertEquals(15.0, updated.price, 0.0)
        assertEquals(9.0, updated.stock, 0.0)
        assertEquals("kg", updated.unit)
        assertEquals("content://photo/1", updated.imageUri)
        assertEquals("Keep this", updated.details)
    }

    @Test fun ambiguityRollsBackEarlierRowsCategoriesAndInventory() = runBlocking(Dispatchers.IO) {
        val dao = database.productsRoomDao()
        dao.addProduct(ProductRoomEntity(10, "Same", 1.0, "MXN", "pz", 0.0, "", ""))
        dao.addProduct(ProductRoomEntity(11, "Same", 2.0, "MXN", "pz", 0.0, "", ""))
        try {
            csv("Id,Name,Price,Unit,Stock,Barcode,Currency,Details,Category\n100,New,20,pz,10,,MXN,,New category\n,Same,5,pz,9,,MXN,,")
            fail("Expected ambiguous identity")
        } catch (error: ProductImportException) { assertEquals(ProductImportError.AMBIGUOUS_PRODUCT, error.reason) }
        assertEquals(2, dao.countProducts())
        assertEquals(0, onboarding.progress.value.productCount)
        assertNull(dao.findImportProduct(100))
        assertNull(database.categoriesRoomDao().getCategoryByName("New category"))
        assertTrue(dao.getProductStockHistory(100).isEmpty())
        assertEquals(ProductImportResult(0, 1), csv("Id,Name,Price\n10,Same,30"))
        assertEquals(30.0, dao.findImportProduct(10)!!.price, 0.0)
    }

    @Test fun explicitIdsCannotCollideWithGeneratedIdsLaterInTheFile() = runBlocking(Dispatchers.IO) {
        assertEquals(ProductImportResult(2, 0), csv("Id,Name\ninvalid,Generated\n1,Explicit"))
        val dao = database.productsRoomDao()
        assertEquals("Explicit", dao.findImportProduct(1)!!.name)
        assertEquals(2, dao.countProducts())
        assertEquals(ProductImportResult(0, 2), csv("Id,Name\ninvalid,Generated\n1,Explicit"))
    }

    @Test fun maximumLongIdStillAllowsGeneratingOtherProductIds() = runBlocking(Dispatchers.IO) {
        val text = "Id,Name\n${Long.MAX_VALUE},Explicit\ninvalid,Generated"
        assertEquals(ProductImportResult(2, 0), csv(text))
        assertEquals(2, database.productsRoomDao().countProducts())
        assertEquals(ProductImportResult(0, 2), csv(text))
    }

    @Test fun xlsxReaderWorksWithAndroidSaxAndImportsSharedStrings() = runBlocking(Dispatchers.IO) {
        val parts = mapOf(
            "xl/workbook.xml" to """<workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Products" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="rId1" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/sharedStrings.xml" to """<sst><si><t>Product</t></si><si><t>Coffee</t></si></sst>""",
            "xl/worksheets/sheet1.xml" to """<worksheet><sheetData><row r="1"><c r="A1" t="s"><v>0</v></c></row><row r="2"><c r="A2" t="s"><v>1</v></c></row></sheetData></worksheet>""")
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            parts.forEach { (name, contents) -> zip.putNextEntry(ZipEntry(name)); zip.write(contents.toByteArray()); zip.closeEntry() }
        }
        val table = ProductImportFileReader().read("p.xlsx", output.toByteArray().inputStream())
        val result = importProducts.execute(
            ProductImportInput(table, mapOf(ProductImportField.NAME to 0), "MXN")).getOrThrow()
        assertEquals(ProductImportResult(1, 0), result)
        assertEquals("Coffee", database.productsRoomDao().getImportIdentities().single().name)
    }

    @Test fun selectedContentUriCanBeReadWithoutStoragePermissions() = runBlocking(Dispatchers.IO) {
        val file = File(context.cacheDir, "product-import-test.csv").apply { writeText("Name,Price\nCoffee,12") }
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val table = repository.readTable(uri.toString())
            assertEquals(file.name, table.fileName)
            assertEquals(listOf("Coffee", "12"), table.rows.single().cells)
        } finally { file.delete() }
    }
}

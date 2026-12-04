package com.imecatro.demosales.products

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.imecatro.demosales.datasource.AppRoomDatabase
import com.imecatro.demosales.domain.core.architecture.coroutine.CoroutineProvider
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.demosales.domain.products.model.ProductImportRow
import com.imecatro.demosales.domain.products.model.ProductImportTable
import com.imecatro.demosales.domain.products.usecases.*
import com.imecatro.demosales.ui.sales.list.model.SaleOnListUiModel
import com.imecatro.demosales.ui.sales.list.views.SalesListComposable
import com.imecatro.demosales.ui.theme.PuntroSalesDemoTheme
import com.imecatro.products.data.importing.ProductImportRepositoryImpl
import com.imecatro.products.ui.importing.screens.ProductImportScreenImpl
import com.imecatro.products.ui.importing.screens.ProductImportScreen
import com.imecatro.products.ui.importing.state.ProductImportUiState
import com.imecatro.products.ui.importing.mappers.ProductImportErrorMapper
import com.imecatro.products.ui.importing.viewmodel.ProductImportViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ProductImportUiTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val store = ViewModelStore()
    private var database: AppRoomDatabase? = null
    private var file: File? = null

    @After fun close() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }
        database?.close()
        file?.delete()
    }

    @Test fun salesImportPromptRequiresBothAnEmptyListAndAnEmptyCatalog() {
        val emptyCatalog = mutableStateOf(false)
        val sales = mutableStateOf(emptyList<SaleOnListUiModel>())
        var clicks = 0
        val label = context.getString(com.imecatro.demosales.ui.sales.R.string.import_products_from_file)
        compose.setContent {
            PuntroSalesDemoTheme {
                SalesListComposable(list = sales.value, hasNoProducts = emptyCatalog.value, onImportProducts = { clicks++ })
            }
        }
        compose.onNodeWithText(label).assertDoesNotExist()
        compose.runOnIdle { emptyCatalog.value = true }
        compose.onNodeWithText(label).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, clicks); sales.value = listOf(SaleOnListUiModel(1, "Client", "Today", 10.0, "pending", Color.Gray)) }
        compose.onNodeWithText(label).assertDoesNotExist()
    }

    @Test fun matchingScreenImportsShowsCompletionAndOpensProducts() {
        val db = Room.inMemoryDatabaseBuilder(context, AppRoomDatabase::class.java).build().also { database = it }
        val repository = ProductImportRepositoryImpl(context.contentResolver, db, db.productsRoomDao(), db.categoriesRoomDao())
        val coroutines = object : CoroutineProvider { override val io = Dispatchers.IO; override val main = Dispatchers.Main }
        val vm = ProductImportViewModel(ReadProductImportUseCase(repository, coroutines), SuggestProductImportMappingUseCase(),
            ImportProductsUseCase(repository, coroutines), SavedStateHandle(), coroutines,
            ProductImportErrorMapper { resource, args -> context.getString(resource, *args) })
        store.put("import", vm)
        val selected = File(context.cacheDir, "import-ui.csv").apply { writeText("Id,Product,Price,Unit,Stock\ninvalid,Coffee,12.5,pz,6") }.also { file = it }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", selected).toString()
        val showProducts = mutableStateOf(false)
        compose.setContent {
            PuntroSalesDemoTheme {
                if (showProducts.value) Text("Imported product list")
                else ProductImportScreenImpl(uri, vm, {}, { showProducts.value = true })
            }
        }
        val resources = context.resources
        compose.waitUntil(10_000) { vm.uiState.value.table != null }
        compose.onNodeWithText(resources.getString(com.imecatro.products.ui.R.string.import_action)).assertIsEnabled().performClick()
        compose.waitUntil(10_000) { vm.uiState.value.result != null }
        compose.onNodeWithText(resources.getString(com.imecatro.products.ui.R.string.import_done)).assertIsDisplayed()
        runBlocking(Dispatchers.IO) {
            assertEquals(1, db.productsRoomDao().countProducts())
            assertEquals("Coffee", db.productsRoomDao().getImportIdentities().single().name)
        }
        compose.onNodeWithText(resources.getString(com.imecatro.products.ui.R.string.import_view_products)).performClick()
        compose.onNodeWithText("Imported product list").assertIsDisplayed()
    }

    @Test fun retryReadsUnreadFilesAndRetriesSavingParsedProducts() {
        val state = mutableStateOf(ProductImportUiState(errorMessage = context.getString(com.imecatro.products.ui.R.string.import_read_error)))
        var reads = 0
        var imports = 0
        compose.setContent {
            PuntroSalesDemoTheme {
                ProductImportScreen(state.value, {}, { _, _ -> }, { imports++ }, { reads++ }, {})
            }
        }
        val retry = context.getString(com.imecatro.products.ui.R.string.import_retry)
        compose.onNodeWithText(retry).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, reads)
            assertEquals(0, imports)
            state.value = ProductImportUiState(isReadingFile = true)
        }
        compose.onNodeWithContentDescription(context.getString(com.imecatro.products.ui.R.string.import_loading)).assertIsDisplayed()
        compose.onNodeWithText(retry).assertDoesNotExist()

        compose.runOnIdle {
            state.value = ProductImportUiState(
                table = ProductImportTable("products.csv", listOf("Product"), listOf(ProductImportRow(2, listOf("Coffee")))),
                mapping = mapOf(ProductImportField.NAME to 0),
                errorMessage = context.getString(com.imecatro.products.ui.R.string.import_save_error)
            )
        }
        compose.onNodeWithText("products.csv").assertIsDisplayed()
        compose.onNodeWithText(context.getString(com.imecatro.products.ui.R.string.import_action)).assertDoesNotExist()
        compose.onNodeWithText(retry).assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, reads)
            assertEquals(1, imports)
        }
    }
}

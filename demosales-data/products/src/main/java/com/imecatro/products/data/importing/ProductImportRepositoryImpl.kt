package com.imecatro.products.data.importing

import android.content.ContentResolver
import android.provider.OpenableColumns
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.net.toUri
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.imecatro.demosales.domain.products.model.*
import com.imecatro.demosales.domain.products.repository.ProductImportRepository
import com.imecatro.products.data.datasource.CategoriesDao
import com.imecatro.products.data.datasource.ProductsDao
import com.imecatro.products.data.mappers.toData
import com.imecatro.products.data.model.CategoryRoomEntity
import com.imecatro.products.data.model.StockRoomEntity
import kotlinx.coroutines.ensureActive
import java.time.Instant
import kotlin.coroutines.coroutineContext

data class ProductImportIdentity(val id: Long, val name: String, val barcode: String?)

class ProductImportRepositoryImpl(
    private val contentResolver: ContentResolver,
    private val database: RoomDatabase,
    private val productsDao: ProductsDao,
    private val categoriesDao: CategoriesDao,
    private val reader: ProductImportFileReader = ProductImportFileReader()
) : ProductImportRepository {
    override suspend fun readTable(documentUri: String): ProductImportTable {
        try {
            val uri = documentUri.toUri()
            val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            } ?: ""
            return contentResolver.openInputStream(uri)?.use { reader.read(name, it, contentResolver.getType(uri)) }
                ?: throw ProductImportException(ProductImportError.INVALID_FILE)
        } catch (error: ProductImportException) { throw error }
        catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { throw ProductImportException(ProductImportError.INVALID_FILE) }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    override suspend fun importProducts(products: List<ProductDomainModel>, fields: Set<ProductImportField>): ProductImportResult =
        database.withTransaction {
            val identities = productsDao.getImportIdentities().associateBy { it.id }.toMutableMap()
            val barcodes = mutableMapOf<String, MutableSet<Long>>()
            val names = mutableMapOf<String, MutableSet<Long>>()
            fun index(identity: ProductImportIdentity) {
                identity.barcode?.trim()?.takeIf(String::isNotBlank)?.let { barcodes.getOrPut(it) { mutableSetOf() }.add(identity.id) }
                names.getOrPut(productImportNameKey(identity.name)) { mutableSetOf() }.add(identity.id)
            }
            identities.values.forEach(::index)
            fun unique(ids: Collection<Long>?): Long? {
                if (ids != null && ids.size > 1) throw ProductImportException(ProductImportError.AMBIGUOUS_PRODUCT)
                return ids?.singleOrNull()
            }
            val categories = mutableMapOf<String, Long>()
            val inserted = mutableSetOf<Long>()
            val updated = mutableSetOf<Long>()
            // Reserve all supplied IDs, including later rows. Wrap safely if Long.MAX_VALUE is used.
            val reservedIds = (identities.keys + products.mapNotNull { it.id }).toMutableSet()
            var nextId = (reservedIds.maxOrNull() ?: 0L).let { if (it == Long.MAX_VALUE) 1L else maxOf(1L, it + 1) }
            fun generateId(): Long {
                while (nextId in reservedIds) nextId = if (nextId == Long.MAX_VALUE) 1L else nextId + 1
                return nextId.also { reservedIds += it }
            }
            for (product in products) {
                coroutineContext.ensureActive()
                val barcode = product.barcode?.trim()?.takeIf(String::isNotBlank)
                val existingId = product.id?.takeIf(identities::containsKey)
                    ?: barcode?.let { unique(barcodes[it]) }
                    ?: run {
                        val sameName = names[productImportNameKey(product.name.orEmpty())]
                        // A new code can identify a product that had none, but cannot replace a different code by name.
                        val candidates = if (barcode == null) sameName else sameName?.filter { id ->
                            identities.getValue(id).barcode.isNullOrBlank()
                        }
                        unique(candidates)
                    }
                val existing = existingId?.let { productsDao.findImportProduct(it) }
                val categoryId = if (ProductImportField.CATEGORY !in fields && existing != null) existing.categoryId
                    else product.category?.name?.takeIf(String::isNotBlank)?.let { name ->
                        categories.getOrPut(name) {
                            categoriesDao.getCategoryByName(name)?.id ?: categoriesDao.insertCategory(CategoryRoomEntity(name = name))
                        }
                    }
                val incoming = product.toData()
                val entity = incoming.copy(
                    id = existing?.id ?: product.id ?: generateId(),
                    price = if (existing != null && ProductImportField.PRICE !in fields) existing.price else incoming.price,
                    currency = if (existing != null && ProductImportField.CURRENCY !in fields) existing.currency else incoming.currency,
                    unit = if (existing != null && ProductImportField.UNIT !in fields) existing.unit else incoming.unit,
                    stock = if (existing != null && ProductImportField.STOCK !in fields) existing.stock else incoming.stock,
                    details = if (existing != null && ProductImportField.DETAILS !in fields) existing.details else incoming.details,
                    barcode = if (existing != null && ProductImportField.BARCODE !in fields) existing.barcode else incoming.barcode,
                    imageUri = existing?.imageUri ?: incoming.imageUri,
                    categoryId = categoryId
                )
                val id = if (existing == null) {
                    productsDao.addProduct(entity).also(inserted::add)
                } else {
                    // UPDATE retains sale references and inventory history (REPLACE would delete them).
                    productsDao.updateProduct(entity)
                    updated += existing.id
                    existing.id
                }
                if (existing == null || ProductImportField.STOCK in fields) {
                    val delta = entity.stock - productsDao.getImportStockTotal(id)
                    if (delta != 0.0) {
                        val now = Instant.now()
                        productsDao.addStock(StockRoomEntity(productId = id, description = "Product import",
                            amount = delta, date = now.toString(), timeStamp = now.toEpochMilli().toString()))
                    }
                }
                identities[id]?.let { previous ->
                    previous.barcode?.trim()?.let { barcodes[it]?.remove(id) }
                    names[productImportNameKey(previous.name)]?.remove(id)
                }
                val identity = ProductImportIdentity(id, entity.name, entity.barcode)
                identities[id] = identity
                index(identity)
            }
            ProductImportResult(inserted.size, (updated - inserted).size)
        }
}

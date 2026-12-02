package com.imecatro.demosales.domain.products.model

import com.imecatro.demosales.domain.core.architecture.exception.DomainException
import java.util.Locale

enum class ProductImportField {
    ID, NAME, PRICE, UNIT, STOCK, BARCODE, CURRENCY, DETAILS, CATEGORY
}

data class ProductImportRow(val number: Int, val cells: List<String>)

data class ProductImportTable(
    val fileName: String,
    val headers: List<String>,
    val rows: List<ProductImportRow>,
    val sheetName: String? = null
)

data class ProductImportInput(
    val table: ProductImportTable,
    val mapping: Map<ProductImportField, Int>,
    val defaultCurrency: String
)

data class ProductImportResult(val inserted: Int, val updated: Int)

enum class ProductImportError {
    UNSUPPORTED_FILE, INVALID_FILE, EMPTY_FILE, FILE_TOO_LARGE,
    INVALID_MAPPING, MISSING_NAME, INVALID_NUMBER, AMBIGUOUS_PRODUCT
}

class ProductImportException(
    val reason: ProductImportError,
    val row: Int? = null,
    val field: ProductImportField? = null
) : DomainException(reason.name)

/** Shared identity rule: ignore case and all whitespace when matching names. */
fun productImportNameKey(name: String): String =
    name.filterNot(Char::isWhitespace).lowercase(Locale.ROOT)

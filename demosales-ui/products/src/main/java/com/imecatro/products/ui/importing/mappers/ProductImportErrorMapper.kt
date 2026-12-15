package com.imecatro.products.ui.importing.mappers

import androidx.annotation.StringRes
import com.imecatro.demosales.domain.products.model.ProductImportError
import com.imecatro.demosales.domain.products.model.ProductImportException
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.products.ui.R

/** Translate failures at the UI boundary; never expose technical exception messages to a view. */
class ProductImportErrorMapper(
    private val getString: (Int, Array<out Any>) -> String
) {
    fun toErrorMessage(error: Throwable, @StringRes fallback: Int): String {
        if (error !is ProductImportException) return string(fallback)
        return when (error.reason) {
            ProductImportError.UNSUPPORTED_FILE -> string(R.string.import_unsupported)
            ProductImportError.INVALID_FILE -> string(R.string.import_read_error)
            ProductImportError.EMPTY_FILE -> string(R.string.import_empty)
            ProductImportError.FILE_TOO_LARGE -> string(R.string.import_too_large)
            ProductImportError.INVALID_MAPPING -> string(R.string.import_mapping_error)
            ProductImportError.MISSING_NAME -> string(R.string.import_missing_name, error.row ?: 0)
            ProductImportError.INVALID_NUMBER -> string(
                R.string.import_invalid_number,
                error.row ?: 0,
                string(fieldLabel(error.field ?: ProductImportField.PRICE))
            )
            ProductImportError.AMBIGUOUS_PRODUCT -> string(R.string.import_ambiguous)
        }
    }

    private fun string(@StringRes id: Int, vararg args: Any): String = getString(id, args)

    @StringRes
    private fun fieldLabel(field: ProductImportField): Int = when (field) {
        ProductImportField.ID -> R.string.import_field_id
        ProductImportField.NAME -> R.string.import_field_name
        ProductImportField.PRICE -> R.string.import_field_price
        ProductImportField.UNIT -> R.string.import_field_unit
        ProductImportField.STOCK -> R.string.import_field_stock
        ProductImportField.BARCODE -> R.string.import_field_barcode
        ProductImportField.CURRENCY -> R.string.import_field_currency
        ProductImportField.DETAILS -> R.string.import_field_details
        ProductImportField.CATEGORY -> R.string.import_field_category
    }
}

package com.imecatro.products.ui.importing.mappers

import com.imecatro.demosales.domain.products.model.ProductImportError
import com.imecatro.demosales.domain.products.model.ProductImportException
import com.imecatro.demosales.domain.products.model.ProductImportField
import com.imecatro.products.ui.R
import org.junit.Assert.assertEquals
import org.junit.Test

class ProductImportErrorMapperTest {
    private val mapper = ProductImportErrorMapper { resource, args ->
        when (resource) {
            R.string.import_read_error -> "No se pudo leer el archivo."
            R.string.import_save_error -> "No se pudieron guardar los productos."
            R.string.import_field_stock -> "Existencias"
            R.string.import_invalid_number -> "Fila ${args[0]}: número inválido en ${args[1]}."
            else -> error("Unexpected string resource $resource")
        }
    }

    @Test fun `numeric errors retain the row and localized field label`() {
        val failure = ProductImportException(ProductImportError.INVALID_NUMBER, row = 7, field = ProductImportField.STOCK)
        assertEquals("Fila 7: número inválido en Existencias.", mapper.toErrorMessage(failure, R.string.import_save_error))
    }

    @Test fun `technical failures use the operation message without exposing exception details`() {
        val failure = IllegalStateException("SQLite exception in /private/database")
        assertEquals("No se pudo leer el archivo.", mapper.toErrorMessage(failure, R.string.import_read_error))
        assertEquals("No se pudieron guardar los productos.", mapper.toErrorMessage(failure, R.string.import_save_error))
    }
}

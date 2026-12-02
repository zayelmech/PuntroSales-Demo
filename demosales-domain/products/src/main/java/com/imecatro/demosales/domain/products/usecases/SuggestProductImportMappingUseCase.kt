package com.imecatro.demosales.domain.products.usecases

import com.imecatro.demosales.domain.products.model.ProductImportField
import java.text.Normalizer
import java.util.Locale

class SuggestProductImportMappingUseCase {
    operator fun invoke(headers: List<String>): Map<ProductImportField, Int> {
        val mapping = linkedMapOf<ProductImportField, Int>()
        headers.forEachIndexed { index, header ->
            val key = Normalizer.normalize(header, Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
                .lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
            aliases.entries.firstOrNull { (field, regex) -> field !in mapping && regex.matches(key) }
                ?.let { mapping[it.key] = index }
        }
        // Same initial column order as Puntro's inventory export; suggestions remain editable.
        ProductImportField.entries.forEachIndexed { index, field ->
            if (field !in mapping && index in headers.indices && index !in mapping.values) {
                mapping[field] = index
            }
        }
        return mapping
    }

    private val aliases = mapOf(
        ProductImportField.ID to Regex("id|productid|idproducto|identificador"),
        ProductImportField.NAME to Regex("name|nombre|nombredelproducto|nombreproducto|product|producto|articulo"),
        ProductImportField.PRICE to Regex("price|precio|precioventa|preciodeventa|saleprice"),
        ProductImportField.UNIT to Regex("unit|unidad|unidaddemedida|medida"),
        ProductImportField.STOCK to Regex("stock|existencias?|inventario|cantidad|quantity"),
        ProductImportField.BARCODE to Regex("barcode|codigodebarras|codigobarras|ean|upc|sku"),
        ProductImportField.CURRENCY to Regex("currency|moneda|divisa"),
        ProductImportField.DETAILS to Regex("details|detalle[s]?|description|descripcion"),
        ProductImportField.CATEGORY to Regex("category|categoria|rubro")
    )
}

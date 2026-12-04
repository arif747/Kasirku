package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.model.Product
import com.example.data.model.ProductVariant
import com.example.util.CategoryPresetStore
import com.example.util.formatRupiah
import java.util.UUID

private data class VariantDraft(
    val id: String = "var_${UUID.randomUUID().toString().take(8)}",
    val name: String = "",
    val priceText: String = "",
    val costPriceText: String = "",
    val sku: String = "",
)

private val VARIANT_PRESETS = listOf(
    "S / M / L / XL" to listOf("S", "M", "L", "XL"),
    "Panas / Dingin" to listOf("Panas", "Dingin"),
    "Regular / Large" to listOf("Regular", "Large"),
    "Original / Pedas" to listOf("Original", "Pedas"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProductEditorDialog(
    initialProduct: Product?,
    isSaving: Boolean,
    onSave: (Product) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var quickCategories by remember { mutableStateOf(CategoryPresetStore.load(context)) }
    var isEditingPresets by remember { mutableStateOf(false) }
    var showAddCategoryDialog by remember { mutableStateOf(false) }
    var renamingCategory by remember { mutableStateOf<String?>(null) }

    val isEditing = initialProduct != null && initialProduct.id.isNotBlank()
    var name by remember(initialProduct) { mutableStateOf(initialProduct?.name ?: "") }
    var category by remember(initialProduct) {
        mutableStateOf(
            initialProduct?.category ?: quickCategories.firstOrNull().orEmpty().ifBlank { "Minuman" }
        )
    }
    var priceText by remember(initialProduct) {
        mutableStateOf(if (initialProduct != null && initialProduct.price > 0L) initialProduct.price.toString() else "")
    }
    var costPriceText by remember(initialProduct) {
        mutableStateOf(
            if (initialProduct != null && initialProduct.costPrice > 0L) initialProduct.costPrice.toString() else ""
        )
    }
    var wholesalePriceText by remember(initialProduct) {
        mutableStateOf(
            if (initialProduct != null && initialProduct.wholesalePrice > 0L) {
                initialProduct.wholesalePrice.toString()
            } else ""
        )
    }
    var wholesaleMinQtyText by remember(initialProduct) {
        mutableStateOf(
            if (initialProduct != null && initialProduct.wholesaleMinQty > 0L) {
                initialProduct.wholesaleMinQty.toString()
            } else ""
        )
    }
    var wholesaleUnit by remember(initialProduct) { mutableStateOf(initialProduct?.wholesaleUnit ?: "") }
    var stockText by remember(initialProduct) {
        mutableStateOf(initialProduct?.stock?.toString() ?: "10")
    }
    var unit by remember(initialProduct) { mutableStateOf(initialProduct?.unit ?: "pcs") }
    var sku by remember(initialProduct) { mutableStateOf(initialProduct?.sku ?: "") }
    var trackStock by remember(initialProduct) { mutableStateOf(initialProduct?.trackStock ?: true) }
    var variantDrafts by remember(initialProduct) {
        mutableStateOf(
            initialProduct?.variants.orEmpty().map { v ->
                VariantDraft(
                    id = v.id.ifBlank { "var_${UUID.randomUUID().toString().take(8)}" },
                    name = v.name,
                    priceText = if (v.price > 0L) v.price.toString() else "",
                    costPriceText = if (v.costPrice > 0L) v.costPrice.toString() else "",
                    sku = v.sku,
                )
            }
        )
    }
    var validationError by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (isEditing) stringResource(R.string.products_edit) else stringResource(R.string.products_add),
                    style = MaterialTheme.typography.titleLarge,
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80); validationError = null },
                    label = { Text(stringResource(R.string.products_name_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_name_input"),
                )

                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it.take(40) },
                    label = { Text(stringResource(R.string.products_category_label)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_category_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.products_category_presets_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (isEditingPresets) {
                        TextButton(
                            onClick = {
                                quickCategories = CategoryPresetStore.reset(context)
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.testTag("reset_categories_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.products_category_reset),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    TextButton(
                        onClick = { isEditingPresets = !isEditingPresets },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.testTag("toggle_edit_categories_button"),
                    ) {
                        Icon(
                            imageVector = if (isEditingPresets) Icons.Filled.Check else Icons.Filled.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isEditingPresets) {
                                stringResource(R.string.products_category_done)
                            } else {
                                stringResource(R.string.products_category_edit)
                            },
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    quickCategories.forEach { cat ->
                        FilterChip(
                            selected = category.equals(cat, ignoreCase = true),
                            onClick = {
                                if (isEditingPresets) {
                                    renamingCategory = cat
                                } else {
                                    category = cat
                                }
                            },
                            leadingIcon = if (isEditingPresets) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Ubah $cat",
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            } else null,
                            trailingIcon = if (isEditingPresets && quickCategories.size > 1) {
                                {
                                    IconButton(
                                        onClick = {
                                            val updated = CategoryPresetStore.removeCategory(quickCategories, cat)
                                            quickCategories = CategoryPresetStore.save(context, updated)
                                            if (category.equals(cat, ignoreCase = true)) {
                                                category = quickCategories.firstOrNull().orEmpty()
                                            }
                                        },
                                        modifier = Modifier
                                            .size(20.dp)
                                            .testTag("delete_category_chip_$cat"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Hapus $cat",
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            } else null,
                            label = { Text(cat, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("category_chip_$cat"),
                        )
                    }

                    val trimmedTyped = category.trim()
                    if (!isEditingPresets &&
                        trimmedTyped.isNotEmpty() &&
                        quickCategories.none { it.equals(trimmedTyped, ignoreCase = true) }
                    ) {
                        AssistChip(
                            onClick = {
                                val updated = CategoryPresetStore.addCategory(quickCategories, trimmedTyped)
                                quickCategories = CategoryPresetStore.save(context, updated)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = "Simpan \"$trimmedTyped\"",
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.testTag("save_typed_category_chip"),
                        )
                    }

                    if (isEditingPresets) {
                        AssistChip(
                            onClick = { showAddCategoryDialog = true },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.products_category_add),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            modifier = Modifier.testTag("add_category_preset_chip"),
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it.filter(Char::isDigit).take(10); validationError = null },
                        label = { Text(stringResource(R.string.products_price_label)) },
                        prefix = { Text("Rp ") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_price_input"),
                    )
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it.take(20) },
                        label = { Text(stringResource(R.string.products_unit_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(0.75f)
                            .testTag("product_unit_input"),
                    )
                }

                val parsedRetailForPreview = priceText.toLongOrNull() ?: 0L
                val parsedCostForPreview = costPriceText.toLongOrNull() ?: 0L
                val unitMargin = parsedRetailForPreview - parsedCostForPreview
                val isNegativeMargin = parsedRetailForPreview > 0L && parsedCostForPreview > parsedRetailForPreview

                OutlinedTextField(
                    value = costPriceText,
                    onValueChange = { costPriceText = it.filter(Char::isDigit).take(10) },
                    label = { Text(stringResource(R.string.products_cost_price_label)) },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    isError = isNegativeMargin,
                    supportingText = if (parsedRetailForPreview > 0L && parsedCostForPreview > 0L) {
                        {
                            val pct = ((unitMargin.toDouble() / parsedRetailForPreview.toDouble()) * 100.0).toInt()
                            val marginText = if (unitMargin >= 0L) {
                                "Margin kotor: +${com.example.util.formatRupiah(unitMargin)} ($pct%)"
                            } else {
                                "Perhatian: Harga modal lebih besar dari harga jual!"
                            }
                            Text(
                                text = marginText,
                                color = if (isNegativeMargin) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_cost_price_input"),
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = stringResource(R.string.products_wholesale_section),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )

                OutlinedTextField(
                    value = wholesalePriceText,
                    onValueChange = { wholesalePriceText = it.filter(Char::isDigit).take(10) },
                    label = { Text(stringResource(R.string.products_wholesale_price_label)) },
                    prefix = { Text("Rp ") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("product_wholesale_price_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = wholesaleMinQtyText,
                        onValueChange = { wholesaleMinQtyText = it.filter(Char::isDigit).take(6) },
                        label = { Text(stringResource(R.string.products_wholesale_min_qty_label)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_wholesale_min_qty_input"),
                    )
                    OutlinedTextField(
                        value = wholesaleUnit,
                        onValueChange = { wholesaleUnit = it.take(20) },
                        label = { Text(stringResource(R.string.products_wholesale_unit_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_wholesale_unit_input"),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.products_variants_section),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    if (variantDrafts.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.products_variants_badge, variantDrafts.size),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.products_variants_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VARIANT_PRESETS.forEach { (label, presetNames) ->
                        AssistChip(
                            onClick = {
                                val existingLower = variantDrafts.map { it.name.trim().lowercase() }.toSet()
                                val additions = presetNames
                                    .filter { it.lowercase() !in existingLower }
                                    .take((30 - variantDrafts.size).coerceAtLeast(0))
                                    .map { presetName -> VariantDraft(name = presetName) }
                                if (additions.isNotEmpty()) {
                                    variantDrafts = variantDrafts + additions
                                    validationError = null
                                }
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("variant_preset_${label.lowercase().replace(Regex("[^a-z0-9]+"), "_")}"),
                        )
                    }
                }

                variantDrafts.forEachIndexed { index, draft ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = draft.name,
                                    onValueChange = { updatedName ->
                                        variantDrafts = variantDrafts.toMutableList().also {
                                            it[index] = draft.copy(name = updatedName.take(40))
                                        }
                                        validationError = null
                                    },
                                    label = { Text(stringResource(R.string.products_variant_name_label)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("variant_name_input_$index"),
                                )
                                IconButton(
                                    onClick = {
                                        variantDrafts = variantDrafts.toMutableList().also { it.removeAt(index) }
                                        validationError = null
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("remove_variant_button_$index"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Hapus variasi ${draft.name.ifBlank { "#${index + 1}" }}",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = draft.priceText,
                                    onValueChange = { raw ->
                                        variantDrafts = variantDrafts.toMutableList().also {
                                            it[index] = draft.copy(priceText = raw.filter(Char::isDigit).take(10))
                                        }
                                    },
                                    label = { Text(stringResource(R.string.products_variant_price_label)) },
                                    placeholder = {
                                        Text(
                                            if (parsedRetailForPreview > 0L) formatRupiah(parsedRetailForPreview) else "Ikut dasar",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    },
                                    prefix = { Text("Rp ") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("variant_price_input_$index"),
                                )
                                OutlinedTextField(
                                    value = draft.costPriceText,
                                    onValueChange = { raw ->
                                        variantDrafts = variantDrafts.toMutableList().also {
                                            it[index] = draft.copy(costPriceText = raw.filter(Char::isDigit).take(10))
                                        }
                                    },
                                    label = { Text(stringResource(R.string.products_variant_cost_label)) },
                                    placeholder = {
                                        Text(
                                            if (parsedCostForPreview > 0L) formatRupiah(parsedCostForPreview) else "Ikut dasar",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    },
                                    prefix = { Text("Rp ") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("variant_cost_input_$index"),
                                )
                            }

                            OutlinedTextField(
                                value = draft.sku,
                                onValueChange = { raw ->
                                    variantDrafts = variantDrafts.toMutableList().also {
                                        it[index] = draft.copy(sku = raw.take(40))
                                    }
                                },
                                label = { Text(stringResource(R.string.products_variant_sku_label)) },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("variant_sku_input_$index"),
                            )
                        }
                    }
                }

                if (variantDrafts.size < 30) {
                    OutlinedButton(
                        onClick = {
                            variantDrafts = variantDrafts + VariantDraft()
                            validationError = null
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .testTag("add_variant_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.products_variants_add))
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = stockText,
                        onValueChange = { stockText = it.filter(Char::isDigit).take(7) },
                        label = { Text(stringResource(R.string.products_stock_label)) },
                        enabled = trackStock,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(0.8f)
                            .testTag("product_stock_input"),
                    )
                    OutlinedTextField(
                        value = sku,
                        onValueChange = { sku = it.take(40) },
                        label = { Text(stringResource(R.string.products_sku_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("product_sku_input"),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.products_track_stock_label),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = trackStock,
                        onCheckedChange = { trackStock = it },
                        modifier = Modifier.testTag("product_track_stock_switch"),
                    )
                }

                if (validationError != null) {
                    Text(
                        text = validationError ?: "",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.common_cancel))
                    }
                    Button(
                        enabled = !isSaving,
                        onClick = {
                            val cleanName = name.trim()
                            val parsedPrice = priceText.toLongOrNull()
                            val parsedCostPrice = costPriceText.toLongOrNull() ?: 0L
                            val parsedWholesalePrice = wholesalePriceText.toLongOrNull() ?: 0L
                            val parsedWholesaleMin = wholesaleMinQtyText.toLongOrNull() ?: 0L
                            val parsedStock = stockText.toLongOrNull() ?: 0L
                            if (cleanName.isEmpty()) {
                                validationError = "Nama produk tidak boleh kosong."
                                return@Button
                            }
                            if (parsedPrice == null || parsedPrice < 0L) {
                                validationError = "Masukkan harga eceran yang valid."
                                return@Button
                            }
                            if (variantDrafts.any { it.name.trim().isEmpty() }) {
                                validationError = "Isi nama untuk semua variasi atau hapus baris variasi yang kosong."
                                return@Button
                            }
                            val cleanVariants = variantDrafts.take(30).map { draft ->
                                ProductVariant(
                                    id = draft.id.ifBlank { "var_${UUID.randomUUID().toString().take(8)}" },
                                    name = draft.name.trim().take(40),
                                    price = (draft.priceText.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                                    costPrice = (draft.costPriceText.toLongOrNull() ?: 0L).coerceAtLeast(0L),
                                    sku = draft.sku.trim().take(40),
                                )
                            }
                            val result = (initialProduct ?: Product()).copy(
                                name = cleanName,
                                category = category.trim().ifBlank { "Umum" },
                                price = parsedPrice,
                                costPrice = parsedCostPrice.coerceAtLeast(0L),
                                wholesalePrice = parsedWholesalePrice.coerceAtLeast(0L),
                                wholesaleMinQty = if (parsedWholesalePrice > 0L) {
                                    parsedWholesaleMin.coerceAtLeast(1L)
                                } else 0L,
                                wholesaleUnit = wholesaleUnit.trim(),
                                stock = parsedStock.coerceAtLeast(0L),
                                trackStock = trackStock,
                                unit = unit.trim().ifBlank { "pcs" },
                                sku = sku.trim(),
                                variants = cleanVariants,
                            )
                            onSave(result)
                        },
                        modifier = Modifier.testTag("save_product_button"),
                    ) {
                        Text(stringResource(R.string.products_save))
                    }
                }
            }
        }
    }

    if (showAddCategoryDialog) {
        CategoryPresetNameDialog(
            title = stringResource(R.string.products_category_add_title),
            initialValue = "",
            onConfirm = { newCat ->
                val updated = CategoryPresetStore.addCategory(quickCategories, newCat)
                quickCategories = CategoryPresetStore.save(context, updated)
                category = newCat.trim().take(40)
                showAddCategoryDialog = false
            },
            onDismiss = { showAddCategoryDialog = false },
        )
    }

    val targetRename = renamingCategory
    if (targetRename != null) {
        CategoryPresetNameDialog(
            title = stringResource(R.string.products_category_rename_title),
            initialValue = targetRename,
            onConfirm = { newCat ->
                val cleanNew = newCat.trim().take(40)
                if (cleanNew.isNotEmpty()) {
                    val updated = CategoryPresetStore.renameCategory(quickCategories, targetRename, cleanNew)
                    quickCategories = CategoryPresetStore.save(context, updated)
                    if (category.equals(targetRename, ignoreCase = true)) {
                        category = cleanNew
                    }
                }
                renamingCategory = null
            },
            onDismiss = { renamingCategory = null },
        )
    }
}

@Composable
private fun CategoryPresetNameDialog(
    title: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(initialValue) { mutableStateOf(initialValue) }
    val valid = input.trim().isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(40) },
                label = { Text(stringResource(R.string.products_category_name_hint)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("category_preset_name_input"),
            )
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = { onConfirm(input.trim()) },
                modifier = Modifier.testTag("confirm_category_preset_button"),
            ) {
                Text(stringResource(R.string.common_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
